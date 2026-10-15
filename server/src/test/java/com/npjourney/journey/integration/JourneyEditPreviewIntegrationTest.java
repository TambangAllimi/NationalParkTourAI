package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.ScenarioBuilder;
import com.npjourney.journey.integration.EditFixtures.Spot;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.common.enums.RelaxationStage;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * EDT-01 미리보기(통합). 구간 표 이동시간·시나리오 DB 행을 쓰고, 기대값은 "결과 장소 목록을 처음부터 계산한 시나리오"다.
 * 미리보기는 DB·로그·LLM 에 아무 흔적도 남기지 않아야 한다(AC-ED-P1·P2).
 */
@RecordApplicationEvents
@DisplayName("EDT-01 편집 미리보기 (통합: Testcontainers PostgreSQL, Fake 프로필, 구간 표 이동시간)")
class JourneyEditPreviewIntegrationTest extends JourneyEditIntegrationSupport {

	private static final String COMPLETED_MESSAGE = "완료한 항목은 삭제·교체·순서 변경할 수 없습니다.";
	private static final String BEFORE_COMPLETED_MESSAGE = "완료한 항목보다 앞선 구간은 변경할 수 없습니다.";
	private static final String ADD_BEFORE_COMPLETED_MESSAGE = "완료한 항목보다 앞에는 장소를 추가할 수 없습니다.";
	private static final String CLOSED_MESSAGE = "종료된 여행은 수정할 수 없습니다.";

	@Autowired
	private ApplicationEvents applicationEvents;

	// ---- 연산 종류 ----

	enum Kind {
		REMOVE, REPLACE, REORDER, ADD, MIXED;

		String body(EditCase c) {
			return switch (this) {
				case REMOVE -> ops(removeOp(c.itemId(3)));
				case REPLACE -> ops(replaceOp(c.itemId(2), spot(6)));
				case REORDER -> ops(reorderOp(c.itemId(1), c.itemId(2), c.itemId(4), c.itemId(3), c.itemId(5)));
				case ADD -> ops(addOp(spot(6), 5));
				case MIXED -> ops(removeOp(c.itemId(4)), replaceOp(c.itemId(2), spot(7)), addOp(spot(6), 3));
			};
		}
	}

	private static JsonNode data(MvcResult result) {
		return ApiJson.successData(result, 200);
	}

	// ---- P1·P2: 저장 없음 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Kind.class)
	@DisplayName("AC-ED-P1·P2 연산 종류마다 여러 번 미리보기해도 journey·항목·edit_log·event_log·updated_at·reason_status 가 그대로이고 LLM 0회·이벤트 0건·commit(잠금) 0회")
	void previewLeavesNoTrace(Kind kind) throws Exception {
		EditCase editCase = newEditCase();
		String before = stateOf(editCase.id());
		int eventsBefore = (int) applicationEvents.stream(JourneyEditedEvent.class).count();

		for (int attempt = 0; attempt < 3; attempt++) {
			data(previewEdit(editCase.token(), editCase.id(), kind.body(editCase)));
		}

		assertThat(stateOf(editCase.id())).isEqualTo(before);
		assertThat(editLogs(editCase.id())).isEmpty();
		assertThat(countEventRows(editCase.id())).isZero();
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
		assertThat(reasonGeneration.count()).as("미리보기는 LLM 을 호출하지 않는다").isZero();
		assertThat(applicationEvents.stream(JourneyEditedEvent.class).count()).isEqualTo(eventsBefore);
		assertThat(JourneyPortStubs.RepositoryCalls.of("JourneyRepository", "lockByJourneyId"))
				.as("쓰기 단계(commit)의 잠금은 호출되지 않는다").isEmpty();
		assertThat(JourneyPortStubs.RepositoryCalls.of("JourneyRepository", "saveAndFlush")).isEmpty();
		assertThat(JourneyPortStubs.RepositoryCalls.of("JourneyRepository", "save")).isEmpty();
	}

	@Test
	@DisplayName("AC-ED-P5 미리보기의 DB 읽기는 트랜잭션 안에서만 일어난다(읽기 호출 모두 transactionActive)")
	void previewReadsInsideTransactionOnly() throws Exception {
		EditCase editCase = newEditCase();

		data(previewEdit(editCase.token(), editCase.id(), Kind.MIXED.body(editCase)));

		List<JourneyPortStubs.RepositoryCalls.RepoCall> reads = JourneyPortStubs.RepositoryCalls
				.of("JourneyRepository", "findWithItemsByJourneyId");
		assertThat(reads).isNotEmpty();
		assertThat(reads).allMatch(JourneyPortStubs.RepositoryCalls.RepoCall::transactionActive);
	}

	@Test
	@DisplayName("AC-ED-P6 PlaceResolver·TravelTimeService·CandidateSearch 는 트랜잭션 밖에서 호출된다")
	void externalPortsAreCalledOutsideTransaction() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario(), SessionRow.full().withTimes("08:00", "09:00"));
		candidateSearch.respondWith(condition -> new CandidateSetDto(
				List.of(spot(8).candidate(0.9), spot(9).candidate(0.8)), RelaxationStage.ALL_CONDITIONS, List.of()));

		JsonNode body = data(previewEdit(editCase.token(), editCase.id(),
				ops(replaceOp(editCase.itemId(3), spot(6)), addOp(spot(7), 5))));

		assertThat(body.get("overAvailableTime").booleanValue()).isTrue();
		assertThat(placeResolver.calls()).hasSize(2);
		assertThat(placeResolver.calls()).allMatch(call -> !call.transactionActive());
		assertThat(travelTimeService.log().calls()).isNotEmpty().allMatch(call -> !call.transactionActive());
		assertThat(candidateSearch.log().calls()).hasSize(1).allMatch(call -> !call.transactionActive());
	}

	// ---- P3: 미리보기 = 적용 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Kind.class)
	@DisplayName("AC-ED-P3 같은 Journey·같은 요청의 미리보기 결과와 적용 결과가 비교 규칙으로 같다(완료 항목이 있는 경우 포함)")
	void previewEqualsApply(Kind kind) throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().restMin(15).completed(1));
		String body = kind.body(editCase);

		JsonNode preview = data(previewEdit(editCase.token(), editCase.id(), body));
		JsonNode applied = data(applyEdit(editCase.token(), editCase.id(), body));

		assertPreviewEqualsApply(preview, applied);
	}

	@Test
	@DisplayName("AC-ED-P4 같은 입력으로 미리보기를 두 번 호출하면 응답 data 가 같다")
	void previewIsDeterministic() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().restMin(10));

		JsonNode first = data(previewEdit(editCase.token(), editCase.id(), Kind.MIXED.body(editCase)));
		JsonNode second = data(previewEdit(editCase.token(), editCase.id(), Kind.MIXED.body(editCase)));

		assertThat(second).isEqualTo(first);
	}

	// ---- O·C·R: 결과 시각 ----

	record Expectation(String label, Supplier<ScenarioBuilder> base, Function<EditCase, String> body,
			Supplier<ScenarioBuilder> expected) {
	}

	private static Arguments expect(String label, Supplier<ScenarioBuilder> base, Function<EditCase, String> body,
			Supplier<ScenarioBuilder> expected) {
		return Arguments.of(label, new Expectation(label, base, body, expected));
	}

	static Stream<Arguments> expectations() {
		Supplier<ScenarioBuilder> plain = EditFixtures::scenario;
		return Stream.of(
				expect("O1 REMOVE 3번", plain, c -> ops(removeOp(c.itemId(3))), () -> plain.get().spots(1, 2, 4, 5)),
				expect("O13 REMOVE 첫 항목", plain, c -> ops(removeOp(c.itemId(1))),
						() -> plain.get().spots(2, 3, 4, 5)),
				expect("O13 REMOVE 마지막 항목", plain, c -> ops(removeOp(c.itemId(5))),
						() -> plain.get().spots(1, 2, 3, 4)),
				expect("O2 REPLACE 2번 → 장소 6", plain, c -> ops(replaceOp(c.itemId(2), spot(6))),
						() -> plain.get().spots(1, 6, 3, 4, 5)),
				expect("C8 REPLACE 1번 → 장소 6", plain, c -> ops(replaceOp(c.itemId(1), spot(6))),
						() -> plain.get().spots(6, 2, 3, 4, 5)),
				expect("O14 REPLACE FOOD → SIGHTSEEING", plain, c -> ops(replaceOp(c.itemId(2), spot(6))),
						() -> plain.get().spots(1, 6, 3, 4, 5)),
				expect("O3 REORDER 3·4 교환", plain,
						c -> ops(reorderOp(c.itemId(1), c.itemId(2), c.itemId(4), c.itemId(3), c.itemId(5))),
						() -> plain.get().spots(1, 2, 4, 3, 5)),
				expect("O3 REORDER 전체 역순", plain,
						c -> ops(reorderOp(c.itemId(5), c.itemId(4), c.itemId(3), c.itemId(2), c.itemId(1))),
						() -> plain.get().spots(5, 4, 3, 2, 1)),
				expect("O4 ADD 맨 앞", plain, c -> ops(addOp(spot(6), 0)), () -> plain.get().spots(6, 1, 2, 3, 4, 5)),
				expect("O4 ADD 중간", plain, c -> ops(addOp(spot(6), 2)), () -> plain.get().spots(1, 2, 6, 3, 4, 5)),
				expect("O4 ADD 맨 뒤", plain, c -> ops(addOp(spot(6), 5)), () -> plain.get().spots(1, 2, 3, 4, 5, 6)),
				expect("O5 [REMOVE 1번, ADD after=1]", plain, c -> ops(removeOp(c.itemId(1)), addOp(spot(6), 1)),
						() -> plain.get().spots(2, 6, 3, 4, 5)),
				expect("O5 [ADD after=1, REMOVE 1번]", plain, c -> ops(addOp(spot(6), 1), removeOp(c.itemId(1))),
						() -> plain.get().spots(6, 2, 3, 4, 5)),
				expect("R1 restMin=30 REMOVE 3번", () -> plain.get().restMin(30), c -> ops(removeOp(c.itemId(3))),
						() -> plain.get().spots(1, 2, 4, 5).restMin(30)),
				expect("R1 restMin=30 ADD 중간", () -> plain.get().restMin(30), c -> ops(addOp(spot(6), 2)),
						() -> plain.get().spots(1, 2, 6, 3, 4, 5).restMin(30)),
				expect("C2 1·2번 완료 + 4번 REMOVE(restMin=20)", () -> plain.get().restMin(20).completed(1, 2),
						c -> ops(removeOp(c.itemId(4))),
						() -> plain.get().spots(1, 2, 3, 5).restMin(20).completed(1, 2)),
				expect("C5 1~3번 완료 + 4번 REMOVE(경계 이동 갱신)", () -> plain.get().completed(1, 2, 3),
						c -> ops(removeOp(c.itemId(4))), () -> plain.get().spots(1, 2, 3, 5).completed(1, 2, 3)),
				expect("C6 모두 완료 + 맨 뒤 ADD", () -> plain.get().completed(1, 2, 3, 4, 5),
						c -> ops(addOp(spot(6), 5)),
						() -> plain.get().spots(1, 2, 3, 4, 5, 6).completed(1, 2, 3, 4, 5)),
				expect("C4 3번까지 완료 + ADD after=3(경계 허용)", () -> plain.get().completed(1, 3),
						c -> ops(addOp(spot(6), 3)), () -> plain.get().spots(1, 2, 3, 6, 4, 5).completed(1, 3)));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("expectations")
	@DisplayName("AC-ED-O·C·R 결과 일정·타이밍이 처음부터 계산한 시나리오와 같고 before 는 저장 값, deltaReturnMin 은 귀가 도착 차이(분)다")
	void previewMatchesFreshScenario(String label, Expectation expectation) throws Exception {
		EditCase editCase = newEditCase(expectation.base().get());
		EditScenario expected = expectation.expected().get().build();

		JsonNode data = data(previewEdit(editCase.token(), editCase.id(), expectation.body().apply(editCase)));

		assertItemsMatchScenario(data.get("items"), expected);
		assertTimingMatchesScenario(data.get("after"), expected);
		assertTimingMatchesScenario(data.get("before"), editCase.scenario());
		assertThat(data.get("deltaReturnMin").intValue()).isEqualTo((int) Duration
				.between(editCase.scenario().returnArrival(), expected.returnArrival()).toMinutes());
		assertAllTimestampsAreKst(data);
	}

	@Test
	@DisplayName("AC-ED-O1·P7 유지 항목은 itemId·recommendReason 이 보존되고 REPLACE·ADD 새 항목은 itemId=null·recommendReason=null·completed=false 다")
	void previewKeepsIdsAndMarksNewItems() throws Exception {
		EditCase editCase = newEditCase();

		JsonNode data = data(previewEdit(editCase.token(), editCase.id(),
				ops(replaceOp(editCase.itemId(2), spot(6)), addOp(spot(7), 5))));

		JsonNode items = data.get("items");
		assertThat(ApiJson.keys(data)).containsExactlyInAnyOrder("items", "before", "after", "deltaReturnMin",
				"overAvailableTime", "alternatives");
		assertThat(ApiJson.keys(data.get("before"))).hasSize(6);
		assertThat(ApiJson.keys(data.get("after"))).hasSize(6);
		assertThat(items.get(0).get("itemId").longValue()).isEqualTo(editCase.itemId(1));
		assertThat(items.get(0).get("recommendReason").stringValue()).isEqualTo(spot(1).reasonText());
		assertThat(items.get(1).get("itemId").isNull()).isTrue();
		assertThat(items.get(1).get("recommendReason").isNull()).isTrue();
		assertThat(items.get(1).get("addedVia").stringValue()).isEqualTo("EDIT");
		assertThat(items.get(5).get("itemId").isNull()).isTrue();
		assertThat(items.get(5).get("addedVia").stringValue()).isEqualTo("LOCAL_ADD");
		assertThat(items.get(5).get("completed").booleanValue()).isFalse();
		for (JsonNode item : items) {
			assertThat(ApiJson.keys(item)).hasSize(18);
		}
	}

	@Test
	@DisplayName("AC-ED-R1 restMin=30 인 일정에서 4종 연산 뒤 모든 인접 쌍의 arrival(n+1)-departure(n)-travelTimeToNextMin(n) 이 30 이다")
	void restRelationHoldsInResponses() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().restMin(30));
		List<String> bodies = List.of(Kind.REMOVE.body(editCase), Kind.REPLACE.body(editCase),
				Kind.REORDER.body(editCase), Kind.ADD.body(editCase), Kind.MIXED.body(editCase));

		for (String body : bodies) {
			JsonNode data = data(previewEdit(editCase.token(), editCase.id(), body));
			JsonNode items = data.get("items");
			for (int index = 0; index + 1 < items.size(); index++) {
				long gap = Duration.between(OffsetDateTime.parse(items.get(index).get("departureTime").stringValue()),
						OffsetDateTime.parse(items.get(index + 1).get("arrivalTime").stringValue())).toMinutes()
						- items.get(index).get("travelTimeToNextMin").intValue();
				assertThat(gap).as("%s 의 쌍 %d", body, index).isEqualTo(30);
			}
		}
	}

	@Test
	@DisplayName("AC-ED-O12 현재와 같은 순서의 REORDER: 200, 시각·순서 불변, deltaReturnMin=0, 이동시간 포트 호출 0")
	void sameOrderReorderIsUnchanged() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().restMin(15));
		travelTimeService.log().clear();

		JsonNode data = data(previewEdit(editCase.token(), editCase.id(), ops(reorderOp(editCase.itemId(1),
				editCase.itemId(2), editCase.itemId(3), editCase.itemId(4), editCase.itemId(5)))));

		assertItemsMatchScenario(data.get("items"), editCase.scenario());
		assertTimingMatchesScenario(data.get("after"), editCase.scenario());
		assertThat(data.get("deltaReturnMin").intValue()).isZero();
		assertThat(travelTimeService.log().count()).isZero();
	}

	// ---- O·C 거절 ----

	@Test
	@DisplayName("AC-ED-O7 [ADD, REORDER] 는 400 '새로 추가한 항목이 있으면...', [REORDER, ADD] 는 200")
	void reorderAfterAddIsRejected() throws Exception {
		EditCase editCase = newEditCase();
		String reorder = reorderOp(editCase.itemId(5), editCase.itemId(4), editCase.itemId(3), editCase.itemId(2),
				editCase.itemId(1));

		assertEditRejected(false, editCase, ops(addOp(spot(6), 1), reorder), ErrorCode.INVALID_REQUEST,
				"새로 추가한 항목이 있으면 순서를 변경할 수 없습니다. 순서 변경 연산을 먼저 보내세요.");
		JsonNode data = data(previewEdit(editCase.token(), editCase.id(), ops(reorder, addOp(spot(6), 1))));

		assertThat(data.get("items").size()).isEqualTo(6);
	}

	@Test
	@DisplayName("AC-ED-O8 중복 장소(ADD·다른 항목으로 REPLACE·자기 자신으로 REPLACE)는 400 '이미 일정에 있는 장소입니다.'")
	void duplicatePlacesAreRejected() throws Exception {
		EditCase editCase = newEditCase();
		String message = "이미 일정에 있는 장소입니다.";

		assertEditRejected(false, editCase, ops(addOp(spot(3), 1)), ErrorCode.INVALID_REQUEST, message);
		assertEditRejected(false, editCase, ops(replaceOp(editCase.itemId(2), spot(4))), ErrorCode.INVALID_REQUEST,
				message);
		assertEditRejected(false, editCase, ops(replaceOp(editCase.itemId(2), spot(2))), ErrorCode.INVALID_REQUEST,
				message);
	}

	@Test
	@DisplayName("AC-ED-O9 없는 itemId·다른 Journey 의 itemId 는 404 JOURNEY_ITEM_NOT_FOUND, 없는 장소는 404 PLACE_NOT_FOUND, afterSeqNo 초과는 400, DB 불변")
	void unknownTargetsAreRejected() throws Exception {
		EditCase editCase = newEditCase();
		EditCase other = newEditCase();

		assertEditRejected(false, editCase, ops(removeOp(999_999L)), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
		assertEditRejected(false, editCase, ops(removeOp(other.itemId(1))), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
		assertEditRejected(false, editCase, ops(replaceOp(other.itemId(2), spot(6))), ErrorCode.JOURNEY_ITEM_NOT_FOUND,
				null);
		assertEditRejected(false, editCase, ops("{\"type\":\"ADD\",\"add\":{\"placeType\":\"LOCAL_POI\","
				+ "\"placeRefId\":424242,\"afterSeqNo\":1}}"), ErrorCode.PLACE_NOT_FOUND, null);
		assertEditRejected(false, editCase, ops(addOp(spot(6), 6)), ErrorCode.INVALID_REQUEST,
				"afterSeqNo 는 0 이상 현재 항목 수 이하여야 합니다.");
	}

	@Test
	@DisplayName("AC-ED-O10 REORDER 는 전체 순열이어야 한다: 일부만 → 400, 모르는 id → 404, 중복 → 400")
	void reorderRequiresFullPermutation() throws Exception {
		EditCase editCase = newEditCase();

		assertEditRejected(false, editCase, ops(reorderOp(editCase.itemId(1), editCase.itemId(2))),
				ErrorCode.INVALID_REQUEST, "순서 변경에는 모든 항목의 itemId 를 한 번씩 보내야 합니다.");
		assertEditRejected(false, editCase, ops(reorderOp(editCase.itemId(1), editCase.itemId(2), editCase.itemId(3),
				editCase.itemId(4), 999_999L)), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
		assertEditRejected(false, editCase, ops(reorderOp(editCase.itemId(1), editCase.itemId(1))),
				ErrorCode.INVALID_REQUEST, "orderedItemIds 에 중복된 itemId 가 있습니다.");
	}

	@Test
	@DisplayName("AC-ED-O11 모든 항목을 REMOVE 하면 400 '일정에는 최소 1곳의 장소가 있어야 합니다.', DB·로그 불변")
	void removingEverythingIsRejected() throws Exception {
		EditCase editCase = newEditCase();
		String body = ops(removeOp(editCase.itemId(1)), removeOp(editCase.itemId(2)), removeOp(editCase.itemId(3)),
				removeOp(editCase.itemId(4)), removeOp(editCase.itemId(5)));

		assertEditRejected(false, editCase, body, ErrorCode.INVALID_REQUEST, "일정에는 최소 1곳의 장소가 있어야 합니다.");
		assertEditRejected(true, editCase, body, ErrorCode.INVALID_REQUEST, "일정에는 최소 1곳의 장소가 있어야 합니다.");
		assertThat(editLogs(editCase.id())).isEmpty();
		assertThat(countEventRows(editCase.id())).isZero();
	}

	@Test
	@DisplayName("AC-ED-C1 완료 항목의 REMOVE·REPLACE·REORDER 위치 변경은 400 '완료한 항목은 삭제·교체·순서 변경할 수 없습니다.'")
	void completedItemsCannotBeChanged() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().completed(1, 2));

		assertEditRejected(false, editCase, ops(removeOp(editCase.itemId(1))), ErrorCode.INVALID_REQUEST,
				COMPLETED_MESSAGE);
		assertEditRejected(false, editCase, ops(replaceOp(editCase.itemId(2), spot(6))), ErrorCode.INVALID_REQUEST,
				COMPLETED_MESSAGE);
		assertEditRejected(false, editCase, ops(reorderOp(editCase.itemId(2), editCase.itemId(1),
				editCase.itemId(3), editCase.itemId(4), editCase.itemId(5))), ErrorCode.INVALID_REQUEST,
				COMPLETED_MESSAGE);
	}

	@Test
	@DisplayName("AC-ED-C3 1·3번 완료·2번 미완료: 2번 REMOVE·REPLACE·이동은 400 '완료한 항목보다 앞선 구간은 변경할 수 없습니다.'")
	void uncompletedItemBeforeCompletedIsLocked() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().completed(1, 3));

		assertEditRejected(false, editCase, ops(removeOp(editCase.itemId(2))), ErrorCode.INVALID_REQUEST,
				BEFORE_COMPLETED_MESSAGE);
		assertEditRejected(false, editCase, ops(replaceOp(editCase.itemId(2), spot(6))), ErrorCode.INVALID_REQUEST,
				BEFORE_COMPLETED_MESSAGE);
		assertEditRejected(false, editCase, ops(reorderOp(editCase.itemId(1), editCase.itemId(4),
				editCase.itemId(3), editCase.itemId(2), editCase.itemId(5))), ErrorCode.INVALID_REQUEST,
				BEFORE_COMPLETED_MESSAGE);
	}

	@Test
	@DisplayName("AC-ED-C4 afterSeqNo 가 마지막 완료 seqNo 보다 작으면 400, 같으면 200")
	void addBeforeLastCompletedIsRejected() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().completed(1, 3));

		assertEditRejected(false, editCase, ops(addOp(spot(6), 2)), ErrorCode.INVALID_REQUEST,
				ADD_BEFORE_COMPLETED_MESSAGE);
		assertThat(data(previewEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 3)))).get("items").size())
				.isEqualTo(6);
	}

	@Test
	@DisplayName("AC-ED-C5 마지막 완료 항목의 arrival·departure·seqNo 는 불변이고 travelTimeToNextMin·travelEstimated 만 새 다음 항목에 맞게 바뀐다")
	void boundaryItemOnlyChangesTravel() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().completed(1, 2, 3));

		JsonNode items = data(previewEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(4)))))
				.get("items");

		JsonNode boundary = items.get(2);
		assertThat(boundary.get("seqNo").intValue()).isEqualTo(3);
		assertThat(instantOf(boundary.get("arrivalTime"))).isEqualTo(editCase.scenario().row(3).arrival().toInstant());
		assertThat(instantOf(boundary.get("departureTime")))
				.isEqualTo(editCase.scenario().row(3).departure().toInstant());
		assertThat(boundary.get("travelTimeToNextMin").intValue())
				.isEqualTo(EditFixtures.leg(spot(3), spot(5)).durationMin())
				.isNotEqualTo(editCase.scenario().row(3).travelToNextMin());
		assertThat(boundary.get("travelEstimated").booleanValue())
				.isEqualTo(EditFixtures.leg(spot(3), spot(5)).estimated());
	}

	@Test
	@DisplayName("AC-ED-C6 모든 항목이 완료면 REMOVE 는 400, 맨 뒤 ADD 는 200")
	void everythingCompleted() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().completed(1, 2, 3, 4, 5));

		assertEditRejected(false, editCase, ops(removeOp(editCase.itemId(5))), ErrorCode.INVALID_REQUEST,
				COMPLETED_MESSAGE);
		assertThat(data(previewEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 5)))).get("items").size())
				.isEqualTo(6);
	}

	// ---- R5·R6·R7 ----

	@Test
	@DisplayName("AC-ED-R6 귀가 도착 == 가용 종료 → false, 1분 늦음 → true, 1분 이름 → false (출발일 + 세션 availableTimeEnd)")
	void overAvailableTimeBoundary() throws Exception {
		OffsetDateTime returnArrival = EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).build().returnArrival();
		LocalTime exact = returnArrival.toLocalTime();
		String body = ops(addOp(spot(6), 5));

		EditCase equal = newEditCase(EditFixtures.scenario(), SessionRow.full().withTimes("08:00", exact.toString()));
		EditCase late = newEditCase(EditFixtures.scenario(),
				SessionRow.full().withTimes("08:00", exact.minusMinutes(1).toString()));
		EditCase early = newEditCase(EditFixtures.scenario(),
				SessionRow.full().withTimes("08:00", exact.plusMinutes(1).toString()));

		assertThat(data(previewEdit(equal.token(), equal.id(), body)).get("overAvailableTime").booleanValue())
				.isFalse();
		assertThat(data(previewEdit(late.token(), late.id(), body)).get("overAvailableTime").booleanValue())
				.isTrue();
		assertThat(data(previewEdit(early.token(), early.id(), body)).get("overAvailableTime").booleanValue())
				.isFalse();
	}

	@Test
	@DisplayName("AC-ED-R6·R13 세션이 없으면(session_id NULL) 가용 종료는 18:00 이고 200 이다")
	void defaultAvailableEndWithoutSession() throws Exception {
		EditCase noSession = newEditCaseWithoutSession(EditFixtures.scenario().departure(
				OffsetDateTime.of(EditFixtures.DATE, LocalTime.of(14, 0), EditFixtures.KST)));
		EditCase early = newEditCaseWithoutSession(EditFixtures.scenario());

		JsonNode late = data(previewEdit(noSession.token(), noSession.id(), ops(addOp(spot(6), 5))));
		JsonNode within = data(previewEdit(early.token(), early.id(), ops(addOp(spot(6), 5))));

		assertThat(late.get("overAvailableTime").booleanValue()).isTrue();
		assertThat(late.get("alternatives").size()).as("세션이 없으면 후보 검색 입력이 없다").isZero();
		assertThat(within.get("overAvailableTime").booleanValue()).isFalse();
		assertThat(candidateSearch.log().count()).isZero();
	}

	private static PlaceCandidateDto extra(long refId, PlaceCategory category, double score) {
		return new PlaceCandidateDto(PlaceType.LOCAL_POI, refId, "후보-" + refId, category, spot(6).point(),
				com.npjourney.common.enums.DataSource.PLAN_B_PUBLIC, null, 30, null, null, null, score);
	}

	@Test
	@DisplayName("AC-ED-R7 초과이고 ADD 가 있으면 같은 카테고리 후보를 score↓·placeType·placeRefId 순 최대 4곳, 변경 후 일정의 장소는 제외하고 검색은 1회다")
	void alternativesWhenOverAvailable() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario(), SessionRow.full().withTimes("08:00", "10:00"));
		candidateSearch.respondWith(condition -> new CandidateSetDto(List.of(
				extra(930_005L, PlaceCategory.SIGHTSEEING, 0.40),
				extra(930_003L, PlaceCategory.SIGHTSEEING, 0.70),
				extra(930_001L, PlaceCategory.SIGHTSEEING, 0.90),
				spot(3).candidate(0.99),
				spot(6).candidate(0.98),
				extra(930_002L, PlaceCategory.SIGHTSEEING, 0.70),
				extra(930_004L, PlaceCategory.SIGHTSEEING, 0.50),
				extra(940_001L, PlaceCategory.FOOD, 0.95)), RelaxationStage.ALL_CONDITIONS, List.of()));

		JsonNode data = data(previewEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 5))));

		assertThat(data.get("overAvailableTime").booleanValue()).isTrue();
		JsonNode alternatives = data.get("alternatives");
		assertThat(alternatives.size()).isEqualTo(4);
		assertThat(List.of(alternatives.get(0).get("placeRefId").longValue(),
				alternatives.get(1).get("placeRefId").longValue(), alternatives.get(2).get("placeRefId").longValue(),
				alternatives.get(3).get("placeRefId").longValue()))
				.containsExactly(930_001L, 930_002L, 930_003L, 930_004L);
		assertThat(ApiJson.keys(alternatives.get(0))).hasSize(8);
		assertThat(candidateSearch.log().count()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-ED-R7 초과가 아니면 alternatives=[] 이고 CandidateSearch 호출 0, ADD·REPLACE 없이 초과여도 []")
	void noAlternativesWithinTimeOrWithoutAddOrReplace() throws Exception {
		candidateSearch.respondWith(condition -> new CandidateSetDto(
				List.of(extra(930_001L, PlaceCategory.SIGHTSEEING, 0.9)), RelaxationStage.ALL_CONDITIONS, List.of()));
		EditCase within = newEditCase();
		EditCase tight = newEditCase(EditFixtures.scenario(), SessionRow.full().withTimes("08:00", "08:30"));

		JsonNode notOver = data(previewEdit(within.token(), within.id(), ops(addOp(spot(6), 5))));
		assertThat(notOver.get("overAvailableTime").booleanValue()).isFalse();
		assertThat(notOver.get("alternatives").size()).isZero();
		assertThat(candidateSearch.log().count()).isZero();

		JsonNode overWithoutAdd = data(previewEdit(tight.token(), tight.id(), ops(reorderOp(tight.itemId(5),
				tight.itemId(4), tight.itemId(3), tight.itemId(2), tight.itemId(1)))));
		assertThat(overWithoutAdd.get("overAvailableTime").booleanValue()).isTrue();
		assertThat(overWithoutAdd.get("alternatives").size()).isZero();
	}

	// ---- R11·R12·A7·V6·A9 ----

	@Test
	@DisplayName("AC-ED-R11 출발 시각·출발지 좌표가 NULL 인 Journey 는 400 '출발·귀가 정보가 없는 일정은 수정할 수 없습니다.'")
	void journeyWithoutDepartureIsRejected() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID journeyId = fixtures.insertJourneyWithItems(
				JourneySpec.of(owner.userId()).withSessionId(sessionId).withoutDeparture(), 3);
		long itemId = itemRows(journeyId.toString()).get(1).itemId();
		String before = stateOf(journeyId.toString());

		MvcResult result = previewEdit(owner.token(), journeyId.toString(), ops(removeOp(itemId)));

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isEqualTo("출발·귀가 정보가 없는 일정은 수정할 수 없습니다.");
		assertThat(stateOf(journeyId.toString())).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-ED-R12 이동시간 포트가 ROUTE_CALL_FAILED 면 502, 행렬 구간 누락이면 500 INTERNAL_ERROR(좌표 없음)이고 DB 불변")
	void routeFailuresAreMapped() throws Exception {
		EditCase editCase = newEditCase();
		String body = ops(removeOp(editCase.itemId(3)));
		travelTimeService.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));

		assertEditRejected(false, editCase, body, ErrorCode.ROUTE_CALL_FAILED, null);

		travelTimeService.reset();
		travelTimeService.respondWith(TravelTimeMatrix.empty());
		String before = stateOf(editCase.id());
		MvcResult result = previewEdit(editCase.token(), editCase.id(), body);
		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		assertThat(ApiJson.bodyText(result)).doesNotContain("35.").doesNotContain("126.").doesNotContain("127.");
		assertThat(stateOf(editCase.id())).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-ED-A7 COMPLETED 면 미리보기도 409 '종료된 여행은 수정할 수 없습니다.' 이고 DB 불변, PLANNING·IN_PROGRESS 는 200")
	void completedJourneyIsRejected() throws Exception {
		EditCase closed = newEditCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED));
		EditCase planning = newEditCase(EditFixtures.scenario().status(JourneyStatus.PLANNING));
		EditCase inProgress = newEditCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS));

		assertEditRejected(false, closed, ops(removeOp(closed.itemId(3))), ErrorCode.INVALID_STATUS_TRANSITION,
				CLOSED_MESSAGE);
		assertThat(data(previewEdit(planning.token(), planning.id(), ops(removeOp(planning.itemId(3))))).get("items")
				.size()).isEqualTo(4);
		assertThat(data(previewEdit(inProgress.token(), inProgress.id(), ops(removeOp(inProgress.itemId(3)))))
				.get("items").size()).isEqualTo(4);
	}

	@Test
	@DisplayName("AC-ED-V6 검증이 조회보다 먼저다: 없는 Journey + 잘못된 본문 → 400, 남의 Journey + 잘못된 본문 → 400, 없는 Journey + 올바른 본문 → 404")
	void validationPrecedesLookup() throws Exception {
		EditCase editCase = newEditCase();
		EditCase stranger = newEditCase();
		String invalid = "{\"operations\":[{\"type\":\"REMOVE\"}]}";
		String valid = ops(removeOp(editCase.itemId(1)));
		String missingJourney = UUID.randomUUID().toString();

		ApiJson.error(previewEdit(editCase.token(), missingJourney, invalid), ErrorCode.INVALID_REQUEST);
		ApiJson.error(previewEdit(stranger.token(), editCase.id(), invalid), ErrorCode.INVALID_REQUEST);
		ApiJson.error(previewEdit(editCase.token(), missingJourney, valid), ErrorCode.JOURNEY_NOT_FOUND);
		ApiJson.error(previewEdit(stranger.token(), editCase.id(), valid), ErrorCode.FORBIDDEN);
	}

	@Test
	@DisplayName("AC-ED-A9 journey.user_id 가 NULL 이면 누구에게나 403 이다")
	void journeyWithoutOwnerIsForbidden() throws Exception {
		Caller someone = newGuest();
		EditScenario orphan = EditFixtures.scenario().owner(null).session(null).build();
		var inserted = orphan.insertInto(fixtures);

		MvcResult result = previewEdit(someone.token(), inserted.id(), ops(removeOp(inserted.itemId(1))));

		ApiJson.error(result, ErrorCode.FORBIDDEN);
	}

	// ---- T1·T2 ----

	@Test
	@DisplayName("AC-ED-T1 미리보기의 모든 시각 문자열(items·before·after)이 +09:00 으로 끝난다")
	void everyTimestampIsKst() throws Exception {
		EditCase editCase = newEditCase();

		JsonNode data = data(previewEdit(editCase.token(), editCase.id(), Kind.MIXED.body(editCase)));

		assertAllTimestampsAreKst(data);
		assertThat(data.get("items").get(0).get("arrivalTime").stringValue()).endsWith(KST_SUFFIX);
		assertThat(data.get("before").get("returnArrivalTime").stringValue()).endsWith(KST_SUFFIX);
	}

	@Test
	@DisplayName("AC-ED-T2 DB 에 UTC 로 저장된 시각도 응답은 +09:00 이고 같은 순간이다(변경 앞 항목은 저장 시각 그대로)")
	void utcStoredTimesAreServedInSeoulOffset() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID journeyId = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withSessionId(sessionId), 3);
		travelTimeService.reset();
		List<ItemRow> stored = itemRows(journeyId.toString());

		JsonNode data = data(previewEdit(owner.token(), journeyId.toString(), ops(removeOp(stored.get(2).itemId()))));

		assertAllTimestampsAreKst(data);
		JsonNode first = data.get("items").get(0);
		assertThat(instantOf(first.get("arrivalTime"))).isEqualTo(stored.get(0).arrivalTime().toInstant());
		assertThat(instantOf(data.get("before").get("departureTime")))
				.isEqualTo(JourneyDbFixtures.DEPARTURE_UTC.toInstant());
		assertThat(first.get("arrivalTime").stringValue()).endsWith(KST_SUFFIX);
	}

	@Test
	@DisplayName("AC-ED-T2 UTC 로 저장된 항목 시각을 보조 확인: 응답 items 가 DB 값과 같은 순간이다(ItemSpec 직접 삽입)")
	void insertedUtcItemSpecIsPreserved() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID journeyId = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withSessionId(sessionId),
				List.of(ItemSpec.standard(1, false), ItemSpec.standard(2, true)));
		travelTimeService.reset();

		JsonNode data = data(previewEdit(owner.token(), journeyId.toString(), ops(reorderOp(
				itemRows(journeyId.toString()).get(0).itemId(), itemRows(journeyId.toString()).get(1).itemId()))));

		assertThat(data.get("items").size()).isEqualTo(2);
		assertAllTimestampsAreKst(data);
		assertThat(instantOf(data.get("items").get(0).get("departureTime")))
				.isEqualTo(itemRows(journeyId.toString()).get(0).departureTime().toInstant());
	}
}
