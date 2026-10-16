package com.npjourney.journey.controller;

import static com.npjourney.journey.integration.EditFixtures.JOURNEY_ID;
import static com.npjourney.journey.integration.EditFixtures.OWNER_ID;
import static com.npjourney.journey.integration.EditFixtures.SESSION_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.edit.EditPlanner;
import com.npjourney.journey.edit.JourneyEditOrchestrator;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.replan.ReplanContext;
import com.npjourney.journey.replan.ReplanFixtures;
import com.npjourney.journey.replan.ReplanOrchestrator;
import com.npjourney.journey.replan.ReplanPlan;
import com.npjourney.journey.replan.ReplanPlanner;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.pipeline.port.WeatherClient;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.service.UserProfileService;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * EDT-05·06 의 컨트롤러 → 실제 JourneyEditOrchestrator → 실제 ReplanOrchestrator 흐름(AC-RP-V2·V3·V8, W7). 계산
 * (ReplanPlanner)과 서비스·세션·프로필·LLM 포트는 mock 이다. 교차 필드 검증이 서비스 호출 0 인 채 400 인지, 검증이 조회보다
 * 먼저인지, 코드 없이 텍스트만 보내면 해석 1회인지를 HTTP 계층에서 확인한다.
 */
@WebMvcTest(JourneyEditController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, JourneyEditOrchestrator.class, ReplanOrchestrator.class})
@DisplayName("재계획 컨트롤러 흐름 (실제 오케스트레이터 2개, 서비스·계산·포트 mock)")
class JourneyEditControllerReplanFlowWebMvcTest {

	private static final String TOKEN = JwtTestSupport.validToken(OWNER_ID, true);
	private static final String TIME = "\"2026-10-17T11:10:00+09:00\"";

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	JourneyEditService editService;
	@MockitoBean
	JourneyService journeyService;
	@MockitoBean
	EditPlanner editPlanner;
	@MockitoBean
	SessionConditionService sessionService;
	@MockitoBean
	CandidateSearch candidateSearch;
	@MockitoBean
	WeatherClient weatherClient;
	@MockitoBean
	Clock clock;
	@MockitoBean
	UserProfileService profileService;
	@MockitoBean
	ConditionExtraction conditionExtraction;
	@MockitoBean
	CurrentUserProvider currentUserProvider;
	@MockitoBean
	ReplanPlanner replanPlanner;

	enum Api {
		PROPOSE("/replan"), CONFIRM("/replan/confirm");

		private final String path;

		Api(String path) {
			this.path = path;
		}

		String url() {
			return "/api/v1/journeys/" + JOURNEY_ID + path;
		}
	}

	private EditScenario scenario;
	private ReplanPlan plan;

	@BeforeEach
	void setUp() {
		scenario = EditFixtures.scenario().completed(1, 2).build();
		JourneyResponseDto journey = scenario.response();
		EditCommit commit = new EditCommit(scenario.base().fingerprint(), EditType.REPLAN, List.of(), 5, false, 6,
				true, 2, List.of(), List.of(ReplanReason.DELAY), null, null);
		plan = new ReplanPlan(journey.items(), journey.items(), journey.timing(), journey.timing(),
				List.of(ReplanReason.DELAY), ReplanFixtures.TEXT_DELAY, commit);
		given(currentUserProvider.require()).willReturn(new CurrentUser(OWNER_ID, false));
		given(editService.loadEditable(JOURNEY_ID)).willReturn(scenario.base());
		given(sessionService.getOwnedSession(SESSION_ID)).willReturn(ReplanFixtures.session());
		given(profileService.get(OWNER_ID)).willReturn(UserProfileResponseDto.empty());
		given(replanPlanner.plan(any(ReplanContext.class))).willReturn(plan);
		given(editService.commit(any(), any(EditCommit.class))).willReturn(journey);
	}

	private MvcResult send(Api api, String json) throws Exception {
		return mockMvc.perform(post(api.url()).header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(TOKEN))
				.contentType(MediaType.APPLICATION_JSON).content(json)).andReturn();
	}

	private static String body(String codes, String text) {
		StringBuilder json = new StringBuilder("{");
		if (codes != null) {
			json.append("\"reasonCodes\":").append(codes).append(',');
		}
		if (text != null) {
			json.append("\"reasonText\":").append(text).append(',');
		}
		return json.append("\"currentTime\":").append(TIME).append(",\"currentLat\":35.5,\"currentLng\":126.885}")
				.toString();
	}

	private void verifyNothingUsed() {
		verifyNoInteractions(editService, sessionService, profileService, conditionExtraction, replanPlanner,
				candidateSearch);
	}

	// ---- V2·V3 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V2 코드·텍스트가 둘 다 없으면 400 'reasonCodes 또는 reasonText 중 하나 이상이 필요합니다.' 이고 서비스·계산·LLM 호출 0 이다")
	void noReasonIsRejectedWithoutAnyCall(Api api) throws Exception {
		for (String json : List.of(body(null, null), body("[]", null), body(null, "\"\""), body("[]", "\"   \""))) {
			JsonNode error = ApiJson.error(send(api, json), ErrorCode.INVALID_REQUEST);

			assertThat(error.get("message").stringValue()).isEqualTo(ReplanFixtures.MSG_NO_REASON);
		}
		verifyNothingUsed();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V3 UNAVAILABLE 은 단독이든 다른 코드와 섞이든 400 'UNAVAILABLE 사유는 아직 지원하지 않습니다.' 이고 호출 0 이다")
	void unavailableIsRejectedWithoutAnyCall(Api api) throws Exception {
		for (String codes : List.of("[\"UNAVAILABLE\"]", "[\"REDUCE_WALK\",\"UNAVAILABLE\"]")) {
			JsonNode error = ApiJson.error(send(api, body(codes, null)), ErrorCode.INVALID_REQUEST);

			assertThat(error.get("message").stringValue()).isEqualTo(ReplanFixtures.MSG_UNAVAILABLE);
		}
		verifyNothingUsed();
	}

	// ---- V8 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V8 잘못된 본문 + 없는 Journey·남의 Journey 는 404·403 이 아니라 400 이다(검증이 조회보다 먼저)")
	void validationPrecedesLookup(Api api) throws Exception {
		doThrow(new BusinessException(ErrorCode.JOURNEY_NOT_FOUND)).when(editService).loadEditable(JOURNEY_ID);
		ApiJson.error(send(api, body(null, null)), ErrorCode.INVALID_REQUEST);

		doThrow(new BusinessException(ErrorCode.FORBIDDEN)).when(editService).loadEditable(JOURNEY_ID);
		ApiJson.error(send(api, body(null, null)), ErrorCode.INVALID_REQUEST);

		verify(editService, never()).loadEditable(any());
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Api.class)
	@DisplayName("AC-RP-V8·W3 없는 Journey + 올바른 본문 → 404 JOURNEY_NOT_FOUND, 남의 Journey → 403, 종료된 Journey → 409 이고 계산·LLM 은 호출되지 않는다")
	void lookupFailuresMapToStatusCodes(Api api) throws Exception {
		doThrow(new BusinessException(ErrorCode.JOURNEY_NOT_FOUND)).when(editService).loadEditable(JOURNEY_ID);
		ApiJson.error(send(api, body("[\"DELAY\"]", null)), ErrorCode.JOURNEY_NOT_FOUND);

		doThrow(new BusinessException(ErrorCode.FORBIDDEN)).when(editService).loadEditable(JOURNEY_ID);
		ApiJson.error(send(api, body("[\"DELAY\"]", null)), ErrorCode.FORBIDDEN);

		doThrow(new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION, "종료된 여행은 수정할 수 없습니다.")).when(editService).loadEditable(JOURNEY_ID);
		ApiJson.error(send(api, body("[\"DELAY\"]", null)), ErrorCode.INVALID_STATUS_TRANSITION);

		verifyNoInteractions(replanPlanner, conditionExtraction, candidateSearch);
	}

	// ---- 성공 흐름 ----

	@Test
	@DisplayName("AC-RP-P2·P7 EDT-05: 코드가 있으면 interpretReplan 0회로 200, 응답 reasonCodes·reasonText 는 계산 결과이고 저장(commit)은 없다")
	void proposeWithCodes() throws Exception {
		JsonNode data = ApiJson.successData(send(Api.PROPOSE, body("[\"DELAY\"]", null)), 200);

		assertThat(data.get("reasonCodes").get(0).stringValue()).isEqualTo("DELAY");
		assertThat(data.get("reasonText").stringValue()).isEqualTo(ReplanFixtures.TEXT_DELAY);
		verify(conditionExtraction, never()).interpretReplan(any());
		verify(editService, never()).commit(any(), any());
		verify(replanPlanner, times(1)).plan(any(ReplanContext.class));
	}

	@Test
	@DisplayName("AC-RP-P2 EDT-05: 코드 없이 텍스트만 보내면 interpretReplan 정확히 1회, 해석된 코드가 계산 컨텍스트로 간다")
	void proposeWithTextOnlyInterpretsOnce() throws Exception {
		given(conditionExtraction.interpretReplan("다리가 아파서 쉬고 싶어요")).willReturn(List.of(ReplanReason.ADD_REST));

		ApiJson.successData(send(Api.PROPOSE, body(null, "\"다리가 아파서 쉬고 싶어요\"")), 200);

		verify(conditionExtraction, times(1)).interpretReplan("다리가 아파서 쉬고 싶어요");
		ArgumentCaptor<ReplanContext> captor = ArgumentCaptor.forClass(ReplanContext.class);
		verify(replanPlanner).plan(captor.capture());
		assertThat(captor.getValue().codes()).containsExactly(ReplanReason.ADD_REST);
	}

	@Test
	@DisplayName("AC-RP-A1 EDT-06: 같은 계산 결과의 commit 을 JourneyEditService.commit 에 1회 넘기고 200 JourneyResponseDto 17키를 돌려준다")
	void confirmCommitsPlan() throws Exception {
		JsonNode data = ApiJson.successData(send(Api.CONFIRM, body("[\"DELAY\"]", null)), 200);

		assertThat(ApiJson.keys(data)).hasSize(17);
		verify(editService, times(1)).commit(JOURNEY_ID, plan.commit());
	}

	@Test
	@DisplayName("AC-RP-A5 EDT-06: commit 의 EDIT_CONFLICT 는 409 로 변환된다(메시지는 기본 메시지)")
	void editConflictMapsTo409() throws Exception {
		doThrow(new BusinessException(ErrorCode.EDIT_CONFLICT)).when(editService).commit(any(), any(EditCommit.class));

		MvcResult result = send(Api.CONFIRM, body("[\"DELAY\"]", null));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.EDIT_CONFLICT);
	}

	@Test
	@DisplayName("AC-RP-P8 LLM_CALL_FAILED 는 502 이고 계산(후보 검색·이동시간)과 저장은 호출되지 않는다")
	void llmFailureIsBadGateway() throws Exception {
		given(conditionExtraction.interpretReplan(any())).willThrow(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		MvcResult result = send(Api.PROPOSE, body(null, "\"쉬고 싶어요\""));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.LLM_CALL_FAILED);
		verify(replanPlanner, never()).plan(any());
		verify(editService, never()).commit(any(), any());
	}

	@Test
	@DisplayName("AC-RP-V8 확정도 같은 본문 검증을 거쳐 형식 오류(위도 범위)는 400 이고 Journey 를 읽지 않는다")
	void confirmValidatesBodyBeforeLoading() throws Exception {
		MvcResult result = send(Api.CONFIRM, "{\"reasonCodes\":[\"DELAY\"],\"currentTime\":" + TIME
				+ ",\"currentLat\":95,\"currentLng\":127.0}");

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isEqualTo("currentLat: 위도는 -90 이상 90 이하여야 합니다.");
		verify(editService, never()).loadEditable(any());
	}
}
