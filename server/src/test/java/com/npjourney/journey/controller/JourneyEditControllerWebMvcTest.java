package com.npjourney.journey.controller;

import static com.npjourney.journey.integration.EditFixtures.JOURNEY_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.enums.EditOperationType;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.contract.EditContractDtos;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyEditRequestDto;
import com.npjourney.journey.dto.JourneyItemAddRequestDto;
import com.npjourney.journey.dto.JourneyItemReorderRequestDto;
import com.npjourney.journey.dto.JourneyItemReplaceRequestDto;
import com.npjourney.journey.dto.JourneyLiveResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.edit.JourneyEditOrchestrator;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.session.support.ContractAssertions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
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
 * JourneyEditController(EDT-01~04·07, JRN-06) 슬라이스: 오케스트레이터·서비스·CurrentUserProvider 는 mock,
 * SecurityConfig·GlobalExceptionHandler 는 실제다. 계약은 edit.{preview,apply}·item.{candidates,complete,uncomplete}·
 * journey.live.json 이다. 교차 필드 형상 검증(EditOperationValidator)은 오케스트레이터 몫이라 여기서는
 * Bean Validation 이 잡는 400 만 본다.
 */
@WebMvcTest(JourneyEditController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("JourneyEditController 슬라이스 (실제 SecurityConfig, JourneyEditOrchestrator·JourneyEditService mock)")
class JourneyEditControllerWebMvcTest {

	private static final String BASE_URL = "/api/v1/journeys/" + JOURNEY_ID;
	private static final String TOKEN = JwtTestSupport.validToken("user-a", true);
	private static final long ITEM_ID = 103L;
	private static final String REMOVE_BODY = "{\"operations\":[{\"type\":\"REMOVE\",\"itemId\":102}]}";
	private static final String OPERATIONS_SIZE_MESSAGE = "operations: 편집 연산은 1건 이상 20건 이하여야 합니다.";

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	JourneyEditOrchestrator orchestrator;
	@MockitoBean
	JourneyEditService editService;
	@MockitoBean
	CurrentUserProvider currentUserProvider;

	/** 6개 엔드포인트와 계약 파일. */
	enum Endpoint {
		PREVIEW("edit.preview.json"),
		APPLY("edit.apply.json"),
		CANDIDATES("item.candidates.json"),
		COMPLETE("item.complete.json"),
		UNCOMPLETE("item.uncomplete.json"),
		LIVE("journey.live.json");

		private final String contract;

		Endpoint(String contract) {
			this.contract = contract;
		}

		String contract() {
			return contract;
		}

		boolean hasItemPath() {
			return this == CANDIDATES || this == COMPLETE || this == UNCOMPLETE;
		}

		MockHttpServletRequestBuilder request() {
			return switch (this) {
				case PREVIEW -> post(BASE_URL + "/edit/preview").contentType(MediaType.APPLICATION_JSON)
						.content(REMOVE_BODY);
				case APPLY -> post(BASE_URL + "/edit/apply").contentType(MediaType.APPLICATION_JSON)
						.content(REMOVE_BODY);
				case CANDIDATES -> get(BASE_URL + "/items/" + ITEM_ID + "/candidates");
				case COMPLETE -> patch(BASE_URL + "/items/" + ITEM_ID + "/complete");
				case UNCOMPLETE -> patch(BASE_URL + "/items/" + ITEM_ID + "/uncomplete");
				case LIVE -> get(BASE_URL + "/live");
			};
		}

		/** 경로 변수를 잘못된 값으로 바꾼 요청(journeyId 형식 오류). */
		MockHttpServletRequestBuilder requestWithBadJourneyId() {
			String base = "/api/v1/journeys/abc";
			return switch (this) {
				case PREVIEW -> post(base + "/edit/preview").contentType(MediaType.APPLICATION_JSON)
						.content(REMOVE_BODY);
				case APPLY -> post(base + "/edit/apply").contentType(MediaType.APPLICATION_JSON).content(REMOVE_BODY);
				case CANDIDATES -> get(base + "/items/" + ITEM_ID + "/candidates");
				case COMPLETE -> patch(base + "/items/" + ITEM_ID + "/complete");
				case UNCOMPLETE -> patch(base + "/items/" + ITEM_ID + "/uncomplete");
				case LIVE -> get(base + "/live");
			};
		}
	}

	// ---- 도우미 ----

	private MvcResult send(MockHttpServletRequestBuilder request, String tokenOrNull) throws Exception {
		if (tokenOrNull != null) {
			request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
		}
		return mockMvc.perform(request).andReturn();
	}

	private MvcResult postJson(String path, String body) throws Exception {
		return send(post(BASE_URL + path).contentType(MediaType.APPLICATION_JSON).content(body), TOKEN);
	}

	private static JsonNode contractNode(String file, String pointer) {
		return ApiJson.contract(file).at(pointer);
	}

	private void stubFailure(Endpoint endpoint, RuntimeException failure) {
		switch (endpoint) {
			case PREVIEW -> given(orchestrator.previewEdit(any(), any())).willThrow(failure);
			case APPLY -> given(orchestrator.applyEdit(any(), any())).willThrow(failure);
			case CANDIDATES -> given(orchestrator.findReplacementCandidates(any(), any())).willThrow(failure);
			case COMPLETE -> given(editService.complete(any(), any())).willThrow(failure);
			case UNCOMPLETE -> given(editService.uncomplete(any(), any())).willThrow(failure);
			case LIVE -> given(orchestrator.live(any())).willThrow(failure);
		}
	}

	private void stubExample(Endpoint endpoint, JsonNode example) {
		switch (endpoint) {
			case PREVIEW -> given(orchestrator.previewEdit(any(), any()))
					.willReturn(EditContractDtos.preview(example));
			case APPLY -> given(orchestrator.applyEdit(any(), any())).willReturn(EditContractDtos.journey(example));
			case CANDIDATES -> given(orchestrator.findReplacementCandidates(any(), any()))
					.willReturn(EditContractDtos.candidates(example));
			case COMPLETE -> given(editService.complete(any(), any())).willReturn(EditContractDtos.item(example));
			case UNCOMPLETE -> given(editService.uncomplete(any(), any())).willReturn(EditContractDtos.item(example));
			case LIVE -> given(orchestrator.live(any())).willReturn(EditContractDtos.live(example));
		}
	}

	private void verifyNoServiceCalls() {
		verifyNoInteractions(orchestrator, editService);
	}

	private static JourneyEditOperationDto remove(long itemId) {
		return new JourneyEditOperationDto(EditOperationType.REMOVE, itemId, null, null, null);
	}

	// ---- C4·P7·L4: 계약 예시 = 실제 응답(키·값) ----

	static Stream<Arguments> contractExamples() {
		return Stream.of(
				Arguments.of("EDT-01 200(REMOVE)", Endpoint.PREVIEW, "/responses/200/data"),
				Arguments.of("EDT-01 variants.overAvailable", Endpoint.PREVIEW, "/variants/overAvailable/data"),
				Arguments.of("EDT-01 variants.within", Endpoint.PREVIEW, "/variants/within/data"),
				Arguments.of("EDT-02 200(ADD, PENDING)", Endpoint.APPLY, "/responses/200/data"),
				Arguments.of("EDT-02 variants.removeOnly", Endpoint.APPLY, "/variants/removeOnly/data"),
				Arguments.of("EDT-03 200(4곳)", Endpoint.CANDIDATES, "/responses/200/data"),
				Arguments.of("EDT-03 variants.empty", Endpoint.CANDIDATES, "/variants/empty/data"),
				Arguments.of("EDT-04 200", Endpoint.COMPLETE, "/responses/200/data"),
				Arguments.of("EDT-07 200", Endpoint.UNCOMPLETE, "/responses/200/data"),
				Arguments.of("JRN-06 200", Endpoint.LIVE, "/responses/200/data"),
				Arguments.of("JRN-06 variants.beforeDeparture", Endpoint.LIVE, "/variants/beforeDeparture/data"),
				Arguments.of("JRN-06 variants.travelling", Endpoint.LIVE, "/variants/travelling/data"),
				Arguments.of("JRN-06 variants.noWeather", Endpoint.LIVE, "/variants/noWeather/data"),
				Arguments.of("JRN-06 variants.afterEnd", Endpoint.LIVE, "/variants/afterEnd/data"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("contractExamples")
	@DisplayName("AC-ED-P7·L4·F2 계약 예시를 DTO 로 만들어 mock 이 돌려주면 200 응답 data 가 예시와 키·값까지 같다(값이 null 인 키도 존재)")
	void responseEqualsContractExample(String label, Endpoint endpoint, String pointer) throws Exception {
		JsonNode expected = contractNode(endpoint.contract(), pointer);
		stubExample(endpoint, expected);

		MvcResult result = send(endpoint.request(), TOKEN);

		JsonNode data = ApiJson.successData(result, 200);
		ContractAssertions.assertSameShape(data, expected, "data");
		assertThat(data).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-ED-L4 JRN-06 data 키는 정확히 journey·currentItem·nextItem·weather 이고 값이 없으면 null 로 존재한다")
	void liveKeysAreAlwaysPresent() throws Exception {
		JourneyResponseDto journey = EditContractDtos.journey(contractNode("journey.live.json", "/responses/200/data/journey"));
		given(orchestrator.live(JOURNEY_ID)).willReturn(new JourneyLiveResponseDto(journey, null, null, null));

		JsonNode data = ApiJson.successData(send(get(BASE_URL + "/live"), TOKEN), 200);

		assertThat(ApiJson.keys(data)).containsExactly("currentItem", "journey", "nextItem", "weather");
		assertThat(data.get("currentItem").isNull()).isTrue();
		assertThat(data.get("nextItem").isNull()).isTrue();
		assertThat(data.get("weather").isNull()).isTrue();
		assertThat(ApiJson.keys(data.get("journey"))).hasSize(17);
	}

	// ---- V1·W7: 인자 변환 · 200 · ApiResultDto ----

	static Stream<Arguments> validBodies() {
		return Stream.of(
				Arguments.of("REMOVE", REMOVE_BODY, remove(102L)),
				Arguments.of("REPLACE", "{\"operations\":[{\"type\":\"REPLACE\",\"itemId\":102,"
						+ "\"replace\":{\"placeType\":\"LOCAL_POI\",\"placeRefId\":900005}}]}",
						new JourneyEditOperationDto(EditOperationType.REPLACE, 102L, null,
								new JourneyItemReplaceRequestDto(PlaceType.LOCAL_POI, 900_005L), null)),
				Arguments.of("REORDER", "{\"operations\":[{\"type\":\"REORDER\","
						+ "\"reorder\":{\"orderedItemIds\":[101,103,102]}}]}",
						new JourneyEditOperationDto(EditOperationType.REORDER, null, null, null,
								new JourneyItemReorderRequestDto(List.of(101L, 103L, 102L)))),
				Arguments.of("ADD", "{\"operations\":[{\"type\":\"ADD\","
						+ "\"add\":{\"placeType\":\"LOCAL_POI\",\"placeRefId\":900004,\"afterSeqNo\":3}}]}",
						new JourneyEditOperationDto(EditOperationType.ADD, null,
								new JourneyItemAddRequestDto(PlaceType.LOCAL_POI, 900_004L, 3), null, null)));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("validBodies")
	@DisplayName("AC-ED-V1·W7 4종 정상 형상: previewEdit·applyEdit(journeyId, request)를 올바른 인자로 1회 호출하고 200 이다")
	void delegatesValidBodies(String label, String body, JourneyEditOperationDto expectedOperation) throws Exception {
		stubExample(Endpoint.PREVIEW, contractNode("edit.preview.json", "/responses/200/data"));
		stubExample(Endpoint.APPLY, contractNode("edit.apply.json", "/responses/200/data"));
		JourneyEditRequestDto expected = new JourneyEditRequestDto(List.of(expectedOperation));

		ApiJson.successData(postJson("/edit/preview", body), 200);
		ApiJson.successData(postJson("/edit/apply", body), 200);

		verify(orchestrator, times(1)).previewEdit(JOURNEY_ID, expected);
		verify(orchestrator, times(1)).applyEdit(JOURNEY_ID, expected);
		verifyNoMoreInteractions(orchestrator);
		verifyNoInteractions(editService);
	}

	@Test
	@DisplayName("AC-ED-V4 operations 가 20건이면 통과하고 서비스는 연산 20개를 받는다")
	void twentyOperationsPass() throws Exception {
		stubExample(Endpoint.PREVIEW, contractNode("edit.preview.json", "/responses/200/data"));
		List<String> operations = new ArrayList<>();
		for (int index = 0; index < 20; index++) {
			operations.add("{\"type\":\"REMOVE\",\"itemId\":" + (100 + index) + "}");
		}

		ApiJson.successData(postJson("/edit/preview", "{\"operations\":[" + String.join(",", operations) + "]}"), 200);

		org.mockito.ArgumentCaptor<JourneyEditRequestDto> captor = org.mockito.ArgumentCaptor
				.forClass(JourneyEditRequestDto.class);
		verify(orchestrator).previewEdit(any(), captor.capture());
		assertThat(captor.getValue().operations()).hasSize(20);
	}

	@Test
	@DisplayName("AC-ED-W7 경로 변수 UUID·Long 으로 findReplacementCandidates·complete·uncomplete·live 를 올바른 인자로 1회 호출한다")
	void delegatesPathVariables() throws Exception {
		stubExample(Endpoint.CANDIDATES, contractNode("item.candidates.json", "/responses/200/data"));
		stubExample(Endpoint.COMPLETE, contractNode("item.complete.json", "/responses/200/data"));
		stubExample(Endpoint.UNCOMPLETE, contractNode("item.uncomplete.json", "/responses/200/data"));
		stubExample(Endpoint.LIVE, contractNode("journey.live.json", "/responses/200/data"));

		for (Endpoint endpoint : List.of(Endpoint.CANDIDATES, Endpoint.COMPLETE, Endpoint.UNCOMPLETE, Endpoint.LIVE)) {
			ApiJson.successData(send(endpoint.request(), TOKEN), 200);
		}

		verify(orchestrator).findReplacementCandidates(JOURNEY_ID, ITEM_ID);
		verify(editService).complete(JOURNEY_ID, ITEM_ID);
		verify(editService).uncomplete(JOURNEY_ID, ITEM_ID);
		verify(orchestrator).live(JOURNEY_ID);
		verifyNoMoreInteractions(orchestrator, editService);
	}

	// ---- V2·V3·V4·V5: 400 (Bean Validation) ----

	static Stream<Arguments> invalidBodies() {
		return Stream.of(
				Arguments.of("operations 없음({})", "{}", OPERATIONS_SIZE_MESSAGE),
				Arguments.of("operations 빈 배열", "{\"operations\":[]}", OPERATIONS_SIZE_MESSAGE),
				Arguments.of("operations 21건", "{\"operations\":[" + String.join(",",
						java.util.Collections.nCopies(21, "{\"type\":\"REMOVE\",\"itemId\":101}")) + "]}",
						OPERATIONS_SIZE_MESSAGE),
				Arguments.of("type 누락", "{\"operations\":[{\"itemId\":102}]}", null),
				Arguments.of("type 이 허용값 밖(MOVE)", "{\"operations\":[{\"type\":\"MOVE\",\"itemId\":102}]}", null),
				Arguments.of("본문 없음(빈 객체가 아닌 빈 문자열)", "", null),
				Arguments.of("깨진 JSON", "{\"operations\":[", null),
				Arguments.of("itemId=0", "{\"operations\":[{\"type\":\"REMOVE\",\"itemId\":0}]}", null),
				Arguments.of("itemId=-1", "{\"operations\":[{\"type\":\"REMOVE\",\"itemId\":-1}]}", null),
				Arguments.of("replace.placeRefId=0", "{\"operations\":[{\"type\":\"REPLACE\",\"itemId\":102,"
						+ "\"replace\":{\"placeType\":\"LOCAL_POI\",\"placeRefId\":0}}]}", null),
				Arguments.of("replace.placeRefId 없음", "{\"operations\":[{\"type\":\"REPLACE\",\"itemId\":102,"
						+ "\"replace\":{\"placeType\":\"LOCAL_POI\"}}]}", null),
				Arguments.of("replace.placeType 없음", "{\"operations\":[{\"type\":\"REPLACE\",\"itemId\":102,"
						+ "\"replace\":{\"placeRefId\":900005}}]}", null),
				Arguments.of("add.afterSeqNo 없음", "{\"operations\":[{\"type\":\"ADD\","
						+ "\"add\":{\"placeType\":\"LOCAL_POI\",\"placeRefId\":900004}}]}", null),
				Arguments.of("add.afterSeqNo 음수", "{\"operations\":[{\"type\":\"ADD\","
						+ "\"add\":{\"placeType\":\"LOCAL_POI\",\"placeRefId\":900004,\"afterSeqNo\":-1}}]}", null),
				Arguments.of("add.placeRefId 없음", "{\"operations\":[{\"type\":\"ADD\","
						+ "\"add\":{\"placeType\":\"LOCAL_POI\",\"afterSeqNo\":1}}]}", null),
				Arguments.of("orderedItemIds 빈 목록", "{\"operations\":[{\"type\":\"REORDER\","
						+ "\"reorder\":{\"orderedItemIds\":[]}}]}", null),
				Arguments.of("orderedItemIds 에 null 원소", "{\"operations\":[{\"type\":\"REORDER\","
						+ "\"reorder\":{\"orderedItemIds\":[null,102]}}]}", null),
				Arguments.of("orderedItemIds 에 0", "{\"operations\":[{\"type\":\"REORDER\","
						+ "\"reorder\":{\"orderedItemIds\":[101,0]}}]}", null),
				Arguments.of("operations 에 null 원소", "{\"operations\":[null]}", null));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("invalidBodies")
	@DisplayName("AC-ED-V2·V4·V5 잘못된 본문은 400 INVALID_REQUEST 이고 오케스트레이터를 호출하지 않는다(preview·apply 모두)")
	void invalidBodiesAreRejectedBeforeDelegation(String label, String body, String expectedMessage)
			throws Exception {
		for (String path : List.of("/edit/preview", "/edit/apply")) {
			MvcResult result = postJson(path, body);

			JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
			assertThat(error.get("message").stringValue()).isNotBlank();
			if (expectedMessage != null) {
				assertThat(error.get("message").stringValue()).isEqualTo(expectedMessage);
			}
		}
		verifyNoInteractions(orchestrator, editService);
	}

	@Test
	@DisplayName("AC-ED-V2 필수 필드 누락의 Bean Validation 메시지는 '{필드}: 필수 입력입니다.' 형식이다")
	void missingFieldMessagesNameTheField() throws Exception {
		JsonNode addWithoutAfter = ApiJson.error(postJson("/edit/preview", "{\"operations\":[{\"type\":\"ADD\","
				+ "\"add\":{\"placeType\":\"LOCAL_POI\",\"placeRefId\":900004}}]}"), ErrorCode.INVALID_REQUEST);
		JsonNode emptyReorder = ApiJson.error(postJson("/edit/preview", "{\"operations\":[{\"type\":\"REORDER\","
				+ "\"reorder\":{\"orderedItemIds\":[]}}]}"), ErrorCode.INVALID_REQUEST);

		assertThat(addWithoutAfter.get("message").stringValue()).contains("add.afterSeqNo: 필수 입력입니다.");
		assertThat(emptyReorder.get("message").stringValue()).contains("reorder.orderedItemIds: 필수 입력입니다.");
	}

	@Test
	@DisplayName("AC-ED-V5 서비스(오케스트레이터)가 중복 orderedItemIds 를 INVALID_REQUEST 로 거절하면 메시지가 그대로 400 이 된다")
	void duplicateOrderedItemIdsMessagePassesThrough() throws Exception {
		given(orchestrator.previewEdit(any(), any())).willThrow(new BusinessException(ErrorCode.INVALID_REQUEST,
				"orderedItemIds 에 중복된 itemId 가 있습니다."));

		MvcResult result = postJson("/edit/preview", "{\"operations\":[{\"type\":\"REORDER\","
				+ "\"reorder\":{\"orderedItemIds\":[101,101]}}]}");

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isEqualTo("orderedItemIds 에 중복된 itemId 가 있습니다.");
	}

	// ---- W4: 경로 형식 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-ED-W4 journeyId 가 UUID 형식이 아니면 400 INVALID_REQUEST(404·500 아님)이고 서비스 호출 0 이다")
	void badJourneyIdIsBadRequest(Endpoint endpoint) throws Exception {
		MvcResult result = send(endpoint.requestWithBadJourneyId(), TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
		verifyNoServiceCalls();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(value = Endpoint.class, names = {"CANDIDATES", "COMPLETE", "UNCOMPLETE"})
	@DisplayName("AC-ED-W4 itemId 가 숫자가 아니면 400 INVALID_REQUEST 이고 서비스 호출 0 이다")
	void badItemIdIsBadRequest(Endpoint endpoint) throws Exception {
		String path = switch (endpoint) {
			case CANDIDATES -> BASE_URL + "/items/abc/candidates";
			case COMPLETE -> BASE_URL + "/items/abc/complete";
			default -> BASE_URL + "/items/abc/uncomplete";
		};
		MockHttpServletRequestBuilder request = endpoint == Endpoint.CANDIDATES ? get(path) : patch(path);

		MvcResult result = send(request, TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
		verifyNoServiceCalls();
	}

	// ---- W7: 비즈니스 예외 매핑 ----

	static Stream<Arguments> businessFailures() {
		String closed = "종료된 여행은 수정할 수 없습니다.";
		String conflict = "다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.";
		Stream<Arguments> edits = Stream.of(Endpoint.PREVIEW, Endpoint.APPLY).flatMap(endpoint -> Stream.of(
				Arguments.of(endpoint, ErrorCode.JOURNEY_NOT_FOUND, null, "/responses/404/journey"),
				Arguments.of(endpoint, ErrorCode.JOURNEY_ITEM_NOT_FOUND, null, "/responses/404/item"),
				Arguments.of(endpoint, ErrorCode.PLACE_NOT_FOUND, null, "/responses/404/place"),
				Arguments.of(endpoint, ErrorCode.FORBIDDEN, null, "/responses/403"),
				Arguments.of(endpoint, ErrorCode.INVALID_STATUS_TRANSITION, closed, "/responses/409/closedJourney"),
				Arguments.of(endpoint, ErrorCode.INVALID_REQUEST, "완료한 항목은 삭제·교체·순서 변경할 수 없습니다.",
						"/responses/400/completedItem"),
				Arguments.of(endpoint, ErrorCode.INVALID_REQUEST, "완료한 항목보다 앞선 구간은 변경할 수 없습니다.",
						"/responses/400/beforeCompleted"),
				Arguments.of(endpoint, ErrorCode.INVALID_REQUEST, "이미 일정에 있는 장소입니다.",
						"/responses/400/duplicatePlace"),
				Arguments.of(endpoint, ErrorCode.INVALID_REQUEST, "일정에는 최소 1곳의 장소가 있어야 합니다.",
						"/responses/400/emptyResult"),
				Arguments.of(endpoint, ErrorCode.ROUTE_CALL_FAILED, null, "/responses/502")));
		Stream<Arguments> concurrent = Stream.of(
				Arguments.of(Endpoint.APPLY, ErrorCode.INVALID_STATUS_TRANSITION, conflict,
						"/responses/409/concurrentEdit"));
		Stream<Arguments> items = Stream.of(Endpoint.CANDIDATES, Endpoint.COMPLETE, Endpoint.UNCOMPLETE,
				Endpoint.LIVE).flatMap(endpoint -> Stream.of(
				Arguments.of(endpoint, ErrorCode.JOURNEY_NOT_FOUND, null,
						endpoint == Endpoint.LIVE ? "/responses/404" : "/responses/404/journey"),
				Arguments.of(endpoint, ErrorCode.FORBIDDEN, null, "/responses/403")));
		Stream<Arguments> itemNotFound = Stream.of(Endpoint.CANDIDATES, Endpoint.COMPLETE, Endpoint.UNCOMPLETE)
				.map(endpoint -> Arguments.of(endpoint, ErrorCode.JOURNEY_ITEM_NOT_FOUND, null,
						"/responses/404/item"));
		Stream<Arguments> closedItems = Stream.of(Endpoint.COMPLETE, Endpoint.UNCOMPLETE)
				.map(endpoint -> Arguments.of(endpoint, ErrorCode.INVALID_STATUS_TRANSITION, closed,
						"/responses/409/closedJourney"));
		return Stream.of(edits, concurrent, items, itemNotFound, closedItems).flatMap(stream -> stream);
	}

	@ParameterizedTest(name = "[{index}] {0} {1} {3}")
	@MethodSource("businessFailures")
	@DisplayName("AC-ED-W7·F3 서비스가 BusinessException 을 던지면 404/403/409/400/502 로 변환하고 계약 오류 예시와 code·message 가 같다")
	void mapsBusinessExceptions(Endpoint endpoint, ErrorCode code, String message, String pointer) throws Exception {
		stubFailure(endpoint, message == null ? new BusinessException(code) : new BusinessException(code, message));

		MvcResult result = send(endpoint.request(), TOKEN);

		ContractAssertions.assertContractError(result, code, endpoint.contract(), pointer);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-ED-W7·W8 IllegalStateException → 500 INTERNAL_ERROR 기본 메시지, 내부 사유·스택트레이스를 노출하지 않는다")
	void mapsUnexpectedExceptionTo500(Endpoint endpoint) throws Exception {
		stubFailure(endpoint, new IllegalStateException("내부-사유-9f2a TravelTimeMatrix 35.847"));

		MvcResult result = send(endpoint.request(), TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		ContractAssertions.assertNoLeak(result, TOKEN, "내부-사유-9f2a", "TravelTimeMatrix", "35.847");
	}

	// ---- W8: 비노출 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-ED-W8 403 응답 본문에 토큰·다른 사용자 id·스택트레이스가 없고 data=null 이다")
	void forbiddenBodyDoesNotLeak(Endpoint endpoint) throws Exception {
		stubFailure(endpoint, new BusinessException(ErrorCode.FORBIDDEN));

		MvcResult result = send(endpoint.request(), TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		ContractAssertions.assertNoLeak(result, TOKEN, "user-b", "user-a");
	}

	// ---- W1: 401 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Endpoint.class)
	@DisplayName("AC-ED-W1·F3 토큰 없음 → 401 UNAUTHORIZED, WWW-Authenticate: Bearer, 계약 401 과 같고 서비스 상호작용 0")
	void withoutTokenIsUnauthorized(Endpoint endpoint) throws Exception {
		MvcResult result = send(endpoint.request(), null);

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, endpoint.contract(), "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoServiceCalls();
	}

	static Stream<Arguments> endpointsWithBadTokens() {
		return Arrays.stream(Endpoint.values()).flatMap(endpoint -> JwtTestSupport.expiredAndInvalidTokens()
				.map(tokenCase -> Arguments.of(endpoint, tokenCase.get()[0], tokenCase.get()[1])));
	}

	@ParameterizedTest(name = "[{index}] {0} / {1}")
	@MethodSource("endpointsWithBadTokens")
	@DisplayName("AC-ED-W1 만료·위조 토큰 → 6개 엔드포인트 모두 401 UNAUTHORIZED 이고 서비스 상호작용 0")
	void badTokensAreUnauthorized(Endpoint endpoint, String description, String token) throws Exception {
		MvcResult result = send(endpoint.request(), token);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoServiceCalls();
	}

	@Test
	@DisplayName("AC-ED-W1 401 이 본문 검증(400)·경로 형식(400)보다 먼저다")
	void unauthorizedTakesPrecedenceOverValidation() throws Exception {
		MvcResult emptyBody = send(post(BASE_URL + "/edit/preview").contentType(MediaType.APPLICATION_JSON)
				.content("{}"), null);
		MvcResult badPath = send(get("/api/v1/journeys/abc/live"), null);

		ApiJson.errorWithDefaultMessage(emptyBody, ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(badPath, ErrorCode.UNAUTHORIZED);
		verifyNoServiceCalls();
	}

	// ---- M6: PATCH 본문 무시 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(value = Endpoint.class, names = {"COMPLETE", "UNCOMPLETE"})
	@DisplayName("AC-ED-M6 PATCH 는 본문이 없어도, 임의 본문(깨진 JSON 포함)이 있어도 읽지 않고 200 이다")
	void patchIgnoresBody(Endpoint endpoint) throws Exception {
		stubExample(endpoint, contractNode(endpoint.contract(), "/responses/200/data"));
		String action = endpoint == Endpoint.COMPLETE ? "complete" : "uncomplete";
		String path = BASE_URL + "/items/" + ITEM_ID + "/" + action;

		ApiJson.successData(send(patch(path), TOKEN), 200);
		ApiJson.successData(send(patch(path).contentType(MediaType.APPLICATION_JSON).content("{\"completed\":false}"),
				TOKEN), 200);
		ApiJson.successData(send(patch(path).contentType(MediaType.APPLICATION_JSON).content("{깨진"), TOKEN), 200);

		if (endpoint == Endpoint.COMPLETE) {
			verify(editService, times(3)).complete(JOURNEY_ID, ITEM_ID);
		}
		else {
			verify(editService, times(3)).uncomplete(JOURNEY_ID, ITEM_ID);
		}
	}

	@Test
	@DisplayName("AC-ED-W7 메서드·경로: edit/preview 에 GET, items/{id}/complete 에 POST 는 405 이고 서비스는 호출되지 않는다")
	void wrongMethodIsRejected() throws Exception {
		MvcResult getPreview = send(get(BASE_URL + "/edit/preview"), TOKEN);
		MvcResult postComplete = send(post(BASE_URL + "/items/" + ITEM_ID + "/complete"), TOKEN);

		assertThat(getPreview.getResponse().getStatus()).isEqualTo(405);
		assertThat(postComplete.getResponse().getStatus()).isEqualTo(405);
		verify(orchestrator, never()).previewEdit(any(), any());
		verifyNoInteractions(editService);
	}
}
