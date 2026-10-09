package com.npjourney.session.contract;

import static com.npjourney.session.support.SessionFixtures.CREATE_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.GET_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.JOURNEY_CONTRACT;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.journey.dto.JourneyCreateRequestDto;
import com.npjourney.journey.dto.JourneyEndpointDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.RouteSegmentDto;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.dto.SessionConditionResponseDto;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

@DisplayName("AC-H4 계약 JSON 3개 ↔ 요청·응답 DTO 레코드 구성요소 이름")
class SessionContractFilesTest {

	private static Set<String> components(Class<? extends Record> type) {
		return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName)
				.collect(Collectors.toCollection(TreeSet::new));
	}

	@Test
	@DisplayName("세 파일 모두 JSON 으로 파싱되고 id 가 SES-01·SES-03·JRN-01 이다")
	void contractsParse() {
		assertThat(ApiJson.contract(CREATE_CONTRACT).get("id").stringValue()).isEqualTo("SES-01");
		assertThat(ApiJson.contract(GET_CONTRACT).get("id").stringValue()).isEqualTo("SES-03");
		assertThat(ApiJson.contract(JOURNEY_CONTRACT).get("id").stringValue()).isEqualTo("JRN-01");
	}

	@Test
	@DisplayName("SES-01 request.body 14필드 = SessionConditionRequestDto 구성요소")
	void createRequestMatchesDto() {
		assertThat(ApiJson.contractKeys(CREATE_CONTRACT, "/request/body"))
				.isEqualTo(components(SessionConditionRequestDto.class)).hasSize(14);
	}

	@Test
	@DisplayName("JRN-01 request.body 1필드 = JourneyCreateRequestDto 구성요소")
	void journeyRequestMatchesDto() {
		assertThat(ApiJson.contractKeys(JOURNEY_CONTRACT, "/request/body"))
				.isEqualTo(components(JourneyCreateRequestDto.class)).hasSize(1);
	}

	@Test
	@DisplayName("SES-01·SES-03 응답 data 17필드 = SessionConditionResponseDto 구성요소")
	void sessionResponseMatchesDto() {
		Set<String> expected = components(SessionConditionResponseDto.class);
		assertThat(ApiJson.contractKeys(CREATE_CONTRACT, "/responses/201/data")).isEqualTo(expected).hasSize(17);
		assertThat(ApiJson.contractKeys(GET_CONTRACT, "/responses/200/data")).isEqualTo(expected);
	}

	@Test
	@DisplayName("JRN-01 응답 data·items·origin·timing·segments 의 키 = Journey 응답 DTO 구성요소")
	void journeyResponseMatchesDtos() {
		JsonNode data = ApiJson.contract(JOURNEY_CONTRACT).at("/responses/201/data");

		assertThat(ApiJson.keys(data)).isEqualTo(components(JourneyResponseDto.class)).hasSize(17);
		for (JsonNode item : data.get("items")) {
			assertThat(ApiJson.keys(item)).isEqualTo(components(JourneyItemResponseDto.class)).hasSize(18);
		}
		assertThat(ApiJson.keys(data.get("origin"))).isEqualTo(components(JourneyEndpointDto.class));
		assertThat(ApiJson.keys(data.get("timing"))).isEqualTo(components(JourneyTimingDto.class)).hasSize(6);
		for (JsonNode segment : data.get("segments")) {
			assertThat(ApiJson.keys(segment)).isEqualTo(components(RouteSegmentDto.class)).hasSize(4);
		}
		assertThat(ApiJson.keys(data.get("origin").get("point"))).containsExactly("lat", "lng");
		for (JsonNode point : data.get("mapRoute")) {
			assertThat(ApiJson.keys(point)).containsExactly("lat", "lng");
		}
	}
}
