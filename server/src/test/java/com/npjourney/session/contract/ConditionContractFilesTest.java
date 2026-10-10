package com.npjourney.session.contract;

import static com.npjourney.session.support.ConditionFixtures.PREFILL_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.PROFILE_GET_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.PROFILE_PUT_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.REFINE_CONTRACT;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.session.dto.ConditionExtractRequestDto;
import com.npjourney.session.dto.ConditionExtractResponseDto;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.dto.SessionPrefillResponseDto;
import com.npjourney.user.dto.UserProfileRequestDto;
import com.npjourney.user.dto.UserProfileResponseDto;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

@DisplayName("AC-L5 계약 JSON 4개 ↔ 요청·응답 DTO 레코드 구성요소 이름")
class ConditionContractFilesTest {

	private static Set<String> components(Class<? extends Record> type) {
		return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName)
				.collect(Collectors.toCollection(TreeSet::new));
	}

	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@CsvSource({PREFILL_CONTRACT + ",USR-04", PROFILE_GET_CONTRACT + ",USR-02", PROFILE_PUT_CONTRACT + ",USR-03",
			REFINE_CONTRACT + ",SES-02"})
	@DisplayName("AC-L5 네 파일 모두 JSON 으로 파싱되고 id 가 API-ID 와 같다")
	void contractsParse(String file, String id) {
		JsonNode contract = ApiJson.contract(file);

		assertThat(contract.get("id").stringValue()).isEqualTo(id);
		assertThat(contract.get("request").has("method")).isTrue();
		assertThat(contract.get("request").has("path")).isTrue();
		assertThat(contract.get("responses").has("200")).isTrue();
	}

	@Test
	@DisplayName("AC-L5 SES-02 request.body 3필드 = ConditionExtractRequestDto 구성요소(userId·themeId 없음)")
	void refineRequestMatchesDto() {
		assertThat(ApiJson.contractKeys(REFINE_CONTRACT, "/request/body")).isEqualTo(components(
				ConditionExtractRequestDto.class)).containsExactlyInAnyOrder("sessionId", "userText", "quickAnswers");
	}

	@Test
	@DisplayName("AC-L5 USR-03 request.body 5필드 = UserProfileRequestDto 구성요소")
	void profilePutRequestMatchesDto() {
		assertThat(ApiJson.contractKeys(PROFILE_PUT_CONTRACT, "/request/body"))
				.isEqualTo(components(UserProfileRequestDto.class)).hasSize(5);
	}

	@Test
	@DisplayName("AC-L2·L5 SES-02 응답 data 18필드 = SessionConditionResponseDto 17 + extractionFailed (성공·실패 응답 모두)")
	void refineResponseMatchesDtos() {
		Set<String> expected = components(SessionConditionResponseDto.class);
		expected.add("extractionFailed");

		assertThat(ApiJson.contractKeys(REFINE_CONTRACT, "/responses/200/data")).isEqualTo(expected).hasSize(18);
		assertThat(ApiJson.contractKeys(REFINE_CONTRACT, "/responses/200ExtractionFailed/data")).isEqualTo(expected);
		assertThat(ApiJson.contract(REFINE_CONTRACT).at("/responses/200/data/extractionFailed").isBoolean()).isTrue();
		assertThat(ApiJson.contract(REFINE_CONTRACT).at("/responses/200ExtractionFailed/data/extractionFailed")
				.booleanValue()).isTrue();
		assertThat(components(ConditionExtractResponseDto.class)).containsExactlyInAnyOrder("condition",
				"extractionFailed");
	}

	@Test
	@DisplayName("AC-L2·L5 USR-02·03 응답 data 7필드 = UserProfileResponseDto 구성요소, 프로필 없음 응답은 7필드 모두 null")
	void profileResponsesMatchDto() {
		Set<String> expected = components(UserProfileResponseDto.class);

		assertThat(ApiJson.contractKeys(PROFILE_GET_CONTRACT, "/responses/200/data")).isEqualTo(expected).hasSize(7);
		assertThat(ApiJson.contractKeys(PROFILE_PUT_CONTRACT, "/responses/200/data")).isEqualTo(expected);
		JsonNode noProfile = ApiJson.contract(PROFILE_GET_CONTRACT).at("/responses/200NoProfile/data");
		assertThat(ApiJson.keys(noProfile)).isEqualTo(expected);
		assertThat(noProfile.properties()).allSatisfy(entry -> assertThat(entry.getValue().isNull()).isTrue());
	}

	@Test
	@DisplayName("AC-L2·L5 USR-04 응답 data 는 profile(7)·lastSession(17), 최초 방문은 profile 전부 null + lastSession null")
	void prefillResponsesMatchDtos() {
		JsonNode data = ApiJson.contract(PREFILL_CONTRACT).at("/responses/200/data");
		JsonNode firstVisit = ApiJson.contract(PREFILL_CONTRACT).at("/responses/200FirstVisit/data");

		assertThat(ApiJson.keys(data)).isEqualTo(components(SessionPrefillResponseDto.class));
		assertThat(ApiJson.keys(data.get("profile"))).isEqualTo(components(UserProfileResponseDto.class));
		assertThat(ApiJson.keys(data.get("lastSession"))).isEqualTo(components(SessionConditionResponseDto.class))
				.hasSize(17);
		assertThat(ApiJson.keys(firstVisit.get("profile"))).hasSize(7);
		assertThat(firstVisit.get("profile").properties()).allSatisfy(entry -> assertThat(entry.getValue().isNull()).isTrue());
		assertThat(firstVisit.get("lastSession").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-L4 오류 응답 항목은 success=false, data=null, error{code,message} 형식이다")
	void errorResponsesHaveEnvelope() {
		String[][] errorPointers = {
				{REFINE_CONTRACT, "/responses/400/invalidValue"}, {REFINE_CONTRACT, "/responses/400/sessionIdMissing"},
				{REFINE_CONTRACT, "/responses/401"}, {REFINE_CONTRACT, "/responses/403"},
				{REFINE_CONTRACT, "/responses/404"}, {PROFILE_GET_CONTRACT, "/responses/401"},
				{PROFILE_GET_CONTRACT, "/responses/403"}, {PROFILE_GET_CONTRACT, "/responses/404"},
				{PROFILE_PUT_CONTRACT, "/responses/400"}, {PROFILE_PUT_CONTRACT, "/responses/401"},
				{PROFILE_PUT_CONTRACT, "/responses/403"}, {PROFILE_PUT_CONTRACT, "/responses/404"},
				{PREFILL_CONTRACT, "/responses/401"}, {PREFILL_CONTRACT, "/responses/403"},
				{PREFILL_CONTRACT, "/responses/404"}};

		for (String[] pointer : errorPointers) {
			JsonNode response = ApiJson.contract(pointer[0]).at(pointer[1]);
			assertThat(response.get("success").booleanValue()).as("%s %s", pointer[0], pointer[1]).isFalse();
			assertThat(response.get("data").isNull()).isTrue();
			assertThat(ApiJson.keys(response.get("error"))).containsExactly("code", "message");
		}
	}
}
