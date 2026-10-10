package com.npjourney.journey.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEndpointDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyMemoUpdateRequestDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyStatusUpdateRequestDto;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.RouteSegmentDto;
import com.npjourney.session.support.ContractAssertions;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.lang.reflect.RecordComponent;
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
 * docs/contracts/journey.{get,list,status,memo}.json 과 기존 create·stub 파일(AC-JR-C1~C3, C5~C7).
 * 계약은 키 집합이 규칙이고 값은 예시다. 실제 응답과의 값 비교(C4)는 WebMvc·통합 테스트가 한다.
 */
@DisplayName("docs/contracts/journey.{get,list,status,memo}.json (JRN-02~05 계약 파일)")
class JourneyReadContractFilesTest {

	private static final String GET = "journey.get.json";
	private static final String LIST = "journey.list.json";
	private static final String STATUS = "journey.status.json";
	private static final String MEMO = "journey.memo.json";
	private static final String CREATE = "journey.create.json";
	private static final String STUB = "journey.stub.json";
	private static final String DETAIL_200 = "/responses/200/data";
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

	/** 상세 응답(17필드) 예시 위치: get 200, get variants, memo 200. */
	static Stream<Arguments> detailExamples() {
		return Stream.of(
				Arguments.of(GET, "/responses/200/data"),
				Arguments.of(GET, "/variants/pending/data"),
				Arguments.of(GET, "/variants/failed/data"),
				Arguments.of(MEMO, "/responses/200/data"));
	}

	// ---- C1 ----

	@ParameterizedTest(name = "[{index}] {0} → {1} {2} {3}")
	@CsvSource({
			GET + ", JRN-02, GET, /api/v1/journeys/{journeyId}",
			LIST + ", JRN-03, GET, /api/v1/journeys",
			STATUS + ", JRN-04, PATCH, /api/v1/journeys/{journeyId}/status",
			MEMO + ", JRN-05, PUT, /api/v1/journeys/{journeyId}/memo"})
	@DisplayName("AC-JR-C1 계약 파일이 JSON 으로 파싱되고 id·request.method·request.path 가 Handoff 2.1 과 같다")
	void parsesWithIdMethodAndPath(String file, String id, String method, String path) {
		JsonNode contract = ApiJson.contract(file);

		assertThat(contract.isObject()).isTrue();
		assertThat(contract.get("id").stringValue()).isEqualTo(id);
		assertThat(contract.at("/request/method").stringValue()).isEqualTo(method);
		assertThat(contract.at("/request/path").stringValue()).isEqualTo(path);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@CsvSource({GET, LIST, STATUS, MEMO})
	@DisplayName("AC-JR-C1 모든 응답 예시는 {success,data,error} 래퍼이고 Authorization 헤더 예시가 있다")
	void responsesUseEnvelope(String file) {
		JsonNode contract = ApiJson.contract(file);

		assertThat(contract.at("/request/headers/Authorization").stringValue()).startsWith("Bearer ");
		assertThat(ApiJson.keys(contract.at("/responses/200"))).isEqualTo(new TreeSet<>(
				List.of("success", "data", "error")));
		assertThat(contract.at("/responses/200/success").booleanValue()).isTrue();
		assertThat(contract.at("/responses/200/error").isNull()).isTrue();
	}

	// ---- C2 ----

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("detailExamples")
	@DisplayName("AC-JR-C2 상세 예시의 키 집합이 JourneyResponseDto 17개이고 items 18·origin 2·timing 6·segments 4·mapRoute 2 가 DTO 와 같다")
	void detailKeysMatchResponseDto(String file, String pointer) {
		JsonNode data = node(file, pointer);

		assertThat(ApiJson.keys(data)).isEqualTo(componentNames(JourneyResponseDto.class));
		assertThat(data.get("items").size()).isEqualTo(3);
		for (JsonNode item : data.get("items")) {
			assertThat(ApiJson.keys(item)).isEqualTo(componentNames(JourneyItemResponseDto.class));
		}
		assertThat(ApiJson.keys(data.get("origin"))).isEqualTo(componentNames(JourneyEndpointDto.class));
		assertThat(ApiJson.keys(data.get("origin").get("point"))).containsExactly("lat", "lng");
		assertThat(ApiJson.keys(data.get("timing"))).isEqualTo(componentNames(JourneyTimingDto.class));
		for (JsonNode segment : data.get("segments")) {
			assertThat(ApiJson.keys(segment)).isEqualTo(componentNames(RouteSegmentDto.class));
		}
		for (JsonNode point : data.get("mapRoute")) {
			assertThat(ApiJson.keys(point)).containsExactly("lat", "lng");
		}
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("detailExamples")
	@DisplayName("AC-JR-C2 상세 예시는 journey.create.json 201 data 와 assertSameShape 를 통과한다(items 길이 3 포함)")
	void detailHasSameShapeAsCreate(String file, String pointer) {
		JsonNode created = node(CREATE, "/responses/201/data");

		ContractAssertions.assertSameShape(node(file, pointer), created, "data");
	}

	// ---- C3 ----

	@Test
	@DisplayName("AC-JR-C3 list 200 data[*] 의 키가 JourneySummaryResponseDto 6개와 같고 3건(PLANNING·IN_PROGRESS·COMPLETED 각 1)이다")
	void listRowsMatchSummaryDto() {
		JsonNode rows = node(LIST, DETAIL_200);

		assertThat(rows.isArray()).isTrue();
		assertThat(rows.size()).isEqualTo(3);
		Set<String> statuses = new TreeSet<>();
		Set<Integer> counts = new TreeSet<>();
		for (JsonNode row : rows) {
			assertThat(ApiJson.keys(row)).isEqualTo(componentNames(JourneySummaryResponseDto.class));
			statuses.add(row.get("status").stringValue());
			counts.add(row.get("itemCount").intValue());
		}
		assertThat(statuses).containsExactlyInAnyOrder("PLANNING", "IN_PROGRESS", "COMPLETED");
		assertThat(counts).hasSize(3);
	}

	@Test
	@DisplayName("AC-JR-C3 list variants.empty 는 data=[] 이고 status 200 data 키는 요약 6개다")
	void emptyListAndStatusDataMatchSummaryDto() {
		JsonNode empty = node(LIST, "/variants/empty/data");
		JsonNode statusData = node(STATUS, DETAIL_200);

		assertThat(empty.isArray()).isTrue();
		assertThat(empty.size()).isZero();
		assertThat(ApiJson.keys(statusData)).isEqualTo(componentNames(JourneySummaryResponseDto.class));
		assertThat(statusData.get("status").stringValue()).isEqualTo("IN_PROGRESS");
	}

	// ---- C5 ----

	@ParameterizedTest(name = "[{index}] {0} {1} → {2}")
	@CsvSource({
			GET + ", /responses/401, UNAUTHORIZED", GET + ", /responses/403, FORBIDDEN",
			GET + ", /responses/404, JOURNEY_NOT_FOUND", GET + ", /responses/400/invalidId, INVALID_REQUEST",
			LIST + ", /responses/401, UNAUTHORIZED", LIST + ", /responses/403, FORBIDDEN",
			LIST + ", /responses/400/invalidStatus, INVALID_REQUEST",
			STATUS + ", /responses/401, UNAUTHORIZED", STATUS + ", /responses/403, FORBIDDEN",
			STATUS + ", /responses/404, JOURNEY_NOT_FOUND", STATUS + ", /responses/409, INVALID_STATUS_TRANSITION",
			MEMO + ", /responses/401, UNAUTHORIZED", MEMO + ", /responses/403, FORBIDDEN",
			MEMO + ", /responses/404, JOURNEY_NOT_FOUND"})
	@DisplayName("AC-JR-C5 오류 예시의 code·message 가 ErrorCode 정의(기본 메시지)와 같고 success=false·data=null 이다")
	void standardErrorExamplesMatchErrorCodes(String file, String pointer, ErrorCode code) {
		JsonNode example = node(file, pointer);

		assertThat(example.get("success").booleanValue()).isFalse();
		assertThat(example.get("data").isNull()).isTrue();
		assertThat(example.at("/error/code").stringValue()).isEqualTo(code.name());
		assertThat(example.at("/error/message").stringValue()).isEqualTo(code.defaultMessage());
	}

	private static String violationMessage(Object dto, String field) {
		Set<ConstraintViolation<Object>> violations = VALIDATOR.validate(dto);
		return violations.stream().filter(v -> v.getPropertyPath().toString().equals(field))
				.map(v -> field + ": " + v.getMessage()).findFirst().orElseThrow();
	}

	@Test
	@DisplayName("AC-JR-C5 400 검증 문구(status 필수·memo 500자)가 DTO 검증 메시지로 만든 '{field}: {message}' 와 같다")
	void validationMessagesMatchDtoMessages() {
		assertThat(node(STATUS, "/responses/400/statusNull/error/message").stringValue())
				.isEqualTo(violationMessage(new JourneyStatusUpdateRequestDto(null), "status"))
				.isEqualTo("status: 필수 입력입니다.");
		assertThat(node(MEMO, "/responses/400/tooLong/error/message").stringValue())
				.isEqualTo(violationMessage(new JourneyMemoUpdateRequestDto("가".repeat(501)), "memo"))
				.isEqualTo("memo: 메모는 500자 이하여야 합니다.");
		assertThat(node(STATUS, "/responses/400/statusNull/error/code").stringValue())
				.isEqualTo(ErrorCode.INVALID_REQUEST.name());
		assertThat(node(MEMO, "/responses/400/tooLong/error/code").stringValue())
				.isEqualTo(ErrorCode.INVALID_REQUEST.name());
	}

	// ---- C6 ----

	@Test
	@DisplayName("AC-JR-C6 get 200 은 DONE 이고 모든 recommendReason 이 비어 있지 않은 문자열이다")
	void doneExampleHasEveryReason() {
		JsonNode data = node(GET, DETAIL_200);

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("DONE");
		for (JsonNode item : data.get("items")) {
			assertThat(item.get("recommendReason").isNull()).isFalse();
			assertThat(item.get("recommendReason").stringValue()).isNotBlank();
		}
	}

	@Test
	@DisplayName("AC-JR-C6 variants.pending 은 PENDING·모든 이유 null, variants.failed 는 FAILED·모든 이유 null 이다")
	void pendingAndFailedVariantsHaveNullReasons() {
		JsonNode pending = node(GET, "/variants/pending/data");
		JsonNode failed = node(GET, "/variants/failed/data");

		assertThat(pending.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(failed.get("reasonStatus").stringValue()).isEqualTo("FAILED");
		for (JsonNode data : List.of(pending, failed)) {
			for (JsonNode item : data.get("items")) {
				assertThat(item.get("recommendReason").isNull()).isTrue();
			}
		}
		assertThat(node(GET, "/variants/pending/success").booleanValue()).isTrue();
		assertThat(node(GET, "/variants/failed/error").isNull()).isTrue();
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("detailExamples")
	@DisplayName("AC-JR-C6 시간 정합성: arrival(n+1)=departure(n)+travelTimeToNextMin(n), departure=arrival+durationMin, 출발·귀가 시각")
	void timesAreConsistent(String file, String pointer) {
		JsonNode data = node(file, pointer);
		JsonNode items = data.get("items");
		JsonNode timing = data.get("timing");

		for (int index = 0; index < items.size(); index++) {
			JsonNode item = items.get(index);
			assertThat(time(item, "departureTime")).as("items[%d] departure", index)
					.isEqualTo(time(item, "arrivalTime").plusMinutes(item.get("durationMin").intValue()));
			if (index + 1 < items.size()) {
				assertThat(time(items.get(index + 1), "arrivalTime")).as("items[%d] 다음 도착", index)
						.isEqualTo(time(item, "departureTime").plusMinutes(item.get("travelTimeToNextMin").intValue()));
			}
		}
		assertThat(time(items.get(0), "arrivalTime"))
				.isEqualTo(time(timing, "departureTime").plusMinutes(timing.get("originTravelMin").intValue()));
		assertThat(time(timing, "returnArrivalTime")).isEqualTo(time(items.get(items.size() - 1), "departureTime")
				.plusMinutes(timing.get("returnTravelMin").intValue()));
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("detailExamples")
	@DisplayName("AC-JR-C6 크기 규칙: segments.size==items.size, mapRoute.size==items.size+1")
	void sizesAreConsistent(String file, String pointer) {
		JsonNode data = node(file, pointer);

		assertThat(data.get("segments").size()).isEqualTo(data.get("items").size());
		assertThat(data.get("mapRoute").size()).isEqualTo(data.get("items").size() + 1);
		assertThat(data.get("items").get(2).get("travelTimeToNextMin").isNull()).isTrue();
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("detailExamples")
	@DisplayName("AC-JR-C6 모든 시각 문자열(timing·items·createdAt·updatedAt)의 오프셋이 +09:00 이다")
	void everyTimestampIsKst(String file, String pointer) {
		JsonNode data = node(file, pointer);

		assertThat(data.get("createdAt").stringValue()).endsWith(KST_SUFFIX);
		assertThat(data.get("updatedAt").stringValue()).endsWith(KST_SUFFIX);
		assertThat(data.at("/timing/departureTime").stringValue()).endsWith(KST_SUFFIX);
		assertThat(data.at("/timing/returnArrivalTime").stringValue()).endsWith(KST_SUFFIX);
		for (JsonNode item : data.get("items")) {
			assertThat(item.get("arrivalTime").stringValue()).endsWith(KST_SUFFIX);
			assertThat(item.get("departureTime").stringValue()).endsWith(KST_SUFFIX);
		}
	}

	@Test
	@DisplayName("AC-JR-C6 memo 예시: memo 에 값이 있고 get 예시의 memo 는 null 이다")
	void memoValuesFollowExamples() {
		assertThat(node(MEMO, DETAIL_200).get("memo").stringValue()).isEqualTo("오늘 단풍이 좋았다");
		assertThat(node(MEMO, "/request/body/memo").stringValue()).isEqualTo("오늘 단풍이 좋았다");
		assertThat(node(GET, DETAIL_200).get("memo").isNull()).isTrue();
	}

	// ---- C7 ----

	@Test
	@DisplayName("AC-JR-C7 journey.create.json 의 201 data 키 집합은 JourneyResponseDto 17개 그대로다")
	void createContractKeysAreUnchanged() {
		assertThat(ApiJson.contractKeys(CREATE, "/responses/201/data")).isEqualTo(componentNames(JourneyResponseDto.class));
		assertThat(ApiJson.contractKeys(CREATE, "/request/body")).containsExactly("sessionId");
	}

	@Test
	@DisplayName("AC-JR-C7 journey.stub.json 은 여전히 JSON 으로 파싱되고 201 data 가 create 와 같은 모양이다")
	void stubContractIsUnchanged() {
		JsonNode stub = ApiJson.contract(STUB);

		assertThat(stub.get("id").stringValue()).isEqualTo("JRN-01");
		ContractAssertions.assertSameShape(node(STUB, "/responses/201/data"), node(CREATE, "/responses/201/data"),
				"data");
	}
}
