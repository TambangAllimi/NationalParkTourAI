package com.npjourney.user.controller;

import static com.npjourney.session.support.ConditionFixtures.PREFILL_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.PROFILE_GET_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.PROFILE_PUT_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.responseOf;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static com.npjourney.session.support.SessionFixtures.without;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.session.dto.SessionPrefillResponseDto;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.session.support.ContractAssertions;
import com.npjourney.user.dto.UserProfileRequestDto;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.service.UserProfileService;
import com.npjourney.user.service.UserService;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/**
 * USR-02·03·04 컨트롤러 슬라이스: 서비스·CurrentUserProvider 는 mock 이고 SecurityConfig·GlobalExceptionHandler 는 실제다.
 */
@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("USR-02·03·04 UserController 슬라이스 (실제 SecurityConfig, 서비스 mock)")
class UserProfileWebMvcTest {

	private static final String USER_ID = "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3";
	private static final String PROFILE_URL = "/api/v1/users/" + USER_ID + "/profile";
	private static final String PREFILL_URL = "/api/v1/users/" + USER_ID + "/prefill";
	private static final String TOKEN = JwtTestSupport.validToken(USER_ID, true);
	private static final OffsetDateTime UPDATED_AT = OffsetDateTime.parse("2026-10-09T10:30:00+09:00");
	private static final UserProfileResponseDto CONTRACT_PROFILE = new UserProfileResponseDto(USER_ID,
			StaminaLevel.LIGHT, "힐링,사진", "한식", TransportType.PRIVATE_CAR, "역사,문화,사진", UPDATED_AT);
	private static final UserProfileResponseDto NO_PROFILE = new UserProfileResponseDto(null, null, null, null, null,
			null, null);

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	UserService userService;
	@MockitoBean
	UserProfileService userProfileService;
	@MockitoBean
	SessionConditionService sessionConditionService;
	@MockitoBean
	CurrentUserProvider currentUserProvider;

	private static MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, String tokenOrNull) {
		return tokenOrNull == null ? request
				: request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
	}

	private MvcResult getProfile(String tokenOrNull) throws Exception {
		return mockMvc.perform(withToken(get(PROFILE_URL), tokenOrNull)).andReturn();
	}

	private MvcResult putProfile(String body, String tokenOrNull) throws Exception {
		return mockMvc.perform(withToken(put(PROFILE_URL), tokenOrNull).contentType(MediaType.APPLICATION_JSON)
				.content(body)).andReturn();
	}

	private MvcResult getPrefill(String tokenOrNull) throws Exception {
		return mockMvc.perform(withToken(get(PREFILL_URL), tokenOrNull)).andReturn();
	}

	/** updatedAt 은 오프셋 표기가 규정되지 않아(Handoff A20) Instant 로 비교하고 나머지 6키를 JsonNode 로 비교한다. */
	private static void assertProfileMatchesContract(JsonNode actual, JsonNode contract) {
		assertThat(without(actual, "updatedAt")).isEqualTo(without(contract, "updatedAt"));
		assertThat(OffsetDateTime.parse(actual.get("updatedAt").stringValue()).toInstant())
				.isEqualTo(OffsetDateTime.parse(contract.get("updatedAt").stringValue()).toInstant());
	}

	// ---- USR-02

	@Nested
	@DisplayName("USR-02 GET /users/{userId}/profile")
	class GetProfile {

		@Test
		@DisplayName("AC-I1·L2·L3 200, data 7키가 계약 /responses/200/data 와 같다(path userId 를 서비스에 전달)")
		void returns200MatchingContract() throws Exception {
			given(userProfileService.get(USER_ID)).willReturn(CONTRACT_PROFILE);

			JsonNode data = ApiJson.successData(getProfile(TOKEN), 200);

			assertThat(ApiJson.keys(data)).hasSize(7).isEqualTo(ApiJson.contractKeys(PROFILE_GET_CONTRACT,
					"/responses/200/data"));
			assertProfileMatchesContract(data, contractNode(PROFILE_GET_CONTRACT, "/responses/200/data"));
			verify(userProfileService).get(USER_ID);
		}

		@Test
		@DisplayName("AC-I2·L2 프로필이 없으면 200, 7키가 모두 null 로 존재한다(계약 /responses/200NoProfile/data)")
		void returns200AllNullWhenNoProfile() throws Exception {
			given(userProfileService.get(USER_ID)).willReturn(NO_PROFILE);

			JsonNode data = ApiJson.successData(getProfile(TOKEN), 200);

			assertThat(data).isEqualTo(contractNode(PROFILE_GET_CONTRACT, "/responses/200NoProfile/data"));
		}

		@Test
		@DisplayName("AC-I8 일부만 값이 있어도 나머지는 null 키로 존재한다")
		void partialProfileKeepsNullKeys() throws Exception {
			given(userProfileService.get(USER_ID)).willReturn(
					new UserProfileResponseDto(USER_ID, StaminaLevel.ACTIVE, null, null, null, null, UPDATED_AT));

			JsonNode data = ApiJson.successData(getProfile(TOKEN), 200);

			assertThat(ApiJson.keys(data)).hasSize(7);
			assertThat(data.get("staminaLevel").stringValue()).isEqualTo("ACTIVE");
			for (String key : new String[] {"travelStyle", "foodPref", "mobilityPref", "interests"}) {
				assertThat(data.has(key)).as(key).isTrue();
				assertThat(data.get(key).isNull()).as(key).isTrue();
			}
		}

		@Test
		@DisplayName("AC-I3·L4 서비스의 FORBIDDEN → 403(data=null, 계약 기본 문구)")
		void mapsForbidden() throws Exception {
			given(userProfileService.get(USER_ID)).willThrow(new BusinessException(ErrorCode.FORBIDDEN));

			MvcResult result = getProfile(TOKEN);

			ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, PROFILE_GET_CONTRACT,
					"/responses/403");
		}

		@Test
		@DisplayName("AC-I4·L4 서비스의 USER_NOT_FOUND → 404(계약 기본 문구)")
		void mapsUserNotFound() throws Exception {
			given(userProfileService.get(USER_ID)).willThrow(new BusinessException(ErrorCode.USER_NOT_FOUND));

			ContractAssertions.assertContractError(getProfile(TOKEN), ErrorCode.USER_NOT_FOUND, PROFILE_GET_CONTRACT,
					"/responses/404");
		}
	}

	// ---- USR-03

	@Nested
	@DisplayName("USR-03 PUT /users/{userId}/profile")
	class PutProfile {

		private String contractBody() {
			return contractNode(PROFILE_PUT_CONTRACT, "/request/body").toString();
		}

		@Test
		@DisplayName("AC-J1·L3 계약 body 로 PUT → 200, 계약 /responses/200/data 와 같고 요청 5필드가 서비스에 그대로 전달된다")
		void returns200AndPassesRequest() throws Exception {
			given(userProfileService.upsert(any(), any(UserProfileRequestDto.class))).willReturn(CONTRACT_PROFILE);

			JsonNode data = ApiJson.successData(putProfile(contractBody(), TOKEN), 200);

			assertThat(ApiJson.keys(data)).hasSize(7);
			assertProfileMatchesContract(data, contractNode(PROFILE_PUT_CONTRACT, "/responses/200/data"));
			verify(userProfileService).upsert(USER_ID, new UserProfileRequestDto(StaminaLevel.LIGHT, "힐링,사진", "한식",
					TransportType.PRIVATE_CAR, "역사,문화,사진"));
		}

		@Test
		@DisplayName("AC-J3 {} 도 200 이며 5필드가 모두 null 인 요청을 서비스에 넘긴다")
		void emptyObjectIsAccepted() throws Exception {
			given(userProfileService.upsert(any(), any(UserProfileRequestDto.class))).willReturn(NO_PROFILE);

			ApiJson.successData(putProfile("{}", TOKEN), 200);

			verify(userProfileService).upsert(USER_ID, new UserProfileRequestDto(null, null, null, null, null));
		}

		@Test
		@DisplayName("AC-J4 null 을 명시해도 200 이고 생략과 같은 요청이 전달된다")
		void explicitNullsEqualOmitted() throws Exception {
			given(userProfileService.upsert(any(), any(UserProfileRequestDto.class))).willReturn(NO_PROFILE);

			ApiJson.successData(putProfile("{\"staminaLevel\":null,\"interests\":null}", TOKEN), 200);

			verify(userProfileService).upsert(USER_ID, new UserProfileRequestDto(null, null, null, null, null));
		}

		@Test
		@DisplayName("AC-J10 정의되지 않은 필드(userId, createdAt, updatedAt)는 무시하고 200")
		void ignoresUnknownFields() throws Exception {
			given(userProfileService.upsert(any(), any(UserProfileRequestDto.class))).willReturn(CONTRACT_PROFILE);
			String body = "{\"foodPref\":\"한식\",\"userId\":\"someone-else\",\"createdAt\":\"2020-01-01T00:00:00Z\","
					+ "\"updatedAt\":\"2020-01-01T00:00:00Z\"}";

			ApiJson.successData(putProfile(body, TOKEN), 200);

			verify(userProfileService).upsert(USER_ID, new UserProfileRequestDto(null, null, "한식", null, null));
		}

		@Test
		@DisplayName("AC-J11 자유 텍스트는 가공 없이 그대로 전달된다")
		void passesFreeTextAsIs() throws Exception {
			given(userProfileService.upsert(any(), any(UserProfileRequestDto.class))).willReturn(CONTRACT_PROFILE);

			ApiJson.successData(putProfile("{\"travelStyle\":\"힐링, 사진 \",\"interests\":\" 역사 \"}", TOKEN), 200);

			verify(userProfileService).upsert(USER_ID, new UserProfileRequestDto(null, "힐링, 사진 ", null, null,
					" 역사 "));
		}

		@ParameterizedTest(name = "[{index}] {0}")
		@ValueSource(strings = {"{\"staminaLevel\":\"SUPER\"}", "{\"staminaLevel\":\"light\"}",
				"{\"staminaLevel\":\"가볍게\"}", "{\"mobilityPref\":\"GROUP_BUS\"}",
				"{\"mobilityPref\":\"WALK\"}", "{\"mobilityPref\":\"private_car\"}", "{\"mobilityPref\":\"자차\"}"})
		@DisplayName("AC-J5·J6·L4 enum 허용값 밖(GROUP_BUS 포함)은 400 INVALID_REQUEST(계약 기본 문구, 입력값 미포함), 서비스 미호출")
		void rejectsEnumOutOfRange(String body) throws Exception {
			MvcResult result = putProfile(body, TOKEN);

			ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, PROFILE_PUT_CONTRACT,
					"/responses/400");
			assertThat(ApiJson.bodyText(result)).doesNotContain("SUPER", "GROUP_BUS", "WALK");
			verifyNoInteractions(userProfileService);
		}

		@Test
		@DisplayName("AC-J7 body 가 없으면 400")
		void rejectsMissingBody() throws Exception {
			MvcResult result = mockMvc.perform(withToken(put(PROFILE_URL), TOKEN).contentType(MediaType.APPLICATION_JSON))
					.andReturn();

			ApiJson.error(result, ErrorCode.INVALID_REQUEST);
			verifyNoInteractions(userProfileService);
		}

		@ParameterizedTest(name = "[{index}] {0}")
		@ValueSource(strings = {"{", "not json", "[]", "{\"travelStyle\":{\"a\":1}}", "{\"interests\":[\"a\"]}",
				"{\"staminaLevel\":{\"a\":1}}"})
		@DisplayName("AC-J7 깨진 JSON·문자열 자리의 객체/배열은 400, 서비스 미호출")
		void rejectsMalformedBodies(String body) throws Exception {
			MvcResult result = putProfile(body, TOKEN);

			ApiJson.error(result, ErrorCode.INVALID_REQUEST);
			verifyNoInteractions(userProfileService);
		}

		@Test
		@DisplayName("AC-J7 Content-Type 이 text/plain 이면 415 UNSUPPORTED_MEDIA_TYPE")
		void rejectsNonJsonContentType() throws Exception {
			MvcResult result = mockMvc.perform(withToken(put(PROFILE_URL), TOKEN).contentType(MediaType.TEXT_PLAIN)
					.content("{}")).andReturn();

			ApiJson.error(result, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
			verifyNoInteractions(userProfileService);
		}

		@Test
		@DisplayName("AC-J8·L4 서비스의 FORBIDDEN → 403, USER_NOT_FOUND → 404")
		void mapsForbiddenAndNotFound() throws Exception {
			given(userProfileService.upsert(any(), any(UserProfileRequestDto.class)))
					.willThrow(new BusinessException(ErrorCode.FORBIDDEN))
					.willThrow(new BusinessException(ErrorCode.USER_NOT_FOUND));

			ContractAssertions.assertContractError(putProfile("{}", TOKEN), ErrorCode.FORBIDDEN,
					PROFILE_PUT_CONTRACT, "/responses/403");
			ContractAssertions.assertContractError(putProfile("{}", TOKEN), ErrorCode.USER_NOT_FOUND,
					PROFILE_PUT_CONTRACT, "/responses/404");
		}

		@Test
		@DisplayName("AC-J9 토큰 없음 + 잘못된 body 는 400 이 아니라 401 이다")
		void unauthorizedTakesPrecedenceOverValidation() throws Exception {
			MvcResult result = putProfile("{\"staminaLevel\":\"SUPER\"}", null);

			ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, PROFILE_PUT_CONTRACT,
					"/responses/401");
			verifyNoInteractions(userProfileService);
		}
	}

	// ---- USR-04

	@Nested
	@DisplayName("USR-04 GET /users/{userId}/prefill")
	class Prefill {

		@Test
		@DisplayName("AC-K1·L2·L3 200, data 는 profile(7)·lastSession(17) 이고 계약 /responses/200/data 와 같다")
		void returns200MatchingContract() throws Exception {
			given(sessionConditionService.prefill(USER_ID))
					.willReturn(new SessionPrefillResponseDto(CONTRACT_PROFILE, responseOf("사진 위주", RestLevel.OFTEN)));

			JsonNode data = ApiJson.successData(getPrefill(TOKEN), 200);

			JsonNode contract = contractNode(PREFILL_CONTRACT, "/responses/200/data");
			assertThat(ApiJson.keys(data)).containsExactly("lastSession", "profile");
			assertProfileMatchesContract(data.get("profile"), contract.get("profile"));
			assertThat(data.get("lastSession")).isEqualTo(contract.get("lastSession"));
			assertThat(ApiJson.keys(data.get("lastSession"))).hasSize(17);
			verify(sessionConditionService).prefill(USER_ID);
		}

		@Test
		@DisplayName("AC-K2·L2 최초 방문: profile 은 7필드 모두 null 객체, lastSession 은 null 키 (계약 /responses/200FirstVisit/data)")
		void returns200FirstVisit() throws Exception {
			given(sessionConditionService.prefill(USER_ID)).willReturn(new SessionPrefillResponseDto(NO_PROFILE, null));

			JsonNode data = ApiJson.successData(getPrefill(TOKEN), 200);

			assertThat(data).isEqualTo(contractNode(PREFILL_CONTRACT, "/responses/200FirstVisit/data"));
			assertThat(data.get("profile").isObject()).isTrue();
			assertThat(data.has("lastSession")).isTrue();
			assertThat(data.get("lastSession").isNull()).isTrue();
		}

		@Test
		@DisplayName("AC-K5·L4 서비스의 FORBIDDEN → 403, USER_NOT_FOUND → 404")
		void mapsForbiddenAndNotFound() throws Exception {
			given(sessionConditionService.prefill(USER_ID)).willThrow(new BusinessException(ErrorCode.FORBIDDEN))
					.willThrow(new BusinessException(ErrorCode.USER_NOT_FOUND));

			ContractAssertions.assertContractError(getPrefill(TOKEN), ErrorCode.FORBIDDEN, PREFILL_CONTRACT,
					"/responses/403");
			ContractAssertions.assertContractError(getPrefill(TOKEN), ErrorCode.USER_NOT_FOUND, PREFILL_CONTRACT,
					"/responses/404");
		}
	}

	// ---- 401 (세 경로 공통)

	private MvcResult call(String endpoint, String tokenOrNull) throws Exception {
		return switch (endpoint) {
			case "GET profile" -> getProfile(tokenOrNull);
			case "PUT profile" -> putProfile("{}", tokenOrNull);
			default -> getPrefill(tokenOrNull);
		};
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"GET profile", "PUT profile", "GET prefill"})
	@DisplayName("AC-I6·K5·L4 토큰이 없으면 세 경로 모두 401 UNAUTHORIZED(WWW-Authenticate: Bearer)이고 서비스를 호출하지 않는다")
	void withoutTokenIsUnauthorized(String endpoint) throws Exception {
		MvcResult result = call(endpoint, null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoInteractions(userProfileService, sessionConditionService);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.user.controller.UserProfileWebMvcTest#endpointsWithBadTokens")
	@DisplayName("AC-I6 만료·위조 토큰도 세 경로 모두 401 이고 서비스를 호출하지 않는다")
	void badTokensAreUnauthorized(String endpoint, String description, String token) throws Exception {
		MvcResult result = call(endpoint, token);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(userProfileService, sessionConditionService);
	}

	static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> endpointsWithBadTokens() {
		return java.util.stream.Stream.of("GET profile", "PUT profile", "GET prefill").flatMap(endpoint -> JwtTestSupport
				.expiredAndInvalidTokens().map(args -> org.junit.jupiter.params.provider.Arguments.of(endpoint,
						args.get()[0], args.get()[1])));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"/api/v1/users/" + USER_ID + "/profile", "/api/v1/users/" + USER_ID + "/prefill"})
	@DisplayName("AC-I6 X-User-Id 헤더만으로는 401 (사칭 방지)")
	void userIdHeaderAloneIsUnauthorized(String url) throws Exception {
		MvcResult result = mockMvc.perform(get(url).header("X-User-Id", USER_ID)).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(userProfileService, sessionConditionService);
	}
}
