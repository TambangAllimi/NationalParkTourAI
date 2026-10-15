package com.npjourney.journey.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEditPreviewResponseDto;
import com.npjourney.journey.dto.JourneyEditRequestDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyLiveResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.JourneyWeatherDto;
import com.npjourney.journey.dto.ReplacementCandidateResponseDto;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.lang.reflect.RecordComponent;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;

/**
 * docs/contracts/edit.{preview,apply}.json · item.{candidates,complete,uncomplete}.json · journey.live.json
 * (AC-ED-F1·F2·F4). 계약은 키 집합이 규칙이고 값은 예시다. 실제 응답과의 값 비교는 WebMvc·통합 테스트가 한다.
 */
@DisplayName("docs/contracts 편집 계약 파일 (EDT-01~04·07, JRN-06)")
class JourneyEditContractFilesTest {

	private static final String PREVIEW = "edit.preview.json";
	private static final String APPLY = "edit.apply.json";
	private static final String CANDIDATES = "item.candidates.json";
	private static final String COMPLETE = "item.complete.json";
	private static final String UNCOMPLETE = "item.uncomplete.json";
	private static final String LIVE = "journey.live.json";
	private static final String JOURNEY_GET = "journey.get.json";
	private static final String DATA_200 = "/responses/200/data";
	private static final String KST_SUFFIX = "+09:00";
	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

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

	private static List<String> allTimestamps(JsonNode item) {
		return List.of(item.get("arrivalTime").stringValue(), item.get("departureTime").stringValue());
	}

	/** 미리보기 예시 위치: 200, variants.overAvailable, variants.within. */
	static Stream<Arguments> previewExamples() {
		return Stream.of(
				Arguments.of(PREVIEW, "/responses/200/data"),
				Arguments.of(PREVIEW, "/variants/overAvailable/data"),
				Arguments.of(PREVIEW, "/variants/within/data"));
	}

	/** 적용 예시 위치: 200, variants.removeOnly. */
	static Stream<Arguments> applyExamples() {
		return Stream.of(
				Arguments.of(APPLY, "/responses/200/data"),
				Arguments.of(APPLY, "/variants/removeOnly/data"));
	}

	/** 진행 화면 예시 위치. */
	static Stream<Arguments> liveExamples() {
		return Stream.of(
				Arguments.of(LIVE, "/responses/200/data"),
				Arguments.of(LIVE, "/variants/beforeDeparture/data"),
				Arguments.of(LIVE, "/variants/travelling/data"),
				Arguments.of(LIVE, "/variants/noWeather/data"),
				Arguments.of(LIVE, "/variants/afterEnd/data"));
	}

	// ---- F1 ----

	@ParameterizedTest(name = "[{index}] {0} → {1} {2} {3}")
	@CsvSource({
			PREVIEW + ", EDT-01, POST, /api/v1/journeys/{journeyId}/edit/preview",
			APPLY + ", EDT-02, POST, /api/v1/journeys/{journeyId}/edit/apply",
			CANDIDATES + ", EDT-03, GET, /api/v1/journeys/{journeyId}/items/{itemId}/candidates",
			COMPLETE + ", EDT-04, PATCH, /api/v1/journeys/{journeyId}/items/{itemId}/complete",
			UNCOMPLETE + ", EDT-07, PATCH, /api/v1/journeys/{journeyId}/items/{itemId}/uncomplete",
			LIVE + ", JRN-06, GET, /api/v1/journeys/{journeyId}/live"})
	@DisplayName("AC-ED-F1 계약 파일이 JSON 으로 파싱되고 id·request.method·request.path 가 Handoff 2.1 과 같다")
	void parsesWithIdMethodAndPath(String file, String id, String method, String path) {
		JsonNode contract = ApiJson.contract(file);

		assertThat(contract.isObject()).isTrue();
		assertThat(contract.get("id").stringValue()).isEqualTo(id);
		assertThat(contract.at("/request/method").stringValue()).isEqualTo(method);
		assertThat(contract.at("/request/path").stringValue()).isEqualTo(path);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource({PREVIEW, APPLY, CANDIDATES, COMPLETE, UNCOMPLETE, LIVE})
	@DisplayName("AC-ED-F1 모든 200 응답은 {success,data,error} 래퍼이고 Authorization 헤더 예시가 있다")
	void responsesUseEnvelope(String file) {
		JsonNode contract = ApiJson.contract(file);

		assertThat(contract.at("/request/headers/Authorization").stringValue()).startsWith("Bearer ");
		assertThat(ApiJson.keys(contract.at("/responses/200"))).isEqualTo(new TreeSet<>(
				List.of("success", "data", "error")));
		assertThat(contract.at("/responses/200/success").booleanValue()).isTrue();
		assertThat(contract.at("/responses/200/error").isNull()).isTrue();
	}

	// ---- F2 ----

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("previewExamples")
	@DisplayName("AC-ED-F2 미리보기 data 키가 JourneyEditPreviewResponseDto 6개이고 items[*] 18·before/after 6·alternatives[*] 8 이 DTO 와 같다")
	void previewKeysMatchDto(String file, String pointer) {
		JsonNode data = node(file, pointer);

		assertThat(ApiJson.keys(data)).isEqualTo(componentNames(JourneyEditPreviewResponseDto.class));
		for (JsonNode item : data.get("items")) {
			assertThat(ApiJson.keys(item)).isEqualTo(componentNames(JourneyItemResponseDto.class));
		}
		assertThat(ApiJson.keys(data.get("before"))).isEqualTo(componentNames(JourneyTimingDto.class));
		assertThat(ApiJson.keys(data.get("after"))).isEqualTo(componentNames(JourneyTimingDto.class));
		for (JsonNode alternative : data.get("alternatives")) {
			assertThat(ApiJson.keys(alternative)).isEqualTo(componentNames(ReplacementCandidateResponseDto.class));
		}
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("applyExamples")
	@DisplayName("AC-ED-F2 적용 data 는 JourneyResponseDto 17키이고 journey.get.json 200 data 와 같은 모양(키 집합, 배열은 원소 모양)이다")
	void applyKeysMatchJourneyResponse(String file, String pointer) {
		JsonNode data = node(file, pointer);

		assertThat(ApiJson.keys(data)).isEqualTo(componentNames(JourneyResponseDto.class));
		assertSameKeysDeep(data, node(JOURNEY_GET, DATA_200), "data");
		for (JsonNode item : data.get("items")) {
			assertThat(ApiJson.keys(item)).isEqualTo(componentNames(JourneyItemResponseDto.class));
		}
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource({COMPLETE, UNCOMPLETE})
	@DisplayName("AC-ED-F2 complete·uncomplete 200 data 는 JourneyItemResponseDto 18키이고 completed 값이 true·false 다")
	void itemKeysMatchItemDto(String file) {
		JsonNode data = node(file, DATA_200);

		assertThat(ApiJson.keys(data)).isEqualTo(componentNames(JourneyItemResponseDto.class));
		assertThat(data.get("completed").booleanValue()).isEqualTo(file.equals(COMPLETE));
	}

	@Test
	@DisplayName("AC-ED-F2 대체 후보 200 data[*] 는 8키이고 3~4개, variants.empty 는 []")
	void candidateKeysMatchDto() {
		JsonNode rows = node(CANDIDATES, DATA_200);

		assertThat(rows.isArray()).isTrue();
		assertThat(rows.size()).isBetween(3, 4);
		for (JsonNode row : rows) {
			assertThat(ApiJson.keys(row)).isEqualTo(componentNames(ReplacementCandidateResponseDto.class));
		}
		JsonNode empty = node(CANDIDATES, "/variants/empty/data");
		assertThat(empty.isArray()).isTrue();
		assertThat(empty.size()).isZero();
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("liveExamples")
	@DisplayName("AC-ED-F2 진행 화면 data 는 journey·currentItem·nextItem·weather 4키이고 journey 17키, weather 는 {condition,temperatureCelsius} 또는 null 이다")
	void liveKeysMatchDto(String file, String pointer) {
		JsonNode data = node(file, pointer);

		assertThat(ApiJson.keys(data)).isEqualTo(componentNames(JourneyLiveResponseDto.class));
		assertThat(ApiJson.keys(data.get("journey"))).isEqualTo(componentNames(JourneyResponseDto.class));
		for (String key : List.of("currentItem", "nextItem")) {
			if (!data.get(key).isNull()) {
				assertThat(ApiJson.keys(data.get(key))).isEqualTo(componentNames(JourneyItemResponseDto.class));
			}
		}
		JsonNode weather = data.get("weather");
		if (!weather.isNull()) {
			assertThat(ApiJson.keys(weather)).isEqualTo(componentNames(JourneyWeatherDto.class));
			assertThat(Arrays.stream(JourneyWeatherDto.WeatherCondition.values()).map(Enum::name).toList())
					.contains(weather.get("condition").stringValue());
		}
	}

	@Test
	@DisplayName("AC-ED-F2 JRN-06 journey 는 journey.get.json 200 data 와 같은 모양이다")
	void liveJourneyHasSameShapeAsGet() {
		assertSameKeysDeep(node(LIVE, "/responses/200/data/journey"), node(JOURNEY_GET, DATA_200), "journey");
	}

	// ---- F4: 예시 정합성 ----

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("previewExamples")
	@DisplayName("AC-ED-F4 미리보기 예시: 휴식 관계식(restMin=0), 출발·귀가 구간, deltaReturnMin = after - before(분)이 맞다")
	void previewTimesAreConsistent(String file, String pointer) {
		JsonNode data = node(file, pointer);
		JsonNode items = data.get("items");
		JsonNode after = data.get("after");

		for (int index = 0; index < items.size(); index++) {
			JsonNode item = items.get(index);
			assertThat(time(item, "departureTime")).as("items[%d] departure", index)
					.isEqualTo(time(item, "arrivalTime").plusMinutes(item.get("durationMin").intValue()));
			if (index + 1 < items.size()) {
				assertThat(time(items.get(index + 1), "arrivalTime")).as("items[%d] 다음 도착(restMin=0)", index)
						.isEqualTo(time(item, "departureTime").plusMinutes(item.get("travelTimeToNextMin").intValue()));
			}
		}
		assertThat(time(items.get(0), "arrivalTime")).isEqualTo(
				time(after, "departureTime").plusMinutes(after.get("originTravelMin").intValue()));
		assertThat(time(after, "returnArrivalTime")).isEqualTo(time(items.get(items.size() - 1), "departureTime")
				.plusMinutes(after.get("returnTravelMin").intValue()));
		long expectedDelta = Duration.between(time(data.get("before"), "returnArrivalTime"),
				time(after, "returnArrivalTime")).toMinutes();
		assertThat(data.get("deltaReturnMin").intValue()).isEqualTo((int) expectedDelta);
		assertThat(items.get(items.size() - 1).get("travelTimeToNextMin").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-ED-F4 overAvailable 변형은 true + alternatives 2~4개, within 변형은 false + [] 이고 새 항목 itemId 는 null 이다")
	void previewVariantsFollowAlternativesRule() {
		JsonNode over = node(PREVIEW, "/variants/overAvailable/data");
		JsonNode within = node(PREVIEW, "/variants/within/data");

		assertThat(over.get("overAvailableTime").booleanValue()).isTrue();
		assertThat(over.get("alternatives").size()).isBetween(2, 4);
		assertThat(within.get("overAvailableTime").booleanValue()).isFalse();
		assertThat(within.get("alternatives").isArray()).isTrue();
		assertThat(within.get("alternatives").size()).isZero();
		assertThat(node(PREVIEW, DATA_200).get("overAvailableTime").booleanValue()).isFalse();
		for (JsonNode data : List.of(over, within)) {
			long nullIds = 0;
			for (JsonNode item : data.get("items")) {
				if (item.get("itemId").isNull()) {
					nullIds++;
					assertThat(item.get("recommendReason").isNull()).isTrue();
					assertThat(item.get("completed").booleanValue()).isFalse();
				}
			}
			assertThat(nullIds).as("ADD 예시의 새 항목").isEqualTo(1);
		}
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("previewExamples")
	@DisplayName("AC-ED-F4 미리보기 예시의 모든 시각 문자열(items·before·after)이 +09:00 으로 끝난다")
	void previewTimestampsAreKst(String file, String pointer) {
		JsonNode data = node(file, pointer);

		for (JsonNode item : data.get("items")) {
			allTimestamps(item).forEach(value -> assertThat(value).endsWith(KST_SUFFIX));
		}
		for (String key : List.of("before", "after")) {
			assertThat(data.get(key).get("departureTime").stringValue()).endsWith(KST_SUFFIX);
			assertThat(data.get(key).get("returnArrivalTime").stringValue()).endsWith(KST_SUFFIX);
		}
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("applyExamples")
	@DisplayName("AC-ED-F4 적용 예시: 시간 정합성, segments·mapRoute 크기, 모든 시각 +09:00")
	void applyExamplesAreConsistent(String file, String pointer) {
		JsonNode data = node(file, pointer);
		JsonNode items = data.get("items");
		JsonNode timing = data.get("timing");

		for (int index = 0; index < items.size(); index++) {
			JsonNode item = items.get(index);
			assertThat(item.get("seqNo").intValue()).isEqualTo(index + 1);
			assertThat(time(item, "departureTime"))
					.isEqualTo(time(item, "arrivalTime").plusMinutes(item.get("durationMin").intValue()));
			if (index + 1 < items.size()) {
				assertThat(time(items.get(index + 1), "arrivalTime"))
						.isEqualTo(time(item, "departureTime").plusMinutes(item.get("travelTimeToNextMin").intValue()));
			}
			allTimestamps(item).forEach(value -> assertThat(value).endsWith(KST_SUFFIX));
		}
		assertThat(time(items.get(0), "arrivalTime"))
				.isEqualTo(time(timing, "departureTime").plusMinutes(timing.get("originTravelMin").intValue()));
		assertThat(time(timing, "returnArrivalTime")).isEqualTo(time(items.get(items.size() - 1), "departureTime")
				.plusMinutes(timing.get("returnTravelMin").intValue()));
		assertThat(data.get("segments").size()).isEqualTo(items.size());
		assertThat(data.get("mapRoute").size()).isEqualTo(items.size() + 1);
		assertThat(data.get("createdAt").stringValue()).endsWith(KST_SUFFIX);
		assertThat(data.get("updatedAt").stringValue()).endsWith(KST_SUFFIX);
	}

	@Test
	@DisplayName("AC-ED-F4 적용 200 은 reasonStatus=PENDING·유지 항목 이유 있음·새 항목 null, removeOnly 변형은 DONE 이다")
	void applyReasonStatusExamples() {
		JsonNode pending = node(APPLY, DATA_200);
		JsonNode done = node(APPLY, "/variants/removeOnly/data");

		assertThat(pending.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		long newItems = 0;
		for (JsonNode item : pending.get("items")) {
			if (item.get("addedVia").stringValue().equals("INITIAL")) {
				assertThat(item.get("recommendReason").isNull()).isFalse();
			}
			else {
				newItems++;
				assertThat(item.get("recommendReason").isNull()).isTrue();
				assertThat(item.get("itemId").isNull()).as("적용 응답의 새 항목은 itemId 가 있다").isFalse();
			}
		}
		assertThat(newItems).isEqualTo(1);
		assertThat(done.get("reasonStatus").stringValue()).isEqualTo("DONE");
	}

	@Test
	@DisplayName("AC-ED-F4 진행 화면 변형: beforeDeparture(current null·next 1번), travelling(current null·next 있음), noWeather(weather null), afterEnd(둘 다 null)")
	void liveVariantsFollowSelectionRules() {
		JsonNode before = node(LIVE, "/variants/beforeDeparture/data");
		JsonNode travelling = node(LIVE, "/variants/travelling/data");
		JsonNode noWeather = node(LIVE, "/variants/noWeather/data");
		JsonNode afterEnd = node(LIVE, "/variants/afterEnd/data");
		JsonNode regular = node(LIVE, DATA_200);

		assertThat(before.get("currentItem").isNull()).isTrue();
		assertThat(before.get("nextItem").get("seqNo").intValue()).isEqualTo(1);
		assertThat(travelling.get("currentItem").isNull()).isTrue();
		assertThat(travelling.get("nextItem").isNull()).isFalse();
		assertThat(noWeather.get("weather").isNull()).isTrue();
		assertThat(afterEnd.get("currentItem").isNull()).isTrue();
		assertThat(afterEnd.get("nextItem").isNull()).isTrue();
		assertThat(regular.get("currentItem").isNull()).isFalse();
		assertThat(regular.get("currentItem").get("completed").booleanValue()).isFalse();
		JsonNode current = regular.get("currentItem");
		assertThat(time(current, "arrivalTime")).isBeforeOrEqualTo(time(current, "departureTime"));
		for (JsonNode data : List.of(before, travelling, noWeather, afterEnd, regular)) {
			for (JsonNode item : data.get("journey").get("items")) {
				allTimestamps(item).forEach(value -> assertThat(value).endsWith(KST_SUFFIX));
			}
			for (String key : List.of("currentItem", "nextItem")) {
				if (!data.get(key).isNull()) {
					allTimestamps(data.get(key)).forEach(value -> assertThat(value).endsWith(KST_SUFFIX));
				}
			}
		}
	}

	// ---- F3 의 계약 쪽: 오류 예시 ----

	@ParameterizedTest(name = "[{index}] {0} {1} → {2}")
	@CsvSource({
			PREVIEW + ", /responses/401, UNAUTHORIZED", PREVIEW + ", /responses/403, FORBIDDEN",
			PREVIEW + ", /responses/404/journey, JOURNEY_NOT_FOUND",
			PREVIEW + ", /responses/404/item, JOURNEY_ITEM_NOT_FOUND",
			PREVIEW + ", /responses/404/place, PLACE_NOT_FOUND",
			PREVIEW + ", /responses/400/invalidId, INVALID_REQUEST",
			PREVIEW + ", /responses/502, ROUTE_CALL_FAILED",
			APPLY + ", /responses/401, UNAUTHORIZED", APPLY + ", /responses/403, FORBIDDEN",
			APPLY + ", /responses/404/journey, JOURNEY_NOT_FOUND",
			APPLY + ", /responses/404/item, JOURNEY_ITEM_NOT_FOUND",
			APPLY + ", /responses/404/place, PLACE_NOT_FOUND",
			APPLY + ", /responses/502, ROUTE_CALL_FAILED",
			CANDIDATES + ", /responses/401, UNAUTHORIZED", CANDIDATES + ", /responses/403, FORBIDDEN",
			CANDIDATES + ", /responses/404/journey, JOURNEY_NOT_FOUND",
			CANDIDATES + ", /responses/404/item, JOURNEY_ITEM_NOT_FOUND",
			CANDIDATES + ", /responses/400/invalidId, INVALID_REQUEST",
			COMPLETE + ", /responses/401, UNAUTHORIZED", COMPLETE + ", /responses/403, FORBIDDEN",
			COMPLETE + ", /responses/404/journey, JOURNEY_NOT_FOUND",
			COMPLETE + ", /responses/404/item, JOURNEY_ITEM_NOT_FOUND",
			UNCOMPLETE + ", /responses/401, UNAUTHORIZED", UNCOMPLETE + ", /responses/403, FORBIDDEN",
			UNCOMPLETE + ", /responses/404/item, JOURNEY_ITEM_NOT_FOUND",
			LIVE + ", /responses/401, UNAUTHORIZED", LIVE + ", /responses/403, FORBIDDEN",
			LIVE + ", /responses/404, JOURNEY_NOT_FOUND", LIVE + ", /responses/400/invalidId, INVALID_REQUEST"})
	@DisplayName("AC-ED-F3 오류 예시의 code·message 가 ErrorCode 정의(기본 메시지)와 같고 success=false·data=null 이다")
	void standardErrorExamplesMatchErrorCodes(String file, String pointer, ErrorCode code) {
		JsonNode example = node(file, pointer);

		assertThat(example.get("success").booleanValue()).isFalse();
		assertThat(example.get("data").isNull()).isTrue();
		assertThat(example.at("/error/code").stringValue()).isEqualTo(code.name());
		assertThat(example.at("/error/message").stringValue()).isEqualTo(code.defaultMessage());
	}

	@ParameterizedTest(name = "[{index}] {0} {1} → {2}")
	@CsvSource(delimiter = '|', value = {
			PREVIEW + "|/responses/409/closedJourney|종료된 여행은 수정할 수 없습니다.",
			APPLY + "|/responses/409/closedJourney|종료된 여행은 수정할 수 없습니다.",
			APPLY + "|/responses/409/concurrentEdit|다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.",
			COMPLETE + "|/responses/409/closedJourney|종료된 여행은 수정할 수 없습니다.",
			UNCOMPLETE + "|/responses/409/closedJourney|종료된 여행은 수정할 수 없습니다.",
			PREVIEW + "|/responses/400/typeFields|REMOVE 연산에는 itemId 만 필요합니다.",
			PREVIEW + "|/responses/400/completedItem|완료한 항목은 삭제·교체·순서 변경할 수 없습니다.",
			PREVIEW + "|/responses/400/beforeCompleted|완료한 항목보다 앞선 구간은 변경할 수 없습니다.",
			PREVIEW + "|/responses/400/duplicatePlace|이미 일정에 있는 장소입니다.",
			PREVIEW + "|/responses/400/emptyResult|일정에는 최소 1곳의 장소가 있어야 합니다.",
			APPLY + "|/responses/400/completedItem|완료한 항목은 삭제·교체·순서 변경할 수 없습니다."})
	@DisplayName("AC-ED-F3 상태·형상 오류 예시의 메시지가 Handoff 2.7 표의 문자열과 같고 code 는 기존 ErrorCode 다")
	void businessErrorExamplesMatchTable(String file, String pointer, String message) {
		JsonNode example = node(file, pointer);

		assertThat(example.at("/error/message").stringValue()).isEqualTo(message);
		String code = pointer.contains("concurrentEdit") ? "EDIT_CONFLICT"
				: pointer.contains("409") ? "INVALID_STATUS_TRANSITION" : "INVALID_REQUEST";
		assertThat(example.at("/error/code").stringValue()).isEqualTo(code);
		assertThat(example.get("data").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-ED-F3 operations 크기 오류 예시 문구가 DTO 검증 메시지로 만든 '{field}: {message}' 와 같다")
	void operationsSizeMessageMatchesDto() {
		Set<ConstraintViolation<JourneyEditRequestDto>> violations = VALIDATOR
				.validate(new JourneyEditRequestDto(List.of()));
		String actual = violations.stream().filter(v -> v.getPropertyPath().toString().equals("operations"))
				.map(v -> "operations: " + v.getMessage()).findFirst().orElseThrow();

		assertThat(node(PREVIEW, "/responses/400/operationsSize/error/message").stringValue()).isEqualTo(actual)
				.isEqualTo("operations: 편집 연산은 1건 이상 20건 이하여야 합니다.");
		assertThat(node(APPLY, "/responses/400/operationsSize/error/message").stringValue()).isEqualTo(actual);
	}

	// ---- X3: 기존 계약 불변 ----

	@Test
	@DisplayName("AC-ED-X3 기존 journey.{create,get,list,status,memo}.json 의 키 집합은 그대로다")
	void existingContractsKeepTheirKeys() {
		Set<String> journey = componentNames(JourneyResponseDto.class);

		assertThat(ApiJson.contractKeys("journey.create.json", "/responses/201/data")).isEqualTo(journey);
		assertThat(ApiJson.contractKeys(JOURNEY_GET, DATA_200)).isEqualTo(journey);
		assertThat(ApiJson.contractKeys("journey.memo.json", DATA_200)).isEqualTo(journey);
		assertThat(ApiJson.contractKeys("journey.status.json", DATA_200))
				.containsExactlyInAnyOrder("journeyId", "title", "region", "status", "startDate", "itemCount");
		assertThat(ApiJson.keys(node("journey.list.json", DATA_200).get(0)))
				.containsExactlyInAnyOrder("journeyId", "title", "region", "status", "startDate", "itemCount");
		for (JsonNode item : node(JOURNEY_GET, DATA_200).get("items")) {
			assertThat(ApiJson.keys(item)).isEqualTo(componentNames(JourneyItemResponseDto.class));
		}
	}
}
