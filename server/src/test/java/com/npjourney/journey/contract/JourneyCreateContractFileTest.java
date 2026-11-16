package com.npjourney.journey.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyCreateRequestDto;
import com.npjourney.journey.dto.JourneyEndpointDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.RouteSegmentDto;
import com.npjourney.pipeline.orchestration.JourneyOrchestrator;
import com.npjourney.pipeline.orchestration.PlanInputAssembler;
import java.lang.reflect.RecordComponent;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

@DisplayName("docs/contracts/journey.create.json (JRN-01 실제 흐름 계약 파일)")
class JourneyCreateContractFileTest {

	private static final String FILE = "journey.create.json";
	private static final String DATA = "/responses/201/data";

	private static Set<String> componentNames(Class<?> record) {
		return Arrays.stream(record.getRecordComponents()).map(RecordComponent::getName)
				.collect(Collectors.toCollection(TreeSet::new));
	}

	private static JsonNode data() {
		return ApiJson.contract(FILE).at(DATA);
	}

	private static OffsetDateTime time(JsonNode node, String key) {
		return OffsetDateTime.parse(node.get(key).stringValue());
	}

	// ---- AC-H1 ----

	@Test
	@DisplayName("AC-H1 계약 파일이 JSON 으로 파싱되고 id 는 JRN-01 이다")
	void parsesAsJson() {
		JsonNode contract = ApiJson.contract(FILE);

		assertThat(contract.isObject()).isTrue();
		assertThat(contract.get("id").stringValue()).isEqualTo("JRN-01");
	}

	@Test
	@DisplayName("AC-H1 request.body 키 = JourneyCreateRequestDto 구성요소(sessionId)")
	void requestBodyKeysMatchRequestDto() {
		assertThat(ApiJson.contractKeys(FILE, "/request/body")).isEqualTo(componentNames(JourneyCreateRequestDto.class));
	}

	@Test
	@DisplayName("AC-H1 /responses/201/data 키 집합이 JourneyResponseDto 구성요소와 같다")
	void dataKeysMatchResponseDto() {
		assertThat(ApiJson.contractKeys(FILE, DATA)).isEqualTo(componentNames(JourneyResponseDto.class));
	}

	@Test
	@DisplayName("AC-H1 items[*] 키 = JourneyItemResponseDto, origin/timing/segments/mapRoute 키도 DTO 와 같다")
	void nestedKeysMatchDtos() {
		JsonNode data = data();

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

	// ---- AC-H2 ----

	@Test
	@DisplayName("AC-H2 예시 시간 정합성: arrival(n+1)=departure(n)+travelTimeToNextMin(n), departure=arrival+durationMin")
	void itemTimesAreConsistent() {
		JsonNode items = data().get("items");

		for (int i = 0; i < items.size(); i++) {
			JsonNode item = items.get(i);
			assertThat(time(item, "departureTime")).as("items[%d] departure", i)
					.isEqualTo(time(item, "arrivalTime").plusMinutes(item.get("durationMin").intValue()));
			if (i + 1 < items.size()) {
				assertThat(time(items.get(i + 1), "arrivalTime")).as("items[%d] 다음 도착", i)
						.isEqualTo(time(item, "departureTime").plusMinutes(item.get("travelTimeToNextMin").intValue()));
			}
		}
	}

	@Test
	@DisplayName("AC-H2 arrival(1)=timing.departureTime+originTravelMin, returnArrivalTime=departure(마지막)+returnTravelMin")
	void originAndReturnTimesAreConsistent() {
		JsonNode data = data();
		JsonNode items = data.get("items");
		JsonNode timing = data.get("timing");

		assertThat(time(items.get(0), "arrivalTime"))
				.isEqualTo(time(timing, "departureTime").plusMinutes(timing.get("originTravelMin").intValue()));
		assertThat(time(timing, "returnArrivalTime")).isEqualTo(time(items.get(items.size() - 1), "departureTime")
				.plusMinutes(timing.get("returnTravelMin").intValue()));
	}

	@Test
	@DisplayName("AC-H2 segments.size==items.size, mapRoute.size==items.size+1, reasonStatus=PENDING, 모든 recommendReason=null")
	void sizesAndValueRulesAreConsistent() {
		JsonNode data = data();

		assertThat(data.get("segments").size()).isEqualTo(data.get("items").size());
		assertThat(data.get("mapRoute").size()).isEqualTo(data.get("items").size() + 1);
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		for (JsonNode item : data.get("items")) {
			assertThat(item.get("recommendReason").isNull()).isTrue();
		}
	}

	@Test
	@DisplayName("AC-H2 값 규칙: memo=null, status=PLANNING, addedVia=INITIAL, completed=false, 마지막 항목 travelTimeToNextMin=null·travelEstimated=false, +09:00")
	void valueRulesFollowHandoff() {
		JsonNode data = data();
		JsonNode last = data.get("items").get(2);

		assertThat(data.get("memo").isNull()).isTrue();
		assertThat(data.get("status").stringValue()).isEqualTo("PLANNING");
		assertThat(last.get("travelTimeToNextMin").isNull()).isTrue();
		assertThat(last.get("travelEstimated").booleanValue()).isFalse();
		assertThat(data.get("journeyId").stringValue()).isNotEqualTo("00000000-0000-4000-8000-000000000001");
		assertThat(data.get("title").stringValue()).isEqualTo("내장산 국립공원 당일여행");
		for (JsonNode item : data.get("items")) {
			assertThat(item.get("addedVia").stringValue()).isEqualTo("INITIAL");
			assertThat(item.get("completed").booleanValue()).isFalse();
			assertThat(item.get("arrivalTime").stringValue()).endsWith("+09:00");
			assertThat(item.get("departureTime").stringValue()).endsWith("+09:00");
		}
		assertThat(data.get("timing").get("departureTime").stringValue()).endsWith("+09:00");
		assertThat(data.get("timing").get("returnArrivalTime").stringValue()).endsWith("+09:00");
	}

	// ---- AC-H3 ----

	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource({"/responses/401, UNAUTHORIZED", "/responses/403, FORBIDDEN", "/responses/404, SESSION_NOT_FOUND"})
	@DisplayName("AC-H3 401·403·404 오류 예시의 code·message 가 ErrorCode 정의와 같다")
	void standardErrorExamplesMatchErrorCodes(String pointer, ErrorCode code) {
		JsonNode error = ApiJson.contract(FILE).at(pointer + "/error");

		assertThat(error.get("code").stringValue()).isEqualTo(code.name());
		assertThat(error.get("message").stringValue()).isEqualTo(code.defaultMessage());
		assertThat(ApiJson.contract(FILE).at(pointer + "/success").booleanValue()).isFalse();
		assertThat(ApiJson.contract(FILE).at(pointer + "/data").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-H3 400 예시 4종(sessionId·noCandidate·invalidWindow·emptyTimeline)이 있고 message 가 상수와 같다")
	void badRequestExamplesMatchMessageConstants() {
		JsonNode contract = ApiJson.contract(FILE);

		assertThat(ApiJson.keys(contract.at("/responses/400")))
				.containsExactlyInAnyOrder("sessionId", "noCandidate", "invalidWindow", "emptyTimeline");
		for (String name : new String[] {"sessionId", "noCandidate", "invalidWindow", "emptyTimeline"}) {
			assertThat(contract.at("/responses/400/" + name + "/error/code").stringValue())
					.isEqualTo(ErrorCode.INVALID_REQUEST.name());
		}
		assertThat(contract.at("/responses/400/sessionId/error/message").stringValue()).startsWith("sessionId");
		assertThat(contract.at("/responses/400/noCandidate/error/message").stringValue())
				.isEqualTo(JourneyOrchestrator.NO_CANDIDATE_MESSAGE);
		assertThat(contract.at("/responses/400/invalidWindow/error/message").stringValue())
				.isEqualTo(PlanInputAssembler.INVALID_WINDOW_MESSAGE);
		assertThat(contract.at("/responses/400/emptyTimeline/error/message").stringValue())
				.isEqualTo(JourneyOrchestrator.EMPTY_TIMELINE_MESSAGE);
	}
}
