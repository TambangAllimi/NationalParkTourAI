package com.npjourney.journey.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanProposalResponseDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import com.npjourney.journey.replan.ReplanFixtures;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.lang.reflect.RecordComponent;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

/**
 * docs/contracts/replan.{propose,confirm}.json (AC-RP-C1·C2·C4). 계약은 키 집합이 규칙이고 값은 예시이지만, 예시끼리
 * (before/after, 동결·연결·새 구간, 시각, 휴식 관계식)와 Handoff 2.2·2.10 의 규범 문자열과는 어긋나지 않아야 한다.
 * 실제 응답과의 값 비교(AC-RP-C3)는 WebMvc·통합 테스트가 한다.
 */
@DisplayName("docs/contracts 재계획 계약 파일 (EDT-05·06, AC-RP-C1·C2·C4)")
class JourneyReplanContractFilesTest {

	private static final String PROPOSE = "replan.propose.json";
	private static final String CONFIRM = "replan.confirm.json";
	private static final String JOURNEY_GET = "journey.get.json";
	private static final String DATA_200 = "/responses/200/data";
	private static final String FULL_REPLAN = "/variants/fullReplan/response/data";
	private static final String KST_SUFFIX = "+09:00";
	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();
	private static final Set<String> REQUEST_KEYS = new TreeSet<>(List.of("reasonCodes", "targetItemId", "reasonText",
			"currentTime", "currentLat", "currentLng"));

	// ---- 도우미 ----

	private static Set<String> componentNames(Class<?> record) {
		return Arrays.stream(record.getRecordComponents()).map(RecordComponent::getName)
				.collect(Collectors.toCollection(TreeSet::new));
	}

	private static JsonNode node(String file, String pointer) {
		return ApiJson.contract(file).at(pointer);
	}

	private static OffsetDateTime time(JsonNode node, String key) {
		return OffsetDateTime.parse(node.get(key).stringValue());
	}

	private static List<JsonNode> list(JsonNode array) {
		List<JsonNode> nodes = new ArrayList<>();
		array.forEach(nodes::add);
		return nodes;
	}

	private static long minutes(OffsetDateTime from, OffsetDateTime to) {
		return Duration.between(from, to).toMinutes();
	}

	/** 객체는 키 집합이 같고, 배열은 첫 원소끼리 같은 모양이다(길이는 비교하지 않는다). */
	private static void assertSameKeysDeep(JsonNode actual, JsonNode expected, String path) {
		if (actual.isNull() || expected.isNull()) {
			return;
		}
		if (expected.isObject()) {
			assertThat(actual.isObject()).as("%s 는 객체여야 한다", path).isTrue();
			assertThat(ApiJson.keys(actual)).as("%s 키 집합", path).isEqualTo(ApiJson.keys(expected));
			for (String key : ApiJson.keys(expected)) {
				assertSameKeysDeep(actual.get(key), expected.get(key), path + "." + key);
			}
		}
		else if (expected.isArray() && expected.size() > 0 && actual.size() > 0) {
			assertSameKeysDeep(actual.get(0), expected.get(0), path + "[0]");
		}
	}

	private static List<ReplanReason> codesOf(JsonNode data) {
		return list(data.get("reasonCodes")).stream().map(code -> ReplanReason.valueOf(code.stringValue())).toList();
	}

	private static int frozenCountOf(JsonNode after) {
		int frozen = 0;
		while (frozen < after.size() && !after.get(frozen).get("itemId").isNull()) {
			frozen++;
		}
		return frozen;
	}

	// ---- C1 ----

	@ParameterizedTest(name = "[{index}] {0} → {1} {2} {3}")
	@CsvSource({
			PROPOSE + ", EDT-05, POST, /api/v1/journeys/{journeyId}/replan",
			CONFIRM + ", EDT-06, POST, /api/v1/journeys/{journeyId}/replan/confirm"})
	@DisplayName("AC-RP-C1 계약 파일이 JSON 으로 파싱되고 id·request.method·request.path 가 Handoff 2.1 과 같다")
	void parsesWithIdMethodAndPath(String file, String id, String method, String path) {
		JsonNode contract = ApiJson.contract(file);

		assertThat(contract.isObject()).isTrue();
		assertThat(contract.get("id").stringValue()).isEqualTo(id);
		assertThat(contract.at("/request/method").stringValue()).isEqualTo(method);
		assertThat(contract.at("/request/path").stringValue()).isEqualTo(path);
		assertThat(contract.at("/request/headers/Authorization").stringValue()).startsWith("Bearer ");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource({PROPOSE, CONFIRM})
	@DisplayName("AC-RP-C1 200 응답은 기존 계약과 같은 {success,data,error} 래퍼이고 error=null 이다(실제 ApiResultDto 와 같은 모양)")
	void successResponseUsesTheEnvelope(String file) {
		JsonNode ok = node(file, "/responses/200");

		assertThat(ApiJson.keys(ok)).isEqualTo(new TreeSet<>(List.of("success", "data", "error")));
		assertThat(ok.get("success").booleanValue()).isTrue();
		assertThat(ok.get("error").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-RP-C1 variants.fullReplan.response 도 200 래퍼({success,data,error})다")
	void fullReplanVariantUsesTheEnvelope() {
		JsonNode ok = node(PROPOSE, "/variants/fullReplan/response");

		assertThat(ApiJson.keys(ok)).isEqualTo(new TreeSet<>(List.of("success", "data", "error")));
		assertThat(ok.get("error").isNull()).isTrue();
	}

	// ---- C2: 키 집합 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource({"/responses/200/data", "/variants/fullReplan/response/data"})
	@DisplayName("AC-RP-C2 EDT-05 data 키가 ReplanProposalResponseDto 6개이고 before·after 항목 18키·timing 6키·reasonCodes 는 문자열이다")
	void proposeKeysMatchDto(String pointer) {
		JsonNode data = node(PROPOSE, pointer);

		assertThat(ApiJson.keys(data)).isEqualTo(componentNames(ReplanProposalResponseDto.class));
		for (String list : List.of("before", "after")) {
			assertThat(data.get(list).isArray()).isTrue();
			assertThat(data.get(list).size()).isGreaterThan(0);
			for (JsonNode item : data.get(list)) {
				assertThat(ApiJson.keys(item)).isEqualTo(componentNames(JourneyItemResponseDto.class));
			}
		}
		assertThat(ApiJson.keys(data.get("beforeTiming"))).isEqualTo(componentNames(JourneyTimingDto.class));
		assertThat(ApiJson.keys(data.get("afterTiming"))).isEqualTo(componentNames(JourneyTimingDto.class));
		assertThat(data.get("reasonText").isString()).isTrue();
		assertThat(data.get("reasonCodes").size()).isGreaterThan(0);
		for (JsonNode code : data.get("reasonCodes")) {
			assertThat(code.isString()).isTrue();
		}
	}

	@Test
	@DisplayName("AC-RP-C2 EDT-06 200 data 는 JourneyResponseDto 17키이고 journey.get.json 200 data 와 같은 모양(assertSameKeysDeep)이다")
	void confirmKeysMatchJourneyResponse() {
		JsonNode data = node(CONFIRM, DATA_200);

		assertThat(ApiJson.keys(data)).isEqualTo(componentNames(JourneyResponseDto.class));
		assertSameKeysDeep(data, node(JOURNEY_GET, DATA_200), "data");
		for (JsonNode item : data.get("items")) {
			assertThat(ApiJson.keys(item)).isEqualTo(componentNames(JourneyItemResponseDto.class));
		}
	}

	@Test
	@DisplayName("AC-RP-C2 요청 본문 키는 ReplanRequestDto·ReplanConfirmRequestDto 의 6개 구성요소와 같고 모든 예시 본문이 Bean Validation 을 통과한다")
	void requestBodiesMatchDtos() {
		assertThat(componentNames(ReplanRequestDto.class)).isEqualTo(REQUEST_KEYS);
		assertThat(componentNames(ReplanConfirmRequestDto.class)).isEqualTo(REQUEST_KEYS);

		for (String file : List.of(PROPOSE, CONFIRM)) {
			List<JsonNode> bodies = new ArrayList<>();
			bodies.add(node(file, "/request/body"));
			node(file, "/request/bodyVariants").forEach(bodies::add);
			for (JsonNode body : bodies) {
				assertThat(REQUEST_KEYS).as("%s 본문 키", file).containsAll(ApiJson.keys(body));
				assertThat(body.has("currentTime") && body.has("currentLat") && body.has("currentLng"))
						.as("%s 필수 필드", file).isTrue();
				boolean hasCodes = body.has("reasonCodes") && body.get("reasonCodes").size() > 0;
				boolean hasText = body.has("reasonText") && !body.get("reasonText").isNull()
						&& !body.get("reasonText").stringValue().isBlank();
				assertThat(hasCodes || hasText).as("%s 예시는 코드 또는 텍스트가 있어야 한다", file).isTrue();
				assertThat(VALIDATOR.validate(requestOf(body))).as("%s 예시 본문의 Bean Validation", file).isEmpty();
				assertThat(time(body, "currentTime").getOffset()).isNotNull();
			}
		}
		assertThat(node(PROPOSE, "/variants/fullReplan/request").has("currentTime")).isTrue();
	}

	private static ReplanRequestDto requestOf(JsonNode body) {
		List<ReplanReason> codes = body.has("reasonCodes") && !body.get("reasonCodes").isNull()
				? list(body.get("reasonCodes")).stream().map(code -> ReplanReason.valueOf(code.stringValue())).toList()
				: null;
		String text = body.has("reasonText") && !body.get("reasonText").isNull()
				? body.get("reasonText").stringValue() : null;
		return new ReplanRequestDto(codes, null, text, time(body, "currentTime"), body.get("currentLat").doubleValue(),
				body.get("currentLng").doubleValue());
	}

	// ---- C4: 예시 정합성 ----

	@Test
	@DisplayName("AC-RP-C4 동결 구간(앞쪽 itemId 유지 항목)은 before 와 모든 값이 같고 연결 항목은 travelTimeToNextMin·travelEstimated 만 다를 수 있다")
	void frozenItemsKeepValuesAndOnlyBoundaryTravelChanges() {
		for (String pointer : List.of(DATA_200, FULL_REPLAN)) {
			JsonNode data = node(PROPOSE, pointer);
			JsonNode before = data.get("before");
			JsonNode after = data.get("after");
			int frozen = frozenCountOf(after);

			for (int index = 0; index < frozen; index++) {
				JsonNode kept = after.get(index);
				JsonNode stored = before.get(index);
				boolean isBoundary = index == frozen - 1;
				assertThat(kept.get("itemId")).as("%s after[%d].itemId", pointer, index).isEqualTo(stored.get("itemId"));
				for (String key : ApiJson.keys(kept)) {
					if (isBoundary && (key.equals("travelTimeToNextMin") || key.equals("travelEstimated"))) {
						continue;
					}
					assertThat(kept.get(key)).as("%s after[%d].%s", pointer, index, key).isEqualTo(stored.get(key));
				}
			}
		}
		assertThat(frozenCountOf(node(PROPOSE, DATA_200).get("after"))).as("200 예시는 동결 구간이 있는 경우")
				.isGreaterThan(0);
		assertThat(frozenCountOf(node(PROPOSE, FULL_REPLAN).get("after"))).as("fullReplan 은 동결 구간이 없다").isZero();
	}

	@Test
	@DisplayName("AC-RP-C4 새 항목: itemId=null·seqNo 는 동결 개수 뒤로 연속·미완료·이유 null·addedVia=REPLAN, 동결 항목 뒤에만 나온다")
	void newItemsAreMarkedAsReplan() {
		for (String pointer : List.of(DATA_200, FULL_REPLAN)) {
			JsonNode after = node(PROPOSE, pointer).get("after");
			int frozen = frozenCountOf(after);

			assertThat(after.size()).as(pointer).isGreaterThan(frozen);
			for (int index = frozen; index < after.size(); index++) {
				JsonNode item = after.get(index);
				assertThat(item.get("itemId").isNull()).as("%s after[%d].itemId", pointer, index).isTrue();
				assertThat(item.get("seqNo").intValue()).isEqualTo(index + 1);
				assertThat(item.get("completed").booleanValue()).isFalse();
				assertThat(item.get("recommendReason").isNull()).isTrue();
				assertThat(item.get("addedVia").stringValue()).isEqualTo("REPLAN");
			}
		}
	}

	@Test
	@DisplayName("AC-RP-C4 연결 항목의 이동값은 시각 간격 이하(대기·지연 ≥ 0)이고 새 구간 안의 인접 쌍 휴식은 일정하며 ADD_REST 면 30 이상이다")
	void boundaryClampAndRestRelationHold() {
		for (String pointer : List.of(DATA_200, FULL_REPLAN)) {
			JsonNode data = node(PROPOSE, pointer);
			JsonNode after = data.get("after");
			int frozen = frozenCountOf(after);
			if (frozen > 0) {
				JsonNode boundary = after.get(frozen - 1);
				JsonNode firstNew = after.get(frozen);
				long gap = minutes(time(boundary, "departureTime"), time(firstNew, "arrivalTime"));
				int travel = boundary.get("travelTimeToNextMin").intValue();
				assertThat(travel).as("%s 연결 이동 <= 간격", pointer).isLessThanOrEqualTo((int) gap);
				assertThat(gap - travel).as("%s 대기·지연", pointer).isGreaterThanOrEqualTo(0);
			}
			Set<Long> rests = new TreeSet<>();
			for (int index = frozen; index + 1 < after.size(); index++) {
				JsonNode current = after.get(index);
				JsonNode next = after.get(index + 1);
				rests.add(minutes(time(current, "departureTime"), time(next, "arrivalTime"))
						- current.get("travelTimeToNextMin").intValue());
			}
			assertThat(rests).as("%s 새 구간 안의 휴식 값은 하나", pointer).hasSizeLessThanOrEqualTo(1);
			if (codesOf(data).contains(ReplanReason.ADD_REST) && !rests.isEmpty()) {
				assertThat(rests.iterator().next()).as("%s ADD_REST 휴식", pointer).isGreaterThanOrEqualTo(30L);
			}
		}
	}

	@Test
	@DisplayName("AC-RP-C4 afterTiming: 동결 구간이 있으면 출발 시각·출발 이동은 before 와 같고, 전체 재계획이면 출발 시각이 요청 currentTime 이다")
	void afterTimingFollowsFrozenOrFullReplan() {
		JsonNode frozenData = node(PROPOSE, DATA_200);
		assertThat(frozenData.get("afterTiming").get("departureTime"))
				.isEqualTo(frozenData.get("beforeTiming").get("departureTime"));
		assertThat(frozenData.get("afterTiming").get("originTravelMin"))
				.isEqualTo(frozenData.get("beforeTiming").get("originTravelMin"));
		assertThat(frozenData.get("afterTiming").get("originTravelEstimated"))
				.isEqualTo(frozenData.get("beforeTiming").get("originTravelEstimated"));

		JsonNode full = node(PROPOSE, FULL_REPLAN);
		OffsetDateTime requested = time(node(PROPOSE, "/variants/fullReplan/request"), "currentTime");
		OffsetDateTime afterDeparture = time(full.get("afterTiming"), "departureTime");
		assertThat(afterDeparture.toInstant()).isEqualTo(requested.toInstant());
		JsonNode firstNew = full.get("after").get(0);
		assertThat(minutes(afterDeparture, time(firstNew, "arrivalTime")))
				.isEqualTo(full.get("afterTiming").get("originTravelMin").intValue());
	}

	@Test
	@DisplayName("AC-RP-C4 returnArrivalTime = 마지막 항목 출발 + returnTravelMin 이고 모든 시각이 +09:00 이다(before/after·timing)")
	void returnArrivalAndOffsets() {
		for (String pointer : List.of(DATA_200, FULL_REPLAN)) {
			JsonNode data = node(PROPOSE, pointer);
			for (String timing : List.of("beforeTiming", "afterTiming")) {
				JsonNode value = data.get(timing);
				assertThat(value.get("departureTime").stringValue()).endsWith(KST_SUFFIX);
				assertThat(value.get("returnArrivalTime").stringValue()).endsWith(KST_SUFFIX);
			}
			for (String listName : List.of("before", "after")) {
				JsonNode items = data.get(listName);
				JsonNode timing = data.get(listName.equals("before") ? "beforeTiming" : "afterTiming");
				for (JsonNode item : items) {
					assertThat(item.get("arrivalTime").stringValue()).endsWith(KST_SUFFIX);
					assertThat(item.get("departureTime").stringValue()).endsWith(KST_SUFFIX);
				}
				JsonNode last = items.get(items.size() - 1);
				assertThat(time(timing, "returnArrivalTime").toInstant()).as("%s %s", pointer, listName)
						.isEqualTo(time(last, "departureTime").plusMinutes(timing.get("returnTravelMin").intValue())
								.toInstant());
			}
		}
	}

	@Test
	@DisplayName("AC-RP-C4 reasonCodes 는 ReplanReason 선언 순서·중복 없음·UNAVAILABLE 없음이고 reasonText 는 사용자 텍스트가 아닌 변경 이유 문장이다")
	void reasonCodesAreNormalizedAndTextIsServerSentence() {
		for (String pointer : List.of(DATA_200, FULL_REPLAN)) {
			List<ReplanReason> codes = codesOf(node(PROPOSE, pointer));
			List<ReplanReason> normalized = Arrays.stream(ReplanReason.values())
					.filter(reason -> reason != ReplanReason.UNAVAILABLE).filter(codes::contains).toList();

			assertThat(codes).as(pointer).isNotEmpty().isEqualTo(normalized);
			assertThat(node(PROPOSE, pointer).get("reasonText").stringValue()).isNotBlank();
		}
		JsonNode textOnly = node(PROPOSE, "/request/bodyVariants/textOnly");
		assertThat(node(PROPOSE, DATA_200).get("reasonText").stringValue())
				.isNotEqualTo(textOnly.get("reasonText").stringValue());
	}

	@Test
	@DisplayName("AC-RP-C4 응답 reasonText 예시는 Handoff 2.10 의 코드별 템플릿 문장을 선언 순서로 이은 값과 같다(화면이 보는 문구 계약)")
	void reasonTextExamplesMatchTemplates() {
		for (String pointer : List.of(DATA_200, FULL_REPLAN)) {
			JsonNode data = node(PROPOSE, pointer);
			String expected = codesOf(data).stream().map(JourneyReplanContractFilesTest::templateOf)
					.collect(Collectors.joining(" "));

			assertThat(data.get("reasonText").stringValue()).as(pointer).isEqualTo(expected);
		}
	}

	private static String templateOf(ReplanReason reason) {
		return switch (reason) {
			case REDUCE_WALK -> ReplanFixtures.TEXT_REDUCE_WALK;
			case ADD_REST -> ReplanFixtures.TEXT_ADD_REST;
			case PREFER_TRANSIT -> ReplanFixtures.TEXT_PREFER_TRANSIT;
			case DELAY -> ReplanFixtures.TEXT_DELAY;
			case WEATHER -> ReplanFixtures.TEXT_WEATHER;
			case UNAVAILABLE -> throw new IllegalArgumentException("UNAVAILABLE 에는 문장이 없다");
		};
	}

	@Test
	@DisplayName("AC-RP-C4 description 에 저장 없음·휴식 관계식(restMin)·연결 지점 간격은 휴식이 아닌 대기·지연·확정 때 같은 값을 보낸다는 안내가 있다")
	void proposeDescriptionExplainsTheRules() {
		String description = ApiJson.contract(PROPOSE).get("description").stringValue();

		assertThat(description).contains("저장 없이").contains("restMin").contains("휴식").contains("대기")
				.contains("지연").contains("reasonCodes").contains("currentTime").contains("currentLat");
		assertThat(description).contains("itemId").contains("REPLAN");
	}

	@Test
	@DisplayName("AC-RP-C4 EDT-06 description 에 휴식 관계식·대기·지연·PENDING 폴링·409 두 종류 안내가 있다")
	void confirmDescriptionExplainsTheRules() {
		String description = ApiJson.contract(CONFIRM).get("description").stringValue();

		assertThat(description).contains("restMin").contains("대기").contains("지연").contains("PENDING")
				.contains("409").contains("REPLAN");
	}

	@Test
	@DisplayName("AC-RP-C4 EDT-06 예시: 동결 항목은 이유가 있고 새 항목은 null·REPLAN, reasonStatus=PENDING, 시각 +09:00 이며 EDT-05 after 와 같은 일정이다")
	void confirmExampleMatchesProposeAfter() {
		JsonNode confirm = node(CONFIRM, DATA_200);
		JsonNode after = node(PROPOSE, DATA_200).get("after");
		JsonNode items = confirm.get("items");
		int frozen = frozenCountOf(after);

		assertThat(confirm.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(items.size()).isEqualTo(after.size());
		for (int index = 0; index < items.size(); index++) {
			JsonNode item = items.get(index);
			JsonNode shown = after.get(index);
			assertThat(item.get("seqNo").intValue()).isEqualTo(index + 1);
			for (String key : List.of("placeType", "placeRefId", "arrivalTime", "departureTime", "durationMin",
					"travelTimeToNextMin", "travelEstimated", "completed", "addedVia")) {
				assertThat(item.get(key)).as("items[%d].%s", index, key).isEqualTo(shown.get(key));
			}
			assertThat(item.get("arrivalTime").stringValue()).endsWith(KST_SUFFIX);
			if (index < frozen) {
				assertThat(item.get("itemId")).isEqualTo(shown.get("itemId"));
				assertThat(item.get("recommendReason").isNull()).isFalse();
			}
			else {
				assertThat(item.get("itemId").isNull()).isFalse();
				assertThat(item.get("recommendReason").isNull()).isTrue();
				assertThat(item.get("addedVia").stringValue()).isEqualTo("REPLAN");
			}
		}
		assertThat(confirm.get("timing")).isEqualTo(node(PROPOSE, DATA_200).get("afterTiming"));
	}

	// ---- 오류 예시 (C3 의 계약 쪽) ----

	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource({PROPOSE, CONFIRM})
	@DisplayName("AC-RP-C4 오류 예시의 code 는 ErrorCode 이름이고 400 의 메시지는 Handoff 2.2 규범 문자열이며 그 밖은 ErrorCode 기본 메시지다")
	void errorExamplesMatchErrorCodes(String file) {
		JsonNode responses = node(file, "/responses");
		JsonNode bad = responses.get("400");
		assertThat(bad.get("noReason").at("/error/message").stringValue()).isEqualTo(ReplanFixtures.MSG_NO_REASON);
		assertThat(bad.get("unavailable").at("/error/message").stringValue()).isEqualTo(ReplanFixtures.MSG_UNAVAILABLE);
		assertThat(bad.get("otherDate").at("/error/message").stringValue()).isEqualTo(ReplanFixtures.MSG_OTHER_DATE);
		assertThat(bad.get("beforeFrozen").at("/error/message").stringValue())
				.isEqualTo(ReplanFixtures.MSG_BEFORE_FROZEN);
		assertThat(bad.get("notUnderstood").at("/error/message").stringValue())
				.isEqualTo(ReplanFixtures.MSG_NOT_UNDERSTOOD);
		assertThat(bad.get("noCandidate").at("/error/message").stringValue()).isEqualTo(ReplanFixtures.MSG_NO_CANDIDATE);
		assertThat(bad.get("noFit").at("/error/message").stringValue()).isEqualTo(ReplanFixtures.MSG_NO_FIT);
		assertThat(bad.get("latitudeRange").at("/error/message").stringValue())
				.isEqualTo("currentLat: 위도는 -90 이상 90 이하여야 합니다.");
		assertThat(bad.get("longitudeRange").at("/error/message").stringValue())
				.isEqualTo("currentLng: 경도는 -180 이상 180 이하여야 합니다.");
		for (JsonNode example : bad) {
			assertThat(example.at("/error/code").stringValue()).isEqualTo(ErrorCode.INVALID_REQUEST.name());
		}
		assertDefaultMessage(responses.at("/401"), ErrorCode.UNAUTHORIZED);
		assertDefaultMessage(responses.at("/403"), ErrorCode.FORBIDDEN);
		assertDefaultMessage(responses.at("/404/journey"), ErrorCode.JOURNEY_NOT_FOUND);
		assertDefaultMessage(responses.at("/404/session"), ErrorCode.SESSION_NOT_FOUND);
		assertDefaultMessage(responses.at("/502/llm"), ErrorCode.LLM_CALL_FAILED);
		assertDefaultMessage(responses.at("/502/route"), ErrorCode.ROUTE_CALL_FAILED);
		JsonNode closed = responses.at("/409/closedJourney/error");
		assertThat(closed.get("code").stringValue()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION.name());
		assertThat(closed.get("message").stringValue()).isEqualTo("종료된 여행은 수정할 수 없습니다.");
	}

	private static void assertDefaultMessage(JsonNode example, ErrorCode code) {
		assertThat(example.get("success").booleanValue()).isFalse();
		assertThat(example.get("data").isNull()).isTrue();
		assertThat(example.at("/error/code").stringValue()).isEqualTo(code.name());
		assertThat(example.at("/error/message").stringValue()).isEqualTo(code.defaultMessage());
	}

	@Test
	@DisplayName("AC-RP-C4 EDT-06 의 409 EDIT_CONFLICT 예시는 ErrorCode 기본 메시지와 같다")
	void confirmConflictExample() {
		JsonNode conflict = node(CONFIRM, "/responses/409/concurrentEdit/error");

		assertThat(conflict.get("code").stringValue()).isEqualTo(ErrorCode.EDIT_CONFLICT.name());
		assertThat(conflict.get("message").stringValue()).isEqualTo(ErrorCode.EDIT_CONFLICT.defaultMessage());
	}
}
