package com.npjourney.journey.controller;

import static com.npjourney.journey.integration.EditFixtures.JOURNEY_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.contract.EditContractDtos;
import com.npjourney.journey.contract.ReplanContractDtos;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import com.npjourney.journey.edit.JourneyEditOrchestrator;
import com.npjourney.journey.replan.ReplanFixtures;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.session.support.ContractAssertions;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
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
 * EDT-05·06 컨트롤러 슬라이스(AC-RP-V1·V4~V7·W1·W4·W7, P7 응답 형태, C3 의 오류 예시). 오케스트레이터·서비스·
 * CurrentUserProvider 는 mock, SecurityConfig·GlobalExceptionHandler 는 실제다. 교차 필드 검증(MSG_NO_REASON·
 * MSG_UNAVAILABLE)은 오케스트레이터 몫이라 JourneyEditControllerReplanFlowWebMvcTest 가 실제 오케스트레이터로 본다.
 */
@WebMvcTest(JourneyEditController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("JourneyEditController 재계획 슬라이스 (실제 SecurityConfig, JourneyEditOrchestrator mock)")
class JourneyEditControllerReplanWebMvcTest {

	private static final String BASE_URL = "/api/v1/journeys/" + JOURNEY_ID;
	private static final String TOKEN = JwtTestSupport.validToken("user-a", true);
	private static final String TIME = "\"2026-10-17T11:10:00+09:00\"";

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	JourneyEditOrchestrator orchestrator;
	@MockitoBean
	JourneyEditService editService;
	@MockitoBean
	CurrentUserProvider currentUserProvider;

	/** 두 엔드포인트와 계약 파일. */
	enum Api {
		PROPOSE("replan.propose.json", "/replan"),
		CONFIRM("replan.confirm.json", "/replan/confirm");

		private final String contract;
		private final String path;

		Api(String contract, String path) {
			this.contract = contract;
			this.path = path;
		}

		String contract() {
			return contract;
		}

		String url() {
			return BASE_URL + path;
		}
	}

	// ---- 도우미 ----

	private static String body(String codes, String text, String time, String lat, String lng) {
		List<String> fields = new java.util.ArrayList<>();
		if (codes != null) {
			fields.add("\"reasonCodes\":" + codes);
		}
		if (text != null) {
			fields.add("\"reasonText\":" + text);
		}
		if (time != null) {
			fields.add("\"currentTime\":" + time);
		}
		if (lat != null) {
			fields.add("\"currentLat\":" + lat);
		}
		if (lng != null) {
			fields.add("\"currentLng\":" + lng);
		}
		return "{" + String.join(",", fields) + "}";
	}

	private static String validBody() {
		return body("[\"REDUCE_WALK\",\"ADD_REST\"]", null, TIME, "35.5", "126.885");
	}

	private MvcResult send(MockHttpServletRequestBuilder request, String tokenOrNull) throws Exception {
		if (tokenOrNull != null) {
			request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
		}
		return mockMvc.perform(request).andReturn();
	}

	private MvcResult postJson(Api api, String json) throws Exception {
		return send(post(api.url()).contentType(MediaType.APPLICATION_JSON).content(json), TOKEN);
	}

	private void stubExamples() {
		given(orchestrator.proposeReplan(any(), any())).willReturn(ReplanContractDtos.proposal(
				ApiJson.contract("replan.propose.json").at("/responses/200/data")));
		given(orchestrator.confirmReplan(any(), any())).willReturn(EditContractDtos.journey(
				ApiJson.contract("replan.confirm.json").at("/responses/200/data")));
	}

	private void stubFailure(Api api, RuntimeException failure) {
		switch (api) {
			case PROPOSE -> given(orchestrator.proposeReplan(any(), any())).willThrow(failure);
			case CONFIRM -> given(orchestrator.confirmReplan(any(), any())).willThrow(failure);
		}
	}

	private void verifyNoCalls() {
		verifyNoInteractions(orchestrator, editService);
	}

	// ---- 계약 예시 = 실제 응답 (P7·C3) ----

	static Stream<Arguments> successExamples() {
		return Stream.of(
				Arguments.of("EDT-05 200", Api.PROPOSE, "replan.propose.json", "/responses/200/data"),
				Arguments.of("EDT-05 variants.fullReplan", Api.PROPOSE, "replan.propose.json",
						"/variants/fullReplan/response/data"),
				Arguments.of("EDT-06 200", Api.CONFIRM, "replan.confirm.json", "/responses/200/data"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("successExamples")
	@DisplayName("AC-RP-P7·C3 계약 예시를 DTO 로 만들어 mock 이 돌려주면 200 응답 data 가 예시와 키·값까지 같다(null 키 포함)")
	void responseEqualsContractExample(String label, Api api, String file, String pointer) throws Exception {
		JsonNode expected = ApiJson.contract(file).at(pointer);
		if (api == Api.PROPOSE) {
			given(orchestrator.proposeReplan(any(), any())).willReturn(ReplanContractDtos.proposal(expected));
		}
		else {
			given(orchestrator.confirmReplan(any(), any())).willReturn(EditContractDtos.journey(expected));
		}

		MvcResult result = postJson(api, validBody());

		JsonNode data = ApiJson.successData(result, 200);
		ContractAssertions.assertSameShape(data, expected, "data");
		assertThat(data).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-RP-P7 EDT-05 data 키는 정확히 before·after·beforeTiming·afterTiming·reasonText·reasonCodes 이고 항목은 18키·timing 은 6키·모든 시각이 +09:00")
	void proposalShape() throws Exception {
		stubExamples();

		JsonNode data = ApiJson.successData(postJson(Api.PROPOSE, validBody()), 200);

		assertThat(ApiJson.keys(data)).isEqualTo(new TreeSet<>(List.of("before", "after", "beforeTiming",
				"afterTiming", "reasonText", "reasonCodes")));
		for (String list : List.of("before", "after")) {
			for (JsonNode item : data.get(list)) {
				assertThat(ApiJson.keys(item)).hasSize(18);
				assertThat(item.get("arrivalTime").stringValue()).endsWith("+09:00");
				assertThat(item.get("departureTime").stringValue()).endsWith("+09:00");
			}
		}
		for (String timing : List.of("beforeTiming", "afterTiming")) {
			assertThat(ApiJson.keys(data.get(timing))).hasSize(6);
			assertThat(data.get(timing).get("departureTime").stringValue()).endsWith("+09:00");
			assertThat(data.get(timing).get("returnArrivalTime").stringValue()).endsWith("+09:00");
		}
		assertThat(data.get("reasonCodes").isArray()).isTrue();
		data.get("reasonCodes").forEach(code -> assertThat(code.isString()).isTrue());
		assertThat(ApiJson.keys(ApiJson.successData(postJson(Api.CONFIRM, validBody()), 200))).hasSize(17);
	}

	// ---- V1·W7: 인자 변환 · 200 ----

	static Stream<Arguments> validBodies() {
		OffsetDateTime time = OffsetDateTime.parse("2026-10-17T11:10:00+09:00");
		return Stream.of(
				Arguments.of("reasonCodes 만", body("[\"ADD_REST\",\"DELAY\"]", null, TIME, "35.5", "126.885"),
						List.of(ReplanReason.ADD_REST, ReplanReason.DELAY), null, time),
				Arguments.of("reasonText 만", body(null, "\"다리가 아파요\"", TIME, "35.5", "126.885"), null,
						"다리가 아파요", time),
				Arguments.of("둘 다", body("[\"PREFER_TRANSIT\"]", "\"비가 와요\"", TIME, "35.5", "126.885"),
						List.of(ReplanReason.PREFER_TRANSIT), "비가 와요", time),
				Arguments.of("빈 reasonCodes + 텍스트", body("[]", "\"쉬고 싶어요\"", TIME, "35.5", "126.885"),
						List.of(), "쉬고 싶어요", time));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("validBodies")
	@DisplayName("AC-RP-V1·W7 형상 3종: proposeReplan·confirmReplan(journeyId, request)를 올바른 인자로 1회씩 호출하고 200 이다")
	void delegatesValidShapes(String label, String json, List<ReplanReason> codes, String text,
			OffsetDateTime time) throws Exception {
		stubExamples();

		ApiJson.successData(postJson(Api.PROPOSE, json), 200);
		ApiJson.successData(postJson(Api.CONFIRM, json), 200);

		ArgumentCaptor<ReplanRequestDto> proposed = ArgumentCaptor.forClass(ReplanRequestDto.class);
		ArgumentCaptor<ReplanConfirmRequestDto> confirmed = ArgumentCaptor.forClass(ReplanConfirmRequestDto.class);
		verify(orchestrator, times(1)).proposeReplan(eq(JOURNEY_ID), proposed.capture());
		verify(orchestrator, times(1)).confirmReplan(eq(JOURNEY_ID), confirmed.capture());
		ReplanRequestDto propose = proposed.getValue();
		ReplanConfirmRequestDto confirm = confirmed.getValue();
		assertThat(propose.reasonCodes()).isEqualTo(codes);
		assertThat(propose.reasonText()).isEqualTo(text);
		assertThat(propose.targetItemId()).isNull();
		assertThat(propose.currentTime().toInstant()).as("Jackson 이 오프셋을 UTC 로 바꿔도 같은 순간이다")
				.isEqualTo(time.toInstant());
		assertThat(propose.currentLat()).isEqualTo(35.5);
		assertThat(propose.currentLng()).isEqualTo(126.885);
		assertThat(confirm.reasonCodes()).isEqualTo(codes);
		assertThat(confirm.reasonText()).isEqualTo(text);
		assertThat(confirm.currentTime().toInstant()).isEqualTo(time.toInstant());
		assertThat(confirm.currentLat()).isEqualTo(35.5);
		assertThat(confirm.currentLng()).isEqualTo(126.885);
		verifyNoMoreInteractions(orchestrator);
		verifyNoInteractions(editService);
	}

	// ---- V4: 허용값 밖 코드 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V4 허용값 밖 코드(KEEP_GROUP_BUS·SWITCH_INDIVIDUAL·FOO·소문자 delay)는 400 INVALID_REQUEST 이고 호출 0 이다")
	void unknownReasonCodesAreRejected(Api api) throws Exception {
		for (String code : List.of("KEEP_GROUP_BUS", "SWITCH_INDIVIDUAL", "FOO", "delay")) {
			MvcResult result = postJson(api, body("[\"" + code + "\"]", null, TIME, "35.5", "126.885"));

			ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		}
		verifyNoCalls();
	}

	// ---- V5: 위도·경도 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V5 위도 ±90·경도 ±180 경계는 통과하고(200) 범위를 넘으면 400 '{필드}: {메시지}' 이다")
	void latitudeAndLongitudeRange(Api api) throws Exception {
		stubExamples();
		for (String[] ok : new String[][] {{"90.0", "180.0"}, {"-90.0", "-180.0"}, {"0", "0"}}) {
			ApiJson.successData(postJson(api, body("[\"DELAY\"]", null, TIME, ok[0], ok[1])), 200);
		}
		String latMessage = "currentLat: 위도는 -90 이상 90 이하여야 합니다.";
		String lngMessage = "currentLng: 경도는 -180 이상 180 이하여야 합니다.";

		for (String lat : List.of("90.0001", "-90.0001")) {
			JsonNode error = ApiJson.error(postJson(api, body("[\"DELAY\"]", null, TIME, lat, "127.0")),
					ErrorCode.INVALID_REQUEST);
			assertThat(error.get("message").stringValue()).isEqualTo(latMessage);
		}
		for (String lng : List.of("180.0001", "-180.0001")) {
			JsonNode error = ApiJson.error(postJson(api, body("[\"DELAY\"]", null, TIME, "35.5", lng)),
					ErrorCode.INVALID_REQUEST);
			assertThat(error.get("message").stringValue()).isEqualTo(lngMessage);
		}
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V5 위도·경도 누락·null 은 400 '{필드}: 필수 입력입니다.' 이고 호출 0 이다")
	void latitudeAndLongitudeAreRequired(Api api) throws Exception {
		JsonNode missingLat = ApiJson.error(postJson(api, body("[\"DELAY\"]", null, TIME, null, "127.0")),
				ErrorCode.INVALID_REQUEST);
		JsonNode nullLng = ApiJson.error(postJson(api, body("[\"DELAY\"]", null, TIME, "35.5", "null")),
				ErrorCode.INVALID_REQUEST);

		assertThat(missingLat.get("message").stringValue()).contains("currentLat: 필수 입력입니다.");
		assertThat(nullLng.get("message").stringValue()).contains("currentLng: 필수 입력입니다.");
		verifyNoCalls();
	}

	// ---- V6: currentTime ----

	static Stream<Arguments> badTimeBodies() {
		return Stream.of(
				Arguments.of("currentTime 누락", body("[\"DELAY\"]", null, null, "35.5", "127.0")),
				Arguments.of("오프셋 없음", body("[\"DELAY\"]", null, "\"2026-10-17T10:00:00\"", "35.5", "127.0")),
				Arguments.of("날짜 아님", body("[\"DELAY\"]", null, "\"아무때나\"", "35.5", "127.0")),
				Arguments.of("깨진 JSON", "{\"reasonCodes\":[\"DELAY\","),
				Arguments.of("본문 없음", ""));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("badTimeBodies")
	@DisplayName("AC-RP-V6 currentTime 누락·오프셋 없음·날짜 아님·깨진 JSON·본문 없음은 400 INVALID_REQUEST 이고 호출 0 이다(제안·확정)")
	void badCurrentTimeIsRejected(String label, String json) throws Exception {
		for (Api api : Api.values()) {
			ApiJson.error(postJson(api, json), ErrorCode.INVALID_REQUEST);
		}
		verifyNoCalls();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V6 오프셋이 Z 나 +00:00 이어도 통과한다(같은 순간으로 파싱)")
	void utcOffsetsAreAccepted(Api api) throws Exception {
		stubExamples();

		ApiJson.successData(postJson(api, body("[\"DELAY\"]", null, "\"2026-10-17T02:10:00Z\"", "35.5", "127.0")),
				200);
		ApiJson.successData(postJson(api, body("[\"DELAY\"]", null, "\"2026-10-17T02:10:00+00:00\"", "35.5",
				"127.0")), 200);
	}

	// ---- V7: 길이·개수·형식 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V7 reasonText 500자는 통과, 501자는 400 'reasonText: 500자 이하여야 합니다.'")
	void reasonTextLength(Api api) throws Exception {
		stubExamples();
		String exactly500 = "\"" + "가".repeat(500) + "\"";
		String tooLong = "\"" + "가".repeat(501) + "\"";

		ApiJson.successData(postJson(api, body(null, exactly500, TIME, "35.5", "127.0")), 200);
		JsonNode error = ApiJson.error(postJson(api, body(null, tooLong, TIME, "35.5", "127.0")),
				ErrorCode.INVALID_REQUEST);

		assertThat(error.get("message").stringValue()).isEqualTo("reasonText: 500자 이하여야 합니다.");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V7 reasonCodes 6개는 통과, 7개는 400 'reasonCodes: 사유는 6개 이하여야 합니다.', null 원소는 400")
	void reasonCodesCount(Api api) throws Exception {
		stubExamples();
		String six = "[" + String.join(",", Collections.nCopies(6, "\"DELAY\"")) + "]";
		String seven = "[" + String.join(",", Collections.nCopies(7, "\"DELAY\"")) + "]";

		ApiJson.successData(postJson(api, body(six, null, TIME, "35.5", "127.0")), 200);
		JsonNode tooMany = ApiJson.error(postJson(api, body(seven, null, TIME, "35.5", "127.0")),
				ErrorCode.INVALID_REQUEST);
		JsonNode nullElement = ApiJson.error(postJson(api, body("[null,\"DELAY\"]", null, TIME, "35.5", "127.0")),
				ErrorCode.INVALID_REQUEST);

		assertThat(tooMany.get("message").stringValue()).isEqualTo("reasonCodes: 사유는 6개 이하여야 합니다.");
		assertThat(nullElement.get("message").stringValue()).isNotBlank();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V7 targetItemId 0·-1 은 400 'targetItemId: 양수여야 합니다.', 양수는 통과(값은 읽지 않는다)")
	void targetItemIdMustBePositive(Api api) throws Exception {
		stubExamples();
		for (String bad : List.of("0", "-1")) {
			JsonNode error = ApiJson.error(postJson(api,
					"{\"reasonCodes\":[\"DELAY\"],\"targetItemId\":" + bad + ",\"currentTime\":" + TIME
							+ ",\"currentLat\":35.5,\"currentLng\":127.0}"), ErrorCode.INVALID_REQUEST);
			assertThat(error.get("message").stringValue()).isEqualTo("targetItemId: 양수여야 합니다.");
		}

		ApiJson.successData(postJson(api, "{\"reasonCodes\":[\"DELAY\"],\"targetItemId\":103,\"currentTime\":"
				+ TIME + ",\"currentLat\":35.5,\"currentLng\":127.0}"), 200);
	}

	// ---- W4: 경로 형식 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-W4 journeyId 가 UUID 형식이 아니면 400 INVALID_REQUEST(404·500 아님)이고 호출 0 이다")
	void badJourneyIdIsBadRequest(Api api) throws Exception {
		String url = "/api/v1/journeys/abc" + (api == Api.PROPOSE ? "/replan" : "/replan/confirm");

		MvcResult result = send(post(url).contentType(MediaType.APPLICATION_JSON).content(validBody()), TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
		verifyNoCalls();
	}

	// ---- W1: 인증 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-W1 토큰 없음 → 401 UNAUTHORIZED, WWW-Authenticate: Bearer, 계약 401 과 같고 서비스 호출 0 이다")
	void withoutTokenIsUnauthorized(Api api) throws Exception {
		MvcResult result = send(post(api.url()).contentType(MediaType.APPLICATION_JSON).content(validBody()), null);

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, api.contract(), "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoCalls();
	}

	static Stream<Arguments> badTokens() {
		return Stream.of(Api.values()).flatMap(api -> JwtTestSupport.expiredAndInvalidTokens()
				.map(tokenCase -> Arguments.of(api, tokenCase.get()[0], tokenCase.get()[1])));
	}

	@ParameterizedTest(name = "[{index}] {0} / {1}")
	@MethodSource("badTokens")
	@DisplayName("AC-RP-W1 만료·위조 토큰 → 401 UNAUTHORIZED 이고 서비스 호출 0 이다")
	void badTokensAreUnauthorized(Api api, String description, String token) throws Exception {
		MvcResult result = send(post(api.url()).contentType(MediaType.APPLICATION_JSON).content(validBody()), token);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoCalls();
	}

	@Test
	@DisplayName("AC-RP-W1 401 이 본문 검증(400)·경로 형식(400)보다 먼저다")
	void unauthorizedTakesPrecedenceOverValidation() throws Exception {
		MvcResult emptyBody = send(post(BASE_URL + "/replan").contentType(MediaType.APPLICATION_JSON).content("{}"),
				null);
		MvcResult badPath = send(post("/api/v1/journeys/abc/replan/confirm").contentType(MediaType.APPLICATION_JSON)
				.content("{}"), null);

		ApiJson.errorWithDefaultMessage(emptyBody, ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(badPath, ErrorCode.UNAUTHORIZED);
		verifyNoCalls();
	}

	// ---- W7: 비즈니스 예외 매핑 · 계약 오류 예시 ----

	static Stream<Arguments> businessFailures() {
		Stream<Arguments> common = Stream.of(Api.PROPOSE, Api.CONFIRM).flatMap(api -> Stream.of(
				Arguments.of(api, ErrorCode.INVALID_REQUEST, ReplanFixtures.MSG_NO_REASON, "/responses/400/noReason"),
				Arguments.of(api, ErrorCode.INVALID_REQUEST, ReplanFixtures.MSG_UNAVAILABLE,
						"/responses/400/unavailable"),
				Arguments.of(api, ErrorCode.INVALID_REQUEST, ReplanFixtures.MSG_OTHER_DATE, "/responses/400/otherDate"),
				Arguments.of(api, ErrorCode.INVALID_REQUEST, ReplanFixtures.MSG_BEFORE_FROZEN,
						"/responses/400/beforeFrozen"),
				Arguments.of(api, ErrorCode.INVALID_REQUEST, ReplanFixtures.MSG_NOT_UNDERSTOOD,
						"/responses/400/notUnderstood"),
				Arguments.of(api, ErrorCode.INVALID_REQUEST, ReplanFixtures.MSG_NO_CANDIDATE,
						"/responses/400/noCandidate"),
				Arguments.of(api, ErrorCode.INVALID_REQUEST, ReplanFixtures.MSG_NO_FIT, "/responses/400/noFit"),
				Arguments.of(api, ErrorCode.FORBIDDEN, null, "/responses/403"),
				Arguments.of(api, ErrorCode.JOURNEY_NOT_FOUND, null, "/responses/404/journey"),
				Arguments.of(api, ErrorCode.SESSION_NOT_FOUND, null, "/responses/404/session"),
				Arguments.of(api, ErrorCode.INVALID_STATUS_TRANSITION, "종료된 여행은 수정할 수 없습니다.",
						"/responses/409/closedJourney"),
				Arguments.of(api, ErrorCode.LLM_CALL_FAILED, null, "/responses/502/llm"),
				Arguments.of(api, ErrorCode.ROUTE_CALL_FAILED, null, "/responses/502/route")));
		Stream<Arguments> concurrent = Stream.of(Arguments.of(Api.CONFIRM, ErrorCode.EDIT_CONFLICT, null,
				"/responses/409/concurrentEdit"));
		return Stream.concat(common, concurrent);
	}

	@ParameterizedTest(name = "[{index}] {0} {1} {3}")
	@MethodSource("businessFailures")
	@DisplayName("AC-RP-W7·C3 오케스트레이터가 BusinessException 을 던지면 400/403/404/409/502 로 변환하고 계약 오류 예시와 code·message 가 같다")
	void mapsBusinessExceptions(Api api, ErrorCode code, String message, String pointer) throws Exception {
		stubFailure(api, message == null ? new BusinessException(code) : new BusinessException(code, message));

		MvcResult result = postJson(api, validBody());

		ContractAssertions.assertContractError(result, code, api.contract(), pointer);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-W7·W8 IllegalStateException → 500 INTERNAL_ERROR 기본 메시지이고 내부 사유·좌표·스택트레이스를 노출하지 않는다")
	void mapsUnexpectedExceptionTo500(Api api) throws Exception {
		stubFailure(api, new IllegalStateException("내부-사유-9f2a TravelTimeMatrix 35.847"));

		MvcResult result = postJson(api, validBody());

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		ContractAssertions.assertNoLeak(result, TOKEN, "내부-사유-9f2a", "TravelTimeMatrix", "35.847");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-W2·W8 403 응답 본문에는 토큰·다른 사용자 id 가 없고 data=null 이다")
	void forbiddenBodyDoesNotLeak(Api api) throws Exception {
		stubFailure(api, new BusinessException(ErrorCode.FORBIDDEN));

		MvcResult result = postJson(api, validBody());

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		ContractAssertions.assertNoLeak(result, TOKEN, "user-b", "user-a");
	}

	@Test
	@DisplayName("AC-RP-W7 메서드: replan 에 GET 은 405 이고 오케스트레이터는 호출되지 않는다")
	void wrongMethodIsRejected() throws Exception {
		MvcResult getReplan = send(get(BASE_URL + "/replan"), TOKEN);
		MvcResult getConfirm = send(get(BASE_URL + "/replan/confirm"), TOKEN);

		assertThat(getReplan.getResponse().getStatus()).isEqualTo(405);
		assertThat(getConfirm.getResponse().getStatus()).isEqualTo(405);
		verify(orchestrator, never()).proposeReplan(any(), any());
		verify(orchestrator, never()).confirmReplan(any(), any());
	}
}
