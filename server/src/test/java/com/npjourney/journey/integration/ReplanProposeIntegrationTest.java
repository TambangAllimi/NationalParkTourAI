package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.journey.integration.JourneyPortStubs.ScriptableTravelTimeService.Request;
import com.npjourney.journey.replan.ReplanPortStubs.StubTravelTimeService;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.session.support.ContractAssertions;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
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
 * EDT-05 재계획 제안(통합). 저장 없음(행 수·내용·updated_at 불변), LLM 호출 수, 포트 호출 환경(트랜잭션 밖), 응답 형태,
 * 오류 응답(400·404·409·502·500)과 포트 미호출, 동결 구간 규칙(F1·F7·F8·F10), 후보·마감 오류(K1~K8), 시각(T1·T2)을
 * 본다. 사유별 효과는 ReplanEffectIntegrationTest, 제안 = 확정은 ReplanConfirmIntegrationTest 가 본다.
 */
@RecordApplicationEvents
@DisplayName("EDT-05 재계획 제안 (통합: Testcontainers PostgreSQL, Fake 프로필)")
class ReplanProposeIntegrationTest extends ReplanIntegrationSupport {

	private static final String TEXT_ONLY = "다리가 아파서 좀 쉬면서 천천히 걷고 싶어요";

	@Autowired
	private ApplicationEvents applicationEvents;

	private record Prepared(EditCase editCase, Req request) {
	}

	/** frozen 이면 1·2번 완료(현재 11:10), 아니면 완료 없음(현재 09:00). 후보 풀도 맞춰 둔다. 사유는 DELAY. */
	private Prepared prepare(boolean frozen) throws Exception {
		EditCase editCase = frozen ? newFrozenCase() : newFullCase();
		usePool(frozen ? poolWithFrozenPlaces() : richPool());
		return new Prepared(editCase, Req.of(ReplanReason.DELAY).at(frozen ? "11:10" : "09:00"));
	}

	// =====================================================================
	// P1 무변경
	// =====================================================================

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(value = ReplanReason.class, names = { "REDUCE_WALK", "ADD_REST", "PREFER_TRANSIT", "DELAY", "WEATHER" })
	@DisplayName("AC-RP-P1 사유 5종 각각을 (동결 있음·없음)에서 여러 번 제안해도 journey·journey_item·journey_edit_log·event_log 의 행·내용·updated_at 과 reason_status 가 같다")
	void proposalNeverWrites(ReplanReason reason) throws Exception {
		for (boolean frozen : new boolean[] { false, true }) {
			Prepared prepared = prepare(frozen);
			EditCase editCase = prepared.editCase();
			String state = stateOf(editCase.id());
			int userEvents = eventRowsOfUser(editCase.owner().userId());

			for (int repeat = 0; repeat < 3; repeat++) {
				JsonNode data = proposed(editCase, prepared.request().withCodes(reason));
				assertThat(data.get("after").size()).isGreaterThan(0);
			}

			assertThat(stateOf(editCase.id())).as("frozen=%s 사유=%s", frozen, reason).isEqualTo(state);
			assertThat(editLogs(editCase.id())).isEmpty();
			assertThat(eventRowsOfUser(editCase.owner().userId())).isEqualTo(userEvents);
			assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
		}
	}

	@Test
	@DisplayName("AC-RP-P1 복합 사유(REDUCE_WALK+ADD_REST+PREFER_TRANSIT+WEATHER)와 자유 텍스트 제안도 아무것도 쓰지 않는다")
	void combinedAndTextProposalsNeverWrite() throws Exception {
		Prepared prepared = prepare(true);
		EditCase editCase = prepared.editCase();
		String state = stateOf(editCase.id());
		conditionExtraction.script().respondWith(ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK);

		proposed(editCase, prepared.request().withCodes(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST,
				ReplanReason.PREFER_TRANSIT, ReplanReason.WEATHER));
		proposed(editCase, Req.textOnly(TEXT_ONLY).at("11:10"));

		assertThat(stateOf(editCase.id())).isEqualTo(state);
		assertThat(editLogs(editCase.id())).isEmpty();
		assertThat(countEventRows(editCase.id())).isZero();
	}

	// =====================================================================
	// P2 LLM 호출 수
	// =====================================================================

	@Test
	@DisplayName("AC-RP-P2 reasonCodes 가 있으면 reasonText 를 함께 보내도 interpretReplan 은 0회이고 응답 reasonCodes 는 요청 코드(선언 순서)다")
	void codesSkipInterpretation() throws Exception {
		Prepared prepared = prepare(false);
		conditionExtraction.script().respondWith(ReplanReason.WEATHER);

		JsonNode withText = proposed(prepared.editCase(),
				Req.of(ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK).withText("비가 와요").at("09:00"));
		JsonNode codesOnly = proposed(prepared.editCase(), prepared.request().withCodes(ReplanReason.DELAY));

		assertThat(conditionExtraction.script().callCount()).isZero();
		assertThat(codesOf(withText.get("reasonCodes"))).containsExactly("REDUCE_WALK", "ADD_REST");
		assertThat(codesOf(codesOnly.get("reasonCodes"))).containsExactly("DELAY");
	}

	@Test
	@DisplayName("AC-RP-P2 reasonCodes 없이 reasonText 만 보내면 interpretReplan 이 정확히 1회(트랜잭션 밖, 원문 그대로)이고 응답 reasonCodes 는 해석 결과(선언 순서)다")
	void textOnlyInterpretsExactlyOnce() throws Exception {
		Prepared prepared = prepare(false);
		conditionExtraction.script().respondWith(ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK);

		JsonNode data = proposed(prepared.editCase(), Req.textOnly(TEXT_ONLY).at("09:00"));

		assertThat(conditionExtraction.script().callCount()).isEqualTo(1);
		assertThat(conditionExtraction.script().calls().get(0).reasonText()).isEqualTo(TEXT_ONLY);
		assertThat(conditionExtraction.script().calls().get(0).transactionActive()).isFalse();
		assertThat(codesOf(data.get("reasonCodes"))).containsExactly("REDUCE_WALK", "ADD_REST");
		assertThat(data.get("reasonText").stringValue()).isEqualTo(TEXT_REDUCE_WALK + " " + TEXT_ADD_REST);
		assertThat(conditionExtraction.script().extractCallCount()).as("Step A(extract) 는 재계획에서 쓰지 않는다").isZero();
	}

	@Test
	@DisplayName("AC-RP-P2 400(검증)·404·403·409·시각 오류에서는 interpretReplan·CandidateSearch·TravelTimeService 가 0회다")
	void rejectedRequestsNeverReachPorts() throws Exception {
		EditCase owned = newFrozenCase();
		EditCase stranger = newFullCase();
		EditCase closed = newReplanCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED));
		usePool(poolWithFrozenPlaces());
		String missing = UUID.randomUUID().toString();
		String textBody = Req.textOnly(TEXT_ONLY).at("11:10").json();

		List<MvcResult> results = List.of(
				callPropose(owned.token(), owned.id(),
						new Req(List.of(), "   ", DEFAULT_TIME, CURRENT.lat(), CURRENT.lng()).json()),
				callPropose(owned.token(), owned.id(),
						new Req(null, TEXT_ONLY, DEFAULT_TIME, 95.0, CURRENT.lng()).json()),
				callPropose(owned.token(), missing, textBody),
				callPropose(owned.token(), stranger.id(), textBody),
				callPropose(closed.token(), closed.id(), textBody),
				callPropose(owned.token(), owned.id(), Req.textOnly(TEXT_ONLY).at("10:00").json()),
				callPropose(owned.token(), owned.id(), Req.textOnly(TEXT_ONLY).atIso("2026-10-18T12:00:00+09:00").json()));

		List<Integer> statuses = results.stream().map(result -> result.getResponse().getStatus()).toList();
		assertThat(statuses).containsExactly(400, 400, 404, 403, 409, 400, 400);
		assertNoPortCalls();
	}

	// =====================================================================
	// P5 경계(트랜잭션 밖, 쓰기 호출 없음)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-P5 제안은 commit·JourneyEditedEvent·ReasonGeneration 을 부르지 않고, 외부 포트(interpretReplan·CandidateSearch·TravelTimeService)는 트랜잭션 밖에서 정확히 1회씩 불린다")
	void portsRunOutsideTransactionsAndNothingIsCommitted() throws Exception {
		Prepared prepared = prepare(true);
		conditionExtraction.script().respondWith(ReplanReason.REDUCE_WALK);
		JourneyPortStubs.RepositoryCalls.clear();

		proposed(prepared.editCase(), Req.textOnly(TEXT_ONLY).at("11:10"));

		assertThat(conditionExtraction.script().calls()).hasSize(1);
		assertThat(conditionExtraction.script().calls().get(0).transactionActive()).isFalse();
		assertThat(candidateSearch.log().calls()).hasSize(1);
		assertThat(candidateSearch.log().calls().get(0).transactionActive()).isFalse();
		assertThat(travelTimeService.log().calls()).hasSize(1);
		assertThat(travelTimeService.log().calls().get(0).transactionActive()).isFalse();
		assertThat(reasonGeneration.count()).isZero();
		assertThat(applicationEvents.stream(JourneyEditedEvent.class).count()).isZero();
		assertThat(editLogs(prepared.editCase().id())).isEmpty();
		assertThat(JourneyPortStubs.RepositoryCalls.of("JourneyRepository", "lockByJourneyId"))
				.as("쓰기 경로의 행 잠금은 제안에서 잡지 않는다").isEmpty();
	}

	// =====================================================================
	// P6 결정론
	// =====================================================================

	@Test
	@DisplayName("AC-RP-P6 같은 요청을 두 번 제안하면 응답 data 가 완전히 같다(동결 있음·없음, 복합 사유)")
	void proposalIsDeterministic() throws Exception {
		for (boolean frozen : new boolean[] { false, true }) {
			Prepared prepared = prepare(frozen);
			Req request = prepared.request().withCodes(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);

			JsonNode first = proposed(prepared.editCase(), request);
			JsonNode second = proposed(prepared.editCase(), request);

			assertThat(second).as("frozen=%s", frozen).isEqualTo(first);
		}
	}

	// =====================================================================
	// P7 응답 형태
	// =====================================================================

	@Test
	@DisplayName("AC-RP-P7 data 키가 정확히 6개이고 before 는 저장된 전체 일정(itemId 있음), after 는 동결 항목(itemId 유지)+새 항목(itemId=null·미완료·이유 null·REPLAN)이며 시각은 모두 +09:00 이고 reasonText 는 템플릿이다")
	void responseShape() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(poolWithFrozenPlaces());
		EditScenario scenario = EditFixtures.scenario().completed(1, 2).build();

		JsonNode data = proposed(editCase,
				Req.of(ReplanReason.ADD_REST).withText("쉬엄쉬엄 가고 싶어요").at("11:10"));

		assertThat(ApiJson.keys(data)).containsExactlyInAnyOrder("before", "after", "beforeTiming", "afterTiming",
				"reasonText", "reasonCodes");
		assertBeforeIsStoredSchedule(data.get("before"), scenario);
		assertThat(itemIds(data.get("before"))).containsExactly(editCase.itemId(1), editCase.itemId(2),
				editCase.itemId(3), editCase.itemId(4), editCase.itemId(5));
		assertTimingMatchesScenario(data.get("beforeTiming"), scenario);

		JsonNode after = data.get("after");
		assertThat(after.size()).isGreaterThan(2);
		for (int index = 0; index < after.size(); index++) {
			JsonNode item = after.get(index);
			assertThat(ApiJson.keys(item)).as("항목 키 18개").hasSize(18);
			assertThat(item.get("seqNo").intValue()).isEqualTo(index + 1);
			if (index < 2) {
				assertThat(item.get("itemId").longValue()).isEqualTo(editCase.itemId(index + 1));
				assertThat(item.get("completed").booleanValue()).isTrue();
				assertThat(item.get("addedVia").stringValue()).isEqualTo("INITIAL");
				assertThat(item.get("recommendReason").stringValue()).isEqualTo(spot(index + 1).reasonText());
			}
			else {
				assertThat(item.get("itemId").isNull()).isTrue();
				assertThat(item.get("completed").booleanValue()).isFalse();
				assertThat(item.get("recommendReason").isNull()).isTrue();
				assertThat(item.get("addedVia").stringValue()).isEqualTo("REPLAN");
			}
		}
		assertThat(ApiJson.keys(data.get("afterTiming"))).containsExactlyInAnyOrder("departureTime", "originTravelMin",
				"originTravelEstimated", "returnTravelMin", "returnTravelEstimated", "returnArrivalTime");
		assertThat(data.get("reasonText").stringValue()).isEqualTo(TEXT_ADD_REST)
				.isNotEqualTo("쉬엄쉬엄 가고 싶어요");
		assertThat(codesOf(data.get("reasonCodes"))).containsExactly("ADD_REST");
		assertAllTimestampsAreKst(data);
	}

	@Test
	@DisplayName("AC-RP-P7 동결 구간이 없으면(전체 재계획) after 의 모든 항목이 새 항목이고 afterTiming.departureTime 이 currentTime 이다")
	void fullReplanShape() throws Exception {
		Prepared prepared = prepare(false);

		JsonNode data = proposed(prepared.editCase(), prepared.request().at("09:30"));

		JsonNode after = data.get("after");
		for (JsonNode item : after) {
			assertThat(item.get("itemId").isNull()).isTrue();
			assertThat(item.get("addedVia").stringValue()).isEqualTo("REPLAN");
		}
		assertThat(instantOf(data.get("afterTiming").get("departureTime"))).isEqualTo(instantAt("09:30"));
		assertThat(instantOf(data.get("beforeTiming").get("departureTime")))
				.isEqualTo(EditFixtures.DEPARTURE.toInstant());
		assertThat(data.get("before").size()).isEqualTo(5);
	}

	// =====================================================================
	// P8·P9 LLM 실패·해석 결과
	// =====================================================================

	@Test
	@DisplayName("AC-RP-P8 interpretReplan 이 LLM_CALL_FAILED 를 던지면 502 이고 CandidateSearch·TravelTimeService 는 0회, DB 는 그대로다")
	void llmFailureIsBadGateway() throws Exception {
		Prepared prepared = prepare(false);
		String state = stateOf(prepared.editCase().id());
		conditionExtraction.script().failWith(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		MvcResult result = propose(prepared.editCase(), Req.textOnly(TEXT_ONLY).at("09:00"));

		assertRejectedWithoutChange(result, prepared.editCase(), state, ErrorCode.LLM_CALL_FAILED, null);
		assertThat(conditionExtraction.script().callCount()).isEqualTo(1);
		assertThat(candidateSearch.log().count()).isZero();
		assertThat(travelTimeService.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-RP-P9 해석 결과가 빈 목록이면 400 MSG_NOT_UNDERSTOOD, [UNAVAILABLE] 뿐이면 400 MSG_UNAVAILABLE 이고 포트(후보·이동시간)는 0회다")
	void unusableInterpretationIsRejected() throws Exception {
		Prepared prepared = prepare(false);
		String state = stateOf(prepared.editCase().id());
		Req text = Req.textOnly(TEXT_ONLY).at("09:00");

		conditionExtraction.script().respondWith(List.of());
		assertRejectedWithoutChange(propose(prepared.editCase(), text), prepared.editCase(), state,
				ErrorCode.INVALID_REQUEST, MSG_NOT_UNDERSTOOD);
		conditionExtraction.script().respondWith(ReplanReason.UNAVAILABLE);
		assertRejectedWithoutChange(propose(prepared.editCase(), text), prepared.editCase(), state,
				ErrorCode.INVALID_REQUEST, MSG_UNAVAILABLE);

		assertThat(conditionExtraction.script().callCount()).isEqualTo(2);
		assertThat(candidateSearch.log().count()).isZero();
		assertThat(travelTimeService.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-RP-P9 해석 결과에서 UNAVAILABLE·null·중복은 걸러 내고 나머지만 선언 순서로 진행한다(응답 reasonCodes)")
	void interpretationIsSanitized() throws Exception {
		Prepared prepared = prepare(false);
		conditionExtraction.script().respondWith(
				Arrays.asList(ReplanReason.UNAVAILABLE, ReplanReason.ADD_REST, null, ReplanReason.ADD_REST,
						ReplanReason.REDUCE_WALK));

		JsonNode data = proposed(prepared.editCase(), Req.textOnly(TEXT_ONLY).at("09:00"));

		assertThat(codesOf(data.get("reasonCodes"))).containsExactly("REDUCE_WALK", "ADD_REST");
		assertThat(data.get("reasonText").stringValue()).isEqualTo(TEXT_REDUCE_WALK + " " + TEXT_ADD_REST);
	}

	@Test
	@DisplayName("AC-RP-V9 중복·순서가 다른 코드(ADD_REST,REDUCE_WALK,ADD_REST)와 선언 순서 코드는 응답이 같고 reasonCodes 는 REDUCE_WALK,ADD_REST 다")
	void codesAreNormalized() throws Exception {
		Prepared prepared = prepare(false);

		JsonNode shuffled = proposed(prepared.editCase(), Req.ofNames("ADD_REST", "REDUCE_WALK", "ADD_REST").at("09:00"));
		JsonNode ordered = proposed(prepared.editCase(), Req.ofNames("REDUCE_WALK", "ADD_REST").at("09:00"));

		assertThat(shuffled).isEqualTo(ordered);
		assertThat(codesOf(shuffled.get("reasonCodes"))).containsExactly("REDUCE_WALK", "ADD_REST");
	}

	// =====================================================================
	// V 검증 (통합: 실제 보안·바인딩)
	// =====================================================================

	static Stream<Arguments> invalidRequests() {
		return Stream.of(
				Arguments.of("코드 [] · 텍스트 없음", new Req(List.of(), null, DEFAULT_TIME, 35.8, 127.1), MSG_NO_REASON),
				Arguments.of("코드 없음 · 텍스트 공백", new Req(null, "   ", DEFAULT_TIME, 35.8, 127.1), MSG_NO_REASON),
				Arguments.of("UNAVAILABLE 단독", Req.ofNames("UNAVAILABLE"), MSG_UNAVAILABLE),
				Arguments.of("REDUCE_WALK + UNAVAILABLE", Req.ofNames("REDUCE_WALK", "UNAVAILABLE"), MSG_UNAVAILABLE),
				Arguments.of("위도 90.0001", new Req(List.of("DELAY"), null, DEFAULT_TIME, 90.0001, 127.1),
						"currentLat: 위도는 -90 이상 90 이하여야 합니다."),
				Arguments.of("경도 -180.0001", new Req(List.of("DELAY"), null, DEFAULT_TIME, 35.8, -180.0001),
						"currentLng: 경도는 -180 이상 180 이하여야 합니다."));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("invalidRequests")
	@DisplayName("AC-RP-V2·V3·V5 잘못된 요청은 400 INVALID_REQUEST(규범 메시지)이고 포트 호출 0·DB 불변이다")
	void invalidRequestsAreRejectedBeforeAnyCall(String label, Req request, String message) throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		String state = stateOf(editCase.id());

		MvcResult result = propose(editCase, request);

		assertRejectedWithoutChange(result, editCase, state, ErrorCode.INVALID_REQUEST, message);
		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-RP-V4·V6 허용값 밖 코드(KEEP_GROUP_BUS·소문자)와 오프셋 없는 currentTime·본문 누락은 400 이다")
	void malformedBodiesAreRejected() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		String state = stateOf(editCase.id());

		for (String body : List.of(
				Req.ofNames("KEEP_GROUP_BUS").json(),
				Req.ofNames("delay").json(),
				Req.of(ReplanReason.DELAY).atIso("2026-10-17T09:00:00").json(),
				"{\"reasonCodes\":[\"DELAY\"],\"currentLat\":35.8,\"currentLng\":127.1}",
				"{\"reasonCodes\":[\"DELAY\"],\"currentTime\":\"2026-10-17T09:00:00+09:00\",\"currentLng\":127.1}",
				"{not json")) {
			MvcResult result = callPropose(editCase.token(), editCase.id(), body);
			assertRejectedWithoutChange(result, editCase, state, ErrorCode.INVALID_REQUEST, null);
		}
		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-RP-V8 검증이 조회보다 먼저다: 없는 Journey·남의 Journey + 잘못된 본문 → 400(404·403 아님), 없는 Journey + 올바른 본문 → 404 (제안·확정)")
	void validationPrecedesLookup() throws Exception {
		Caller caller = newGuest();
		EditCase other = newFullCase();
		String missing = UUID.randomUUID().toString();
		String invalid = new Req(List.of(), null, DEFAULT_TIME, CURRENT.lat(), CURRENT.lng()).json();
		String valid = Req.of(ReplanReason.DELAY).json();

		for (boolean confirm : new boolean[] { false, true }) {
			MvcResult missingInvalid = confirm ? callConfirm(caller.token(), missing, invalid)
					: callPropose(caller.token(), missing, invalid);
			MvcResult otherInvalid = confirm ? callConfirm(caller.token(), other.id(), invalid)
					: callPropose(caller.token(), other.id(), invalid);
			MvcResult missingValid = confirm ? callConfirm(caller.token(), missing, valid)
					: callPropose(caller.token(), missing, valid);

			assertThat(ApiJson.error(missingInvalid, ErrorCode.INVALID_REQUEST).get("message").stringValue())
					.isEqualTo(MSG_NO_REASON);
			ApiJson.error(otherInvalid, ErrorCode.INVALID_REQUEST);
			ApiJson.error(missingValid, ErrorCode.JOURNEY_NOT_FOUND);
		}
		assertNoPortCalls();
	}

	// =====================================================================
	// F 동결 구간·시각 검증·보조 지점
	// =====================================================================

	@Test
	@DisplayName("AC-RP-F1 완료·건너뜀 장소는 후보 풀에 높은 점수로 있어도 after 의 새 항목에 다시 나오지 않는다(1·2 완료, 1·3 완료=2번 건너뜀)")
	void completedAndSkippedPlacesNeverReappear() throws Exception {
		EditCase twoDone = newFrozenCase();
		usePool(poolWithFrozenPlaces());

		JsonNode data = proposed(twoDone, Req.of(ReplanReason.DELAY).at("11:10"));

		List<Long> frozenRefs = List.of(spot(1).placeRefId(), spot(2).placeRefId());
		List<Long> afterRefs = refIds(data.get("after"));
		assertThat(afterRefs.subList(0, 2)).containsExactlyElementsOf(frozenRefs);
		assertThat(afterRefs.subList(2, afterRefs.size())).isNotEmpty().doesNotContainAnyElementsOf(frozenRefs);
		assertThat(candidateSearch.log().count()).isEqualTo(1);

		EditCase skipped = newReplanCase(EditFixtures.scenario().completed(1, 3));
		usePool(List.of(spot(2).candidate(0.99), spot(1).candidate(0.98), spot(3).candidate(0.97), experience(),
				sight()));

		JsonNode skipData = proposed(skipped, Req.of(ReplanReason.DELAY).at("12:00"));

		List<Long> skipRefs = refIds(skipData.get("after"));
		assertThat(skipRefs.subList(0, 3)).containsExactly(spot(1).placeRefId(), spot(2).placeRefId(),
				spot(3).placeRefId());
		assertThat(skipRefs.subList(3, skipRefs.size())).isNotEmpty().doesNotContain(spot(1).placeRefId(),
				spot(2).placeRefId(), spot(3).placeRefId());
	}

	@Test
	@DisplayName("AC-RP-F7 currentTime 이 마지막 완료 항목 출발(10:55)보다 이르면 400 MSG_BEFORE_FROZEN(포트 0·DB 불변), 같으면 200 이며 완료 항목이 없으면 이 검사가 없다")
	void currentTimeBeforeFrozenDeparture() throws Exception {
		EditCase frozen = newFrozenCase();
		usePool(poolWithFrozenPlaces());
		String state = stateOf(frozen.id());

		MvcResult early = propose(frozen, Req.of(ReplanReason.DELAY).at("10:54"));

		assertRejectedWithoutChange(early, frozen, state, ErrorCode.INVALID_REQUEST, MSG_BEFORE_FROZEN);
		assertNoPortCalls();
		assertThat(proposed(frozen, Req.of(ReplanReason.DELAY).at("10:55")).get("after").size()).isGreaterThan(2);

		EditCase none = newFullCase();
		usePool(richPool());
		assertThat(proposed(none, Req.of(ReplanReason.DELAY).at("07:00")).get("after").size()).isGreaterThan(0);
	}

	@Test
	@DisplayName("AC-RP-F8 currentTime 의 일정 날짜가 다르면 400 MSG_OTHER_DATE(포트 0)이고 날짜는 Asia/Seoul 기준이다(Z 로 보낸 같은 날 새벽도 통과)")
	void otherDateIsRejectedInSeoulTime() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		String state = stateOf(editCase.id());

		MvcResult nextDay = propose(editCase, Req.of(ReplanReason.DELAY).atIso("2026-10-18T09:00:00+09:00"));
		MvcResult utcNextSeoulDay = propose(editCase, Req.of(ReplanReason.DELAY).atIso("2026-10-17T15:30:00Z"));

		assertRejectedWithoutChange(nextDay, editCase, state, ErrorCode.INVALID_REQUEST, MSG_OTHER_DATE);
		assertRejectedWithoutChange(utcNextSeoulDay, editCase, state, ErrorCode.INVALID_REQUEST, MSG_OTHER_DATE);
		assertNoPortCalls();
		JsonNode utcPreviousDay = proposed(editCase, Req.of(ReplanReason.DELAY).atIso("2026-10-16T16:30:00Z"));
		assertThat(utcPreviousDay.get("after").size()).isGreaterThan(0);
		assertThat(instantOf(utcPreviousDay.get("afterTiming").get("departureTime")))
				.isEqualTo(java.time.Instant.parse("2026-10-16T16:30:00Z"));
	}

	@Test
	@DisplayName("AC-RP-F10 buildMatrix 는 요청당 정확히 1회, origin 이 현재 위치이고 후보 수 = 풀 + 보조 지점(귀가지, 동결 구간이 있으면 마지막 동결 항목)이다. 현재 위치 == 출발지이면 귀가지 보조 지점이 없다")
	void travelMatrixIsBuiltOnceWithAuxiliaryPoints() throws Exception {
		EditCase full = newFullCase();
		usePool(richPool());
		proposed(full, Req.of(ReplanReason.DELAY).at("09:00"));
		assertThat(travelTimeService.log().calls()).hasSize(1);
		Request fullRequest = travelTimeService.log().calls().get(0).argument();
		assertThat(fullRequest.origin()).isEqualTo(CURRENT);
		assertThat(fullRequest.candidateCount()).as("풀 5 + 귀가지").isEqualTo(6);
		assertThat(fullRequest.transport()).isEqualTo(TransportType.PRIVATE_CAR);

		travelTimeService.reset();
		EditCase frozen = newFrozenCase();
		usePool(poolWithFrozenPlaces());
		proposed(frozen, Req.of(ReplanReason.DELAY).at("11:10"));
		assertThat(travelTimeService.log().calls()).hasSize(1);
		assertThat(travelTimeService.log().calls().get(0).argument().candidateCount())
				.as("동결 장소 2곳을 뺀 풀 3 + 마지막 동결 항목 + 귀가지").isEqualTo(5);

		travelTimeService.reset();
		proposed(frozen, Req.of(ReplanReason.DELAY).at("11:10").from(EditFixtures.ORIGIN));
		assertThat(travelTimeService.log().calls()).hasSize(1);
		assertThat(travelTimeService.log().calls().get(0).argument().origin()).isEqualTo(EditFixtures.ORIGIN);
		assertThat(travelTimeService.log().calls().get(0).argument().candidateCount())
				.as("현재 위치 == 출발지: 풀 3 + 마지막 동결 항목").isEqualTo(4);

		travelTimeService.reset();
		proposed(full, Req.of(ReplanReason.DELAY).at("09:00").from(EditFixtures.ORIGIN));
		assertThat(travelTimeService.log().calls().get(0).argument().candidateCount()).as("풀 5 만").isEqualTo(5);
	}

	// =====================================================================
	// K 후보 0건·마감 초과·기타 오류
	// =====================================================================

	@Test
	@DisplayName("AC-RP-K1 CandidateSearch 가 빈 목록이면 400 NO_CANDIDATE 메시지이고 TravelTimeService 는 0회·DB 불변이다")
	void emptySearchResult() throws Exception {
		EditCase editCase = newFullCase();
		usePool(List.of());
		String state = stateOf(editCase.id());

		MvcResult result = propose(editCase, Req.of(ReplanReason.DELAY).at("09:00"));

		assertRejectedWithoutChange(result, editCase, state, ErrorCode.INVALID_REQUEST, MSG_NO_CANDIDATE);
		assertThat(candidateSearch.log().count()).isEqualTo(1);
		assertThat(travelTimeService.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-RP-K2 후보가 모두 동결 장소이거나 REDUCE_WALK 로 전부 걸러지면 400 NO_CANDIDATE 메시지이고 TravelTimeService 는 0회다")
	void poolEmptiedByFrozenOrReduceWalk() throws Exception {
		EditCase frozen = newFrozenCase();
		usePool(List.of(spot(1).candidate(), spot(2).candidate()));
		String frozenState = stateOf(frozen.id());

		MvcResult onlyFrozen = propose(frozen, Req.of(ReplanReason.DELAY).at("11:10"));

		assertRejectedWithoutChange(onlyFrozen, frozen, frozenState, ErrorCode.INVALID_REQUEST, MSG_NO_CANDIDATE);
		assertThat(travelTimeService.log().count()).isZero();

		EditCase full = newFullCase();
		usePool(List.of(trailNormal()));
		String fullState = stateOf(full.id());

		MvcResult filtered = propose(full, Req.of(ReplanReason.REDUCE_WALK).at("09:00"));

		assertRejectedWithoutChange(filtered, full, fullState, ErrorCode.INVALID_REQUEST, MSG_NO_CANDIDATE);
		assertThat(travelTimeService.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-RP-K3 currentTime 이 가용 종료(18:00)에 가까워 귀가 마감을 지킬 수 없으면 400 MSG_NO_FIT 이며 NO_CANDIDATE 와 메시지로 구분된다(동결 구간이 있어도 400, DB 불변)")
	void nothingFitsBeforeDeadline() throws Exception {
		EditCase full = newFullCase();
		usePool(richPool());
		String fullState = stateOf(full.id());
		EditCase frozen = newFrozenCase();
		usePool(poolWithFrozenPlaces());
		String frozenState = stateOf(frozen.id());

		MvcResult fullResult = propose(full, Req.of(ReplanReason.DELAY).at("17:50"));
		MvcResult frozenResult = propose(frozen, Req.of(ReplanReason.DELAY).at("17:50"));

		assertRejectedWithoutChange(fullResult, full, fullState, ErrorCode.INVALID_REQUEST, MSG_NO_FIT);
		assertRejectedWithoutChange(frozenResult, frozen, frozenState, ErrorCode.INVALID_REQUEST, MSG_NO_FIT);
		assertThat(MSG_NO_FIT).isNotEqualTo(MSG_NO_CANDIDATE);
	}

	@Test
	@DisplayName("AC-RP-K4 귀가 도착 == 가용 종료(10:00)이면 200(슬롯 1개), 1분 일찍 끝나는 가용 종료(09:59)이면 400 MSG_NO_FIT 이다")
	void deadlineBoundary() throws Exception {
		PlaceCandidateDto only = sight();
		PlaceCandidateDto originMarker = new PlaceCandidateDto(only.placeType(), 0L, "귀가지", only.category(),
				EditFixtures.ORIGIN, only.source(), null, null, null, null, null, 0.0);
		TravelTimeMatrix tenMinuteLegs = new StubTravelTimeService().defaultLegMin(10)
				.buildMatrix(CURRENT, List.of(only, originMarker), TransportType.PRIVATE_CAR);

		EditCase exact = newReplanCase(EditFixtures.scenario(), plainSession().withTimes("08:00", "10:00"));
		usePool(List.of(only));
		travelTimeService.respondWith(tenMinuteLegs);
		JsonNode fits = proposed(exact, Req.of(ReplanReason.DELAY).at("09:00"));

		assertThat(fits.get("after").size()).isEqualTo(1);
		assertThat(instantOf(fits.get("afterTiming").get("returnArrivalTime"))).isEqualTo(instantAt("10:00"));

		EditCase oneMinuteShort = newReplanCase(EditFixtures.scenario(), plainSession().withTimes("08:00", "09:59"));
		usePool(List.of(only));
		travelTimeService.respondWith(tenMinuteLegs);
		String state = stateOf(oneMinuteShort.id());

		MvcResult late = propose(oneMinuteShort, Req.of(ReplanReason.DELAY).at("09:00"));

		assertRejectedWithoutChange(late, oneMinuteShort, state, ErrorCode.INVALID_REQUEST, MSG_NO_FIT);
	}

	@Test
	@DisplayName("AC-RP-K5 journey.session_id 가 NULL 이면 404 SESSION_NOT_FOUND 이고 포트 호출은 0이다")
	void journeyWithoutSession() throws Exception {
		EditCase editCase = newEditCaseWithoutSession(EditFixtures.scenario());
		travelTimeService.reset();
		String state = stateOf(editCase.id());

		MvcResult result = propose(editCase, Req.of(ReplanReason.DELAY).at("09:00"));

		assertRejectedWithoutChange(result, editCase, state, ErrorCode.SESSION_NOT_FOUND, null);
		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-RP-K6 출발 시각·출발지 좌표가 NULL 인 Journey 는 400 MSG_NO_TIMING 이고 포트 호출은 0이다")
	void journeyWithoutDepartureInformation() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), plainSession());
		UUID journeyId = fixtures.insertJourneyWithItems(
				JourneySpec.of(owner.userId()).withSessionId(sessionId).withoutDeparture(), 2);
		String before = stateOf(journeyId.toString());

		MvcResult result = callPropose(owner.token(), journeyId.toString(), Req.of(ReplanReason.DELAY).json());

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(ApiJson.body(result).get("error").get("message").stringValue()).isEqualTo(MSG_NO_TIMING);
		assertThat(stateOf(journeyId.toString())).isEqualTo(before);
		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-RP-K7 이동시간 ROUTE_CALL_FAILED 는 502, 행렬 구간 누락은 500 INTERNAL_ERROR(기본 메시지, 좌표 없음)이고 DB 는 그대로다")
	void portFailures() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		String state = stateOf(editCase.id());
		travelTimeService.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));

		assertRejectedWithoutChange(propose(editCase, Req.of(ReplanReason.DELAY).at("09:00")), editCase, state,
				ErrorCode.ROUTE_CALL_FAILED, null);

		travelTimeService.reset();
		travelTimeService.respondWith(TravelTimeMatrix.empty());
		MvcResult missingLegs = propose(editCase, Req.of(ReplanReason.DELAY).at("09:00"));

		ApiJson.errorWithDefaultMessage(missingLegs, ErrorCode.INTERNAL_ERROR);
		ContractAssertions.assertNoLeak(missingLegs, "35.8", "127.1");
		assertThat(stateOf(editCase.id())).isEqualTo(state);
	}

	@Test
	@DisplayName("AC-RP-K8 프로필 행이 없는 게스트도 200(체력 NORMAL)이고 프로필이 LIGHT 이면 총 탐방 상한 300분이 적용되어 같은 풀에서 탐방 시간이 줄어든다")
	void staminaProfileApplies() throws Exception {
		PlaceCandidateDto longTrail = new PlaceCandidateDto(trailNormal().placeType(), trailNormal().placeRefId(),
				"긴 코스", trailNormal().category(), near(1), trailNormal().source(), null, 150, null, 150, null, 0.9);
		PlaceCandidateDto longFood = new PlaceCandidateDto(food().placeType(), food().placeRefId(), "긴 식사",
				food().category(), near(3), food().source(), null, 60, null, null, null, 0.8);
		PlaceCandidateDto longSight = new PlaceCandidateDto(sight().placeType(), sight().placeRefId(), "긴 관광",
				sight().category(), near(4), sight().source(), null, 90, null, null, null, 0.7);
		PlaceCandidateDto longExperience = new PlaceCandidateDto(experience().placeType(), experience().placeRefId(),
				"긴 체험", experience().category(), near(5), experience().source(), null, 100, null, null, null, 0.6);
		List<PlaceCandidateDto> pool = List.of(longTrail, longFood, longSight, longExperience);

		EditCase guest = newFullCase();
		usePool(pool);
		JsonNode normal = proposed(guest, Req.of(ReplanReason.DELAY).at("08:30"));

		EditCase light = newFullCase();
		jdbc.update("insert into user_profile (user_id, stamina_level) values (?, ?)", light.owner().userId(),
				"가볍게");
		usePool(pool);
		JsonNode limited = proposed(light, Req.of(ReplanReason.DELAY).at("08:30"));

		assertThat(tourMinutes(listOf(normal.get("after")))).as("NORMAL 상한 480").isGreaterThan(300)
				.isLessThanOrEqualTo(480);
		assertThat(tourMinutes(listOf(limited.get("after")))).as("LIGHT 상한 300").isLessThanOrEqualTo(300);
		assertThat(limited.get("after").size()).isLessThanOrEqualTo(normal.get("after").size());
	}

	// =====================================================================
	// T 시각
	// =====================================================================

	@Test
	@DisplayName("AC-RP-T1 currentTime 을 Z·-05:00·+09:00 으로 보내도(같은 순간) 응답은 같고 모든 시각이 +09:00 으로 끝난다")
	void timestampsAreSeoulOffsetWhateverTheRequestOffset() throws Exception {
		Prepared prepared = prepare(false);
		Req base = prepared.request();

		JsonNode seoul = proposed(prepared.editCase(), base.atIso("2026-10-17T09:00:00+09:00"));
		JsonNode utc = proposed(prepared.editCase(), base.atIso("2026-10-17T00:00:00Z"));
		JsonNode newYork = proposed(prepared.editCase(), base.atIso("2026-10-16T19:00:00-05:00"));

		assertAllTimestampsAreKst(seoul);
		assertAllTimestampsAreKst(utc);
		assertAllTimestampsAreKst(newYork);
		assertThat(utc).isEqualTo(seoul);
		assertThat(newYork).isEqualTo(seoul);
		assertThat(seoul.get("afterTiming").get("departureTime").stringValue()).isEqualTo("2026-10-17T09:00:00+09:00");
	}

	@Test
	@DisplayName("AC-RP-T2 DB 에 UTC 로 저장된 Journey 를 제안하면 before·beforeTiming·after 가 +09:00 이고 같은 순간(toInstant)이다")
	void utcStoredJourneyIsServedInSeoulOffset() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), plainSession());
		UUID journeyId = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withSessionId(sessionId), 3);
		usePool(richPool());
		List<ItemRow> stored = itemRows(journeyId.toString());

		JsonNode data = ApiJson.successData(callPropose(owner.token(), journeyId.toString(),
				Req.of(ReplanReason.DELAY).at("10:00").json()), 200);

		assertAllTimestampsAreKst(data);
		assertThat(data.get("before").size()).isEqualTo(3);
		for (int index = 0; index < 3; index++) {
			assertThat(instantOf(data.get("before").get(index).get("arrivalTime")))
					.isEqualTo(stored.get(index).arrivalTime().toInstant());
			assertThat(instantOf(data.get("before").get(index).get("departureTime")))
					.isEqualTo(stored.get(index).departureTime().toInstant());
		}
		assertThat(instantOf(data.get("beforeTiming").get("departureTime")))
				.isEqualTo(JourneyDbFixtures.DEPARTURE_UTC.toInstant());
		assertThat(data.get("beforeTiming").get("departureTime").stringValue()).endsWith(KST_SUFFIX);
		assertThat(instantOf(data.get("afterTiming").get("departureTime"))).isEqualTo(instantAt("10:00"));
	}

	// =====================================================================
	// 종료된 Journey·상태
	// =====================================================================

	@Test
	@DisplayName("AC-RP-A6 종료(COMPLETED)된 Journey 의 제안은 409 INVALID_STATUS_TRANSITION(규범 메시지)이고 포트·LLM 은 0회, PLANNING·IN_PROGRESS 는 200 이다")
	void closedJourneyCannotBeProposed() throws Exception {
		EditCase closed = newReplanCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED));
		EditCase planning = newReplanCase(EditFixtures.scenario().status(JourneyStatus.PLANNING));
		EditCase inProgress = newReplanCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS).completed(1, 2));
		usePool(richPool());
		String closedState = stateOf(closed.id());

		MvcResult rejected = propose(closed, Req.textOnly(TEXT_ONLY).at("11:10"));

		assertRejectedWithoutChange(rejected, closed, closedState, ErrorCode.INVALID_STATUS_TRANSITION, MSG_CLOSED);
		assertNoPortCalls();
		assertThat(proposed(planning, Req.of(ReplanReason.DELAY).at("09:00")).get("after").size()).isGreaterThan(0);
		usePool(poolWithFrozenPlaces());
		assertThat(proposed(inProgress, Req.of(ReplanReason.DELAY).at("11:10")).get("after").size()).isGreaterThan(2);
	}

	// =====================================================================
	// Q1 응답시간
	// =====================================================================

	@Test
	@Timeout(10)
	@DisplayName("AC-RP-Q1 Fake 포트 환경에서 동결 구간이 있는 복합 사유 제안이 10초 이내에 끝난다")
	void frozenProposalFinishesWithinTenSeconds() throws Exception {
		Prepared prepared = prepare(true);

		JsonNode data = proposed(prepared.editCase(), prepared.request().withCodes(ReplanReason.REDUCE_WALK,
				ReplanReason.ADD_REST, ReplanReason.PREFER_TRANSIT));

		assertThat(data.get("after").size()).isGreaterThan(2);
	}

	@Test
	@Timeout(10)
	@DisplayName("AC-RP-Q1 Fake 포트 환경에서 전체 재계획(자유 텍스트) 제안이 10초 이내에 끝난다")
	void fullProposalFinishesWithinTenSeconds() throws Exception {
		Prepared prepared = prepare(false);
		conditionExtraction.script().respondWith(ReplanReason.WEATHER, ReplanReason.DELAY);

		JsonNode data = proposed(prepared.editCase(), Req.textOnly(TEXT_ONLY).at("09:00"));

		assertThat(data.get("after").size()).isGreaterThan(0);
	}
}
