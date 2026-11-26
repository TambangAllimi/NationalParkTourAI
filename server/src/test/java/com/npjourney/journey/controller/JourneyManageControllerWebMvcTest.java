package com.npjourney.journey.controller;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JOURNEY_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyEndpointDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.RouteSegmentDto;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.session.support.ContractAssertions;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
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
 * JourneyManageController(JRN-02~05) 슬라이스: JourneyService·CurrentUserProvider 는 mock,
 * SecurityConfig·GlobalExceptionHandler 는 실제다. 계약은 journey.{get,list,status,memo}.json.
 */
@WebMvcTest(JourneyManageController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("JourneyManageController 슬라이스 (실제 SecurityConfig, JourneyService mock)")
class JourneyManageControllerWebMvcTest {

	private static final String JOURNEYS_URL = "/api/v1/journeys";
	private static final String DETAIL_URL = JOURNEYS_URL + "/" + JOURNEY_ID;
	private static final String MEMO_TEXT = "오늘 단풍이 좋았다";
	private static final String TOKEN = JwtTestSupport.validToken("user-a", true);

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	JourneyService journeyService;
	@MockitoBean
	CurrentUserProvider currentUserProvider;

	/** 4개 엔드포인트와 각 계약 파일. request() 는 유효한 요청을 만든다. */
	enum Endpoint {
		DETAIL("journey.get.json"),
		LIST("journey.list.json"),
		STATUS("journey.status.json"),
		MEMO("journey.memo.json");

		private final String contract;

		Endpoint(String contract) {
			this.contract = contract;
		}

		String contract() {
			return contract;
		}

		MockHttpServletRequestBuilder request() {
			return switch (this) {
				case DETAIL -> get(DETAIL_URL);
				case LIST -> get(JOURNEYS_URL);
				case STATUS -> patch(DETAIL_URL + "/status").contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"IN_PROGRESS\"}");
				case MEMO -> put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON)
						.content(memoBody(MEMO_TEXT));
			};
		}
	}

	// ---- 도우미 ----

	private static String memoBody(String memo) {
		return "{\"memo\":\"" + memo + "\"}";
	}

	private MvcResult send(MockHttpServletRequestBuilder request, String tokenOrNull) throws Exception {
		if (tokenOrNull != null) {
			request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
		}
		return mockMvc.perform(request).andReturn();
	}

	private static JsonNode contractNode(String file, String pointer) {
		return ApiJson.contract(file).at(pointer);
	}

	private void stubFailure(Endpoint endpoint, RuntimeException failure) {
		switch (endpoint) {
			case DETAIL -> given(journeyService.get(any())).willThrow(failure);
			case LIST -> given(journeyService.listByUser(any(), any())).willThrow(failure);
			case STATUS -> given(journeyService.changeStatus(any(), any())).willThrow(failure);
			case MEMO -> given(journeyService.updateMemo(any(), any())).willThrow(failure);
		}
	}

	private void stubExample(Endpoint endpoint, JsonNode example) {
		switch (endpoint) {
			case DETAIL -> given(journeyService.get(JOURNEY_ID)).willReturn(detailFrom(example));
			case LIST -> given(journeyService.listByUser(null, null)).willReturn(summariesFrom(example));
			case STATUS -> given(journeyService.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS))
					.willReturn(summaryFrom(example));
			case MEMO -> given(journeyService.updateMemo(JOURNEY_ID, MEMO_TEXT)).willReturn(detailFrom(example));
		}
	}

	// ---- 계약 예시 → DTO (AC-JR-C4: 키·값까지 같은 응답을 재현하려고 예시에서 DTO 를 만든다) ----

	private static OffsetDateTime time(JsonNode node, String key) {
		return node.get(key).isNull() ? null : OffsetDateTime.parse(node.get(key).stringValue());
	}

	private static String text(JsonNode node, String key) {
		return node.get(key).isNull() ? null : node.get(key).stringValue();
	}

	private static Integer intOrNull(JsonNode node, String key) {
		return node.get(key).isNull() ? null : node.get(key).intValue();
	}

	private static GeoPointDto point(JsonNode node) {
		return new GeoPointDto(node.get("lat").doubleValue(), node.get("lng").doubleValue());
	}

	private static JourneyResponseDto detailFrom(JsonNode data) {
		List<JourneyItemResponseDto> items = new ArrayList<>();
		for (JsonNode item : data.get("items")) {
			items.add(new JourneyItemResponseDto(item.get("itemId").longValue(), item.get("seqNo").intValue(),
					PlaceType.valueOf(text(item, "placeType")), item.get("placeRefId").longValue(),
					text(item, "placeName"), PlaceCategory.valueOf(text(item, "category")),
					item.get("lat").doubleValue(), item.get("lng").doubleValue(), time(item, "arrivalTime"),
					time(item, "departureTime"), intOrNull(item, "durationMin"), intOrNull(item, "travelTimeToNextMin"),
					item.get("travelEstimated").booleanValue(), item.get("completed").booleanValue(),
					text(item, "recommendReason"),
					item.get("source").isNull() ? null : DataSource.valueOf(text(item, "source")),
					text(item, "sourceUrl"), AddedVia.valueOf(text(item, "addedVia"))));
		}
		JsonNode origin = data.get("origin");
		JourneyEndpointDto endpoint = origin.isNull() ? null
				: new JourneyEndpointDto(text(origin, "name"), point(origin.get("point")));
		JsonNode timing = data.get("timing");
		JourneyTimingDto timingDto = timing.isNull() ? null
				: new JourneyTimingDto(time(timing, "departureTime"), intOrNull(timing, "originTravelMin"),
						timing.get("originTravelEstimated").booleanValue(), intOrNull(timing, "returnTravelMin"),
						timing.get("returnTravelEstimated").booleanValue(), time(timing, "returnArrivalTime"));
		List<RouteSegmentDto> segments = new ArrayList<>();
		for (JsonNode segment : data.get("segments")) {
			segments.add(new RouteSegmentDto(segment.get("fromSeqNo").intValue(), segment.get("toSeqNo").intValue(),
					intOrNull(segment, "durationMin"), segment.get("estimated").booleanValue()));
		}
		List<GeoPointDto> mapRoute = new ArrayList<>();
		for (JsonNode route : data.get("mapRoute")) {
			mapRoute.add(point(route));
		}
		return new JourneyResponseDto(UUID.fromString(text(data, "journeyId")), text(data, "title"),
				ParkName.valueOf(text(data, "region")), JourneyStatus.valueOf(text(data, "status")),
				DurationType.valueOf(text(data, "durationType")), TransportType.valueOf(text(data, "transport")),
				LocalDate.parse(text(data, "startDate")), items, endpoint, timingDto, segments,
				data.get("routeEstimated").booleanValue(), ReasonStatus.valueOf(text(data, "reasonStatus")),
				text(data, "memo"), mapRoute, time(data, "createdAt"), time(data, "updatedAt"));
	}

	private static JourneySummaryResponseDto summaryFrom(JsonNode data) {
		return new JourneySummaryResponseDto(UUID.fromString(text(data, "journeyId")), text(data, "title"),
				ParkName.valueOf(text(data, "region")), JourneyStatus.valueOf(text(data, "status")),
				LocalDate.parse(text(data, "startDate")), data.get("itemCount").intValue());
	}

	private static List<JourneySummaryResponseDto> summariesFrom(JsonNode data) {
		List<JourneySummaryResponseDto> summaries = new ArrayList<>();
		for (JsonNode row : data) {
			summaries.add(summaryFrom(row));
		}
		return summaries;
	}

	// ---- C4: 계약 예시 = 실제 응답(키·값) ----

	static Stream<Arguments> contractExamples() {
		return Stream.of(
				Arguments.of("JRN-02 200(DONE)", Endpoint.DETAIL, "/responses/200/data"),
				Arguments.of("JRN-02 variants.pending", Endpoint.DETAIL, "/variants/pending/data"),
				Arguments.of("JRN-02 variants.failed", Endpoint.DETAIL, "/variants/failed/data"),
				Arguments.of("JRN-03 200(3건)", Endpoint.LIST, "/responses/200/data"),
				Arguments.of("JRN-03 variants.empty", Endpoint.LIST, "/variants/empty/data"),
				Arguments.of("JRN-04 200", Endpoint.STATUS, "/responses/200/data"),
				Arguments.of("JRN-05 200", Endpoint.MEMO, "/responses/200/data"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("contractExamples")
	@DisplayName("AC-JR-C4·W7 계약 예시를 DTO 로 만들어 서비스 mock 이 돌려주면 200 응답 data 가 예시와 키·값까지 같다")
	void responseEqualsContractExample(String label, Endpoint endpoint, String pointer) throws Exception {
		JsonNode expected = contractNode(endpoint.contract(), pointer);
		stubExample(endpoint, expected);

		MvcResult result = send(endpoint.request(), TOKEN);

		JsonNode data = ApiJson.successData(result, 200);
		ContractAssertions.assertSameShape(data, expected, "data");
		assertThat(data).isEqualTo(expected);
	}

	// ---- W7: 인자 변환 · 200 · ApiResultDto ----

	@Test
	@DisplayName("AC-JR-W7 JRN-02: path UUID 로 get(journeyId) 를 1회 호출하고 200 + ApiResultDto.ok 로 감싼다")
	void detailDelegatesAndWraps() throws Exception {
		stubExample(Endpoint.DETAIL, contractNode("journey.get.json", "/responses/200/data"));

		MvcResult result = send(get(DETAIL_URL), TOKEN);

		ApiJson.successData(result, 200);
		verify(journeyService).get(JOURNEY_ID);
		verifyNoMoreInteractions(journeyService);
	}

	@Test
	@DisplayName("AC-JR-W7 JRN-03: query 가 없으면 listByUser(null, null), userId·status 를 주면 그대로 전달한다")
	void listDelegatesQueryParameters() throws Exception {
		given(journeyService.listByUser(any(), any())).willReturn(List.of());

		ApiJson.successData(send(get(JOURNEYS_URL), TOKEN), 200);
		ApiJson.successData(send(get(JOURNEYS_URL).param("userId", "user-a").param("status", "IN_PROGRESS"), TOKEN),
				200);
		ApiJson.successData(send(get(JOURNEYS_URL).param("status", "PLANNING"), TOKEN), 200);

		verify(journeyService).listByUser(null, null);
		verify(journeyService).listByUser("user-a", JourneyStatus.IN_PROGRESS);
		verify(journeyService).listByUser(null, JourneyStatus.PLANNING);
		verifyNoMoreInteractions(journeyService);
	}

	@Test
	@DisplayName("AC-JR-W7·L3 JRN-03: 빈 userId 는 컨트롤러가 그대로 서비스에 넘기고 서비스의 INVALID_REQUEST 가 400 이 된다")
	void listBlankUserIdIsRejectedByService() throws Exception {
		given(journeyService.listByUser("", null)).willThrow(new BusinessException(ErrorCode.INVALID_REQUEST));

		MvcResult result = send(get(JOURNEYS_URL).param("userId", ""), TOKEN);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verify(journeyService).listByUser("", null);
	}

	@Test
	@DisplayName("AC-JR-W7 JRN-04: body.status 를 changeStatus(journeyId, status) 로 1회 전달한다")
	void statusDelegatesBodyStatus() throws Exception {
		stubExample(Endpoint.STATUS, contractNode("journey.status.json", "/responses/200/data"));

		ApiJson.successData(send(Endpoint.STATUS.request(), TOKEN), 200);

		verify(journeyService).changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS);
		verifyNoMoreInteractions(journeyService);
	}

	@Test
	@DisplayName("AC-JR-W7·M3 JRN-05: body.memo 를 updateMemo(journeyId, memo) 로 전달한다(null·키 없음도 null 로 전달)")
	void memoDelegatesBodyMemo() throws Exception {
		JsonNode example = contractNode("journey.memo.json", "/responses/200/data");
		given(journeyService.updateMemo(any(), any())).willReturn(detailFrom(example));

		ApiJson.successData(send(Endpoint.MEMO.request(), TOKEN), 200);
		ApiJson.successData(send(put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON)
				.content("{\"memo\":null}"), TOKEN), 200);
		ApiJson.successData(send(put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON)
				.content("{}"), TOKEN), 200);

		verify(journeyService).updateMemo(JOURNEY_ID, MEMO_TEXT);
		verify(journeyService, times(2)).updateMemo(JOURNEY_ID, null);
		verifyNoMoreInteractions(journeyService);
	}

	static Stream<Arguments> businessFailures() {
		return Stream.of(
				Arguments.of(Endpoint.DETAIL, ErrorCode.JOURNEY_NOT_FOUND, "/responses/404"),
				Arguments.of(Endpoint.STATUS, ErrorCode.JOURNEY_NOT_FOUND, "/responses/404"),
				Arguments.of(Endpoint.MEMO, ErrorCode.JOURNEY_NOT_FOUND, "/responses/404"),
				Arguments.of(Endpoint.DETAIL, ErrorCode.FORBIDDEN, "/responses/403"),
				Arguments.of(Endpoint.LIST, ErrorCode.FORBIDDEN, "/responses/403"),
				Arguments.of(Endpoint.STATUS, ErrorCode.FORBIDDEN, "/responses/403"),
				Arguments.of(Endpoint.MEMO, ErrorCode.FORBIDDEN, "/responses/403"),
				Arguments.of(Endpoint.STATUS, ErrorCode.INVALID_STATUS_TRANSITION, "/responses/409"),
				Arguments.of(Endpoint.LIST, ErrorCode.INVALID_REQUEST, "/responses/400/invalidStatus"));
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("businessFailures")
	@DisplayName("AC-JR-W7·C5 서비스가 BusinessException 을 던지면 404/403/409/400 으로 변환하고 계약 오류 예시와 code·message 가 같다")
	void mapsBusinessExceptions(Endpoint endpoint, ErrorCode code, String pointer) throws Exception {
		stubFailure(endpoint, new BusinessException(code));

		MvcResult result = send(endpoint.request(), TOKEN);

		ContractAssertions.assertContractError(result, code, endpoint.contract(), pointer);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-JR-W7·W8 IllegalStateException → 500 INTERNAL_ERROR 기본 메시지, 내부 사유·스택트레이스를 노출하지 않는다")
	void mapsUnexpectedExceptionTo500(Endpoint endpoint) throws Exception {
		stubFailure(endpoint, new IllegalStateException("내부-사유-9f2a TravelTimeMatrix"));

		MvcResult result = send(endpoint.request(), TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		ContractAssertions.assertNoLeak(result, TOKEN, "내부-사유-9f2a", "TravelTimeMatrix");
	}

	// ---- W8: 비노출 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-JR-W8 성공 응답 본문에 토큰·다른 사용자 id·스택트레이스가 없다")
	void successBodyDoesNotLeak(Endpoint endpoint) throws Exception {
		JsonNode example = switch (endpoint) {
			case DETAIL -> contractNode("journey.get.json", "/responses/200/data");
			case LIST -> contractNode("journey.list.json", "/responses/200/data");
			case STATUS -> contractNode("journey.status.json", "/responses/200/data");
			case MEMO -> contractNode("journey.memo.json", "/responses/200/data");
		};
		stubExample(endpoint, example);

		MvcResult result = send(endpoint.request(), TOKEN);

		ApiJson.successData(result, 200);
		ContractAssertions.assertNoLeak(result, TOKEN, "user-b", "victim-user-id");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-JR-W8 403 응답 본문에 토큰·다른 사용자 id·스택트레이스가 없고 data=null 이다")
	void forbiddenBodyDoesNotLeak(Endpoint endpoint) throws Exception {
		stubFailure(endpoint, new BusinessException(ErrorCode.FORBIDDEN));

		MvcResult result = send(endpoint.request(), TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		ContractAssertions.assertNoLeak(result, TOKEN, "user-b", "user-a");
	}

	// ---- W1: 401 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-JR-W1·C5 토큰 없음 → 401 UNAUTHORIZED, WWW-Authenticate: Bearer, 계약 401 과 같고 서비스 상호작용 0")
	void withoutTokenIsUnauthorized(Endpoint endpoint) throws Exception {
		MvcResult result = send(endpoint.request(), null);

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, endpoint.contract(), "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoInteractions(journeyService);
	}

	static Stream<Arguments> endpointsWithBadTokens() {
		return Arrays.stream(Endpoint.values()).flatMap(endpoint -> JwtTestSupport.expiredAndInvalidTokens()
				.map(tokenCase -> Arguments.of(endpoint, tokenCase.get()[0], tokenCase.get()[1])));
	}

	@ParameterizedTest(name = "[{index}] {0} / {1}")
	@MethodSource("endpointsWithBadTokens")
	@DisplayName("AC-JR-W1 만료·위조 토큰 → 4개 엔드포인트 모두 401 UNAUTHORIZED 이고 서비스 상호작용 0")
	void badTokensAreUnauthorized(Endpoint endpoint, String description, String token) throws Exception {
		MvcResult result = send(endpoint.request(), token);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(journeyService);
	}

	@Test
	@DisplayName("AC-JR-W1 401 이 본문 검증(400)·경로 형식(400)보다 먼저다")
	void unauthorizedTakesPrecedenceOverValidation() throws Exception {
		MvcResult emptyStatusBody = send(patch(DETAIL_URL + "/status").contentType(MediaType.APPLICATION_JSON)
				.content("{}"), null);
		MvcResult tooLongMemo = send(put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON)
				.content(memoBody("가".repeat(501))), null);
		MvcResult badPath = send(get(JOURNEYS_URL + "/abc"), null);

		ApiJson.errorWithDefaultMessage(emptyStatusBody, ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(tooLongMemo, ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(badPath, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(journeyService);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-JR-W5 X-User-Id 헤더만 있고 토큰이 없으면 401, 서비스 상호작용 0(헤더로 사칭 불가)")
	void userIdHeaderAloneDoesNotAuthenticate(Endpoint endpoint) throws Exception {
		MvcResult result = send(endpoint.request().header("X-User-Id", "user-a"), null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(journeyService);
	}

	// ---- W4: 경로 형식 ----

	static Stream<Arguments> invalidIdRequests() {
		Stream.Builder<Arguments> builder = Stream.builder();
		for (String id : List.of("abc", "1234", "not-a-uuid", "zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz")) {
			builder.add(Arguments.of("GET " + id, get(JOURNEYS_URL + "/" + id)));
			builder.add(Arguments.of("PATCH " + id, patch(JOURNEYS_URL + "/" + id + "/status")
					.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_PROGRESS\"}")));
			builder.add(Arguments.of("PUT " + id, put(JOURNEYS_URL + "/" + id + "/memo")
					.contentType(MediaType.APPLICATION_JSON).content(memoBody(MEMO_TEXT))));
		}
		return builder.build();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("invalidIdRequests")
	@DisplayName("AC-JR-W4 UUID 형식이 아닌 journeyId → 400 INVALID_REQUEST(404·500 아님), 서비스 호출 0")
	void rejectsNonUuidJourneyId(String label, MockHttpServletRequestBuilder request) throws Exception {
		MvcResult result = send(request, TOKEN);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(journeyService);
	}

	@Test
	@DisplayName("AC-JR-W4·C5 JRN-02 경로 형식 오류 응답은 계약 400.invalidId 와 code·message 가 같다")
	void invalidIdMatchesContract() throws Exception {
		MvcResult result = send(get(JOURNEYS_URL + "/abc"), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, "journey.get.json",
				"/responses/400/invalidId");
	}

	// ---- L4: status query 허용값 ----

	@ParameterizedTest(name = "[{index}] status=\"{0}\"")
	@ValueSource(strings = {"DONE", "planning", "계획중", ""})
	@DisplayName("AC-JR-L4 status 허용값 밖(DONE·planning·계획중·빈 문자열) → 400 INVALID_REQUEST, 서비스 호출 0")
	void rejectsInvalidStatusQuery(String status) throws Exception {
		MvcResult result = send(get(JOURNEYS_URL).param("status", status), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, "journey.list.json",
				"/responses/400/invalidStatus");
		verifyNoInteractions(journeyService);
	}

	// ---- S3: JRN-04 본문 검증 ----

	static Stream<Arguments> invalidStatusBodies() {
		return Stream.of(
				Arguments.of("본문 없음", null),
				Arguments.of("빈 객체", "{}"),
				Arguments.of("status=null", "{\"status\":null}"),
				Arguments.of("status=DONE", "{\"status\":\"DONE\"}"),
				Arguments.of("status=진행중", "{\"status\":\"진행중\"}"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("invalidStatusBodies")
	@DisplayName("AC-JR-S3 JRN-04 본문 없음·{}·null·DONE·진행중 → 400 INVALID_REQUEST, 서비스 호출 0")
	void rejectsInvalidStatusBodies(String label, String body) throws Exception {
		MockHttpServletRequestBuilder request = patch(DETAIL_URL + "/status").contentType(MediaType.APPLICATION_JSON);
		if (body != null) {
			request.content(body);
		}

		MvcResult result = send(request, TOKEN);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(journeyService);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{}", "{\"status\":null}"})
	@DisplayName("AC-JR-S3·C5 status 누락·null 의 오류 메시지는 계약 400.statusNull('status: 필수 입력입니다.')과 같다")
	void statusNullMessageMatchesContract(String body) throws Exception {
		MvcResult result = send(patch(DETAIL_URL + "/status").contentType(MediaType.APPLICATION_JSON).content(body),
				TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, "journey.status.json",
				"/responses/400/statusNull");
		verifyNoInteractions(journeyService);
	}

	// ---- M2·M4·M5: JRN-05 본문 ----

	@Test
	@DisplayName("AC-JR-M2·C5 memo 501자 → 400, 메시지가 계약 400.tooLong('memo: 메모는 500자 이하여야 합니다.')과 같고 서비스 호출 0")
	void memoTooLongMatchesContract() throws Exception {
		MvcResult result = send(put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON)
				.content(memoBody("가".repeat(501))), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, "journey.memo.json",
				"/responses/400/tooLong");
		verifyNoInteractions(journeyService);
	}

	@Test
	@DisplayName("AC-JR-M2·M4 memo 한글 500자·이모지 250개(UTF-16 500단위)는 200 으로 서비스에 그대로 전달된다")
	void memoAtLimitIsAccepted() throws Exception {
		JsonNode example = contractNode("journey.memo.json", "/responses/200/data");
		given(journeyService.updateMemo(any(), any())).willReturn(detailFrom(example));
		String korean = "가".repeat(500);
		String emoji = "😀".repeat(250);

		ApiJson.successData(send(put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON)
				.content(memoBody(korean)), TOKEN), 200);
		ApiJson.successData(send(put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON)
				.content(memoBody(emoji)), TOKEN), 200);

		verify(journeyService).updateMemo(JOURNEY_ID, korean);
		verify(journeyService).updateMemo(JOURNEY_ID, emoji);
	}

	@Test
	@DisplayName("AC-JR-M4 이모지 251개(502단위)는 400 INVALID_REQUEST")
	void emojiOverLimitIsRejected() throws Exception {
		MvcResult result = send(put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON)
				.content(memoBody("😀".repeat(251))), TOKEN);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(journeyService);
	}

	static Stream<Arguments> invalidMemoBodies() {
		return Stream.of(
				Arguments.of("memo 가 객체", "{\"memo\":{\"a\":1}}"),
				Arguments.of("깨진 JSON", "{\"memo\":"),
				Arguments.of("본문 없음", null));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("invalidMemoBodies")
	@DisplayName("AC-JR-M5 JRN-05 본문 형식 오류(객체·깨진 JSON·본문 없음) → 400 INVALID_REQUEST, 서비스 호출 0")
	void rejectsMalformedMemoBodies(String label, String body) throws Exception {
		MockHttpServletRequestBuilder request = put(DETAIL_URL + "/memo").contentType(MediaType.APPLICATION_JSON);
		if (body != null) {
			request.content(body);
		}

		MvcResult result = send(request, TOKEN);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(journeyService);
	}
}
