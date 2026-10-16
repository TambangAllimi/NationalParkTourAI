package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.controller.JourneyEditController;
import com.npjourney.journey.edit.JourneyEditOrchestrator;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.InsertedJourney;
import com.npjourney.journey.replan.ReplanOrchestrator;
import com.npjourney.journey.replan.ReplanPlanner;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.session.support.ContractAssertions;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 재계획 두 엔드포인트의 보안·웹(통합, AC-RP-W1~W6·W8, A10, D8). 실제 SecurityConfig·JWT 로 검증하고 쓰기 API 는 거절 시
 * DB 가 그대로임을 확인한다.
 */
@DisplayName("재계획 보안 (통합: 실제 Security·JWT, Testcontainers PostgreSQL)")
class ReplanSecurityIntegrationTest extends ReplanIntegrationSupport {

	private static final String TEXT = "발이 아파서 좀 쉬고 싶어요-재계획-비밀";

	@Autowired
	private ApplicationContext context;

	enum Api {
		PROPOSE, CONFIRM
	}

	private MvcResult call(Api api, String tokenOrNull, String journeyId, String body) throws Exception {
		return api == Api.PROPOSE ? callPropose(tokenOrNull, journeyId, body) : callConfirm(tokenOrNull, journeyId, body);
	}

	private static String validBody() {
		return Req.of(ReplanReason.DELAY).at("09:00").json();
	}

	private static String textBody() {
		return Req.textOnly(TEXT).at("09:00").json();
	}

	// ---- W1 ----

	@Test
	@DisplayName("AC-RP-W1 토큰 없음·만료·위조 토큰 → 두 API 모두 401 UNAUTHORIZED 이고 WWW-Authenticate: Bearer 이며 DB 와 포트는 그대로다")
	void unauthenticatedRequestsAreRejected() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		String before = stateOf(editCase.id());

		for (Api api : Api.values()) {
			MvcResult noToken = call(api, null, editCase.id(), textBody());
			ApiJson.errorWithDefaultMessage(noToken, ErrorCode.UNAUTHORIZED);
			assertThat(noToken.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).as(api.name())
					.startsWith("Bearer");
			JwtTestSupport.expiredAndInvalidTokens().forEach(tokenCase -> {
				try {
					MvcResult result = call(api, (String) tokenCase.get()[1], editCase.id(), textBody());
					ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
				}
				catch (Exception e) {
					throw new IllegalStateException(e);
				}
			});
		}

		assertThat(stateOf(editCase.id())).isEqualTo(before);
		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-RP-W1 401 이 본문 검증(400)·경로 형식(400)보다 먼저다")
	void unauthorizedBeatsValidation() throws Exception {
		for (Api api : Api.values()) {
			MvcResult emptyBody = call(api, null, UUID.randomUUID().toString(), "{}");
			MvcResult badPath = call(api, null, "abc", validBody());

			ApiJson.errorWithDefaultMessage(emptyBody, ErrorCode.UNAUTHORIZED);
			ApiJson.errorWithDefaultMessage(badPath, ErrorCode.UNAUTHORIZED);
		}
	}

	// ---- W2 ----

	@Test
	@DisplayName("AC-RP-W2 남의 Journey 는 두 API 모두 403 FORBIDDEN·data=null 이고 본문에 소유자 userId·토큰·title·장소명이 없으며 확정은 DB 불변·LLM 0회다")
	void otherUsersJourneyIsForbidden() throws Exception {
		EditCase victim = newFullCase();
		EditCase attacker = newFullCase();
		usePool(richPool());
		String before = stateOf(victim.id());

		for (Api api : Api.values()) {
			MvcResult result = call(api, attacker.token(), victim.id(), textBody());

			ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
			assertThat(ApiJson.body(result).get("data").isNull()).isTrue();
			ContractAssertions.assertNoLeak(result, victim.owner().userId(), victim.token(), attacker.token(),
					"내장산 국립공원 당일여행", spot(3).name(), spot(1).name(), victim.sessionId());
		}

		assertThat(stateOf(victim.id())).isEqualTo(before);
		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-RP-A10 journey.user_id 가 NULL 이면 누구에게나 두 API 모두 403 이고 DB 는 그대로다")
	void ownerlessJourneyIsForbidden() throws Exception {
		Caller someone = newGuest();
		EditScenario orphan = EditFixtures.scenario().owner(null).session(null).build();
		InsertedJourney inserted = orphan.insertInto(fixtures);
		String before = stateOf(inserted.id());

		for (Api api : Api.values()) {
			ApiJson.errorWithDefaultMessage(call(api, someone.token(), inserted.id(), validBody()), ErrorCode.FORBIDDEN);
		}

		assertThat(stateOf(inserted.id())).isEqualTo(before);
		assertNoPortCalls();
	}

	// ---- W3 ----

	@Test
	@DisplayName("AC-RP-W3 없는 Journey UUID 는 두 API 모두 404 JOURNEY_NOT_FOUND 다")
	void missingJourneyIsNotFound() throws Exception {
		Caller caller = newGuest();
		String missing = UUID.randomUUID().toString();

		for (Api api : Api.values()) {
			ApiJson.errorWithDefaultMessage(call(api, caller.token(), missing, validBody()),
					ErrorCode.JOURNEY_NOT_FOUND);
		}
		assertNoPortCalls();
	}

	// ---- W4 ----

	@Test
	@DisplayName("AC-RP-W4 경로의 journeyId 가 UUID 형식이 아니면 두 API 모두 400 INVALID_REQUEST 이다(404·500 아님)")
	void malformedJourneyIdIsBadRequest() throws Exception {
		Caller caller = newGuest();

		for (Api api : Api.values()) {
			ApiJson.error(call(api, caller.token(), "abc", validBody()), ErrorCode.INVALID_REQUEST);
		}
		assertNoPortCalls();
	}

	// ---- W5 ----

	@Test
	@DisplayName("AC-RP-W5 B 토큰 + X-User-Id: A 로 A 의 Journey 를 부르면 403, 토큰 없이 헤더만 보내면 401 이다")
	void userIdHeaderIsIgnored() throws Exception {
		EditCase victim = newFullCase();
		EditCase attacker = newFullCase();
		String before = stateOf(victim.id());

		for (String suffix : List.of("/replan", "/replan/confirm")) {
			String url = JOURNEYS_URL + "/" + victim.id() + suffix;
			MvcResult spoofed = mockMvc.perform(withToken(post(url), attacker.token())
					.header("X-User-Id", victim.owner().userId()).contentType(MediaType.APPLICATION_JSON)
					.content(validBody())).andReturn();
			MvcResult headerOnly = mockMvc.perform(MockMvcRequestBuilders.post(url)
					.header("X-User-Id", victim.owner().userId()).contentType(MediaType.APPLICATION_JSON)
					.content(validBody())).andReturn();

			ApiJson.errorWithDefaultMessage(spoofed, ErrorCode.FORBIDDEN);
			ApiJson.errorWithDefaultMessage(headerOnly, ErrorCode.UNAUTHORIZED);
		}
		assertThat(stateOf(victim.id())).isEqualTo(before);
	}

	// ---- W6 ----

	@Test
	@DisplayName("AC-RP-W6 게스트가 만든 Journey 를 AUTH-01 승격 후 새 토큰으로 제안·확정하면 모두 200 이다")
	void upgradeKeepsAccess() throws Exception {
		EditCase guest = newFullCase();
		usePool(richPool());
		Caller member = upgrade(guest.owner());

		assertThat(member.userId()).isEqualTo(guest.owner().userId());
		assertThat(callPropose(member.token(), guest.id(), validBody()).getResponse().getStatus()).isEqualTo(200);
		assertThat(callConfirm(member.token(), guest.id(), validBody()).getResponse().getStatus()).isEqualTo(200);
	}

	// ---- W8 ----

	@Test
	@DisplayName("AC-RP-W8 성공·실패 응답 본문에 토큰·다른 사용자 userId·스택트레이스가 없고, 현재 위치·reasonText 는 로그와 event_log·스냅샷에 남지 않는다(reason_text 컬럼만 원문)")
	void responsesLogsAndStoredRowsDoNotLeak() throws Exception {
		EditCase editCase = newFrozenCase();
		EditCase stranger = newFullCase();
		usePool(poolWithFrozenPlaces());
		conditionExtraction.script().respondWith(ReplanReason.ADD_REST);
		List<String> forbidden = Arrays.asList(editCase.token(), stranger.owner().userId());
		List<String> inputSecrets = List.of("35.8123", "127.1456", TEXT);
		List<String> identifiers = List.of(editCase.owner().userId(), editCase.sessionId());

		List<ILoggingEvent> journeyEvents = new ArrayList<>();
		try (LogCapture logs = LogCapture.root()) {
			MvcResult proposed = callPropose(editCase.token(), editCase.id(), Req.textOnly(TEXT).at("11:10").json());
			assertThat(proposed.getResponse().getStatus()).isEqualTo(200);
			ContractAssertions.assertNoLeak(proposed, forbidden.toArray(String[]::new));
			MvcResult confirmedResult = callConfirm(editCase.token(), editCase.id(),
					Req.ofNames("ADD_REST").withText(TEXT).at("11:10").json());
			assertThat(confirmedResult.getResponse().getStatus()).isEqualTo(200);
			ContractAssertions.assertNoLeak(confirmedResult, forbidden.toArray(String[]::new));
			travelTimeService.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));
			MvcResult routeFailure = callPropose(editCase.token(), editCase.id(), Req.of(ReplanReason.DELAY).json());
			ContractAssertions.assertNoLeak(routeFailure, "35.8123", "127.1456");
			travelTimeService.reset();
			for (Api api : Api.values()) {
				ContractAssertions.assertNoLeak(call(api, stranger.token(), editCase.id(), textBody()),
						forbidden.toArray(String[]::new));
				ContractAssertions.assertNoLeak(call(api, editCase.token(), UUID.randomUUID().toString(), textBody()),
						forbidden.toArray(String[]::new));
			}
			for (ILoggingEvent event : logs.events()) {
				if (event.getLoggerName().startsWith("com.npjourney.journey")) {
					journeyEvents.add(event);
				}
			}
			assertThat(logs.events()).as("재계획 INFO 로그가 한 줄 이상")
					.anyMatch(event -> event.getLoggerName().contains("replan") && event.getLevel() == Level.INFO);
		}

		for (ILoggingEvent event : journeyEvents) {
			String text = event.getFormattedMessage()
					+ (event.getThrowableProxy() == null ? "" : " " + event.getThrowableProxy().getMessage());
			for (String secret : inputSecrets) {
				assertThat(text).as("로그 한 줄(%s)", event.getLoggerName()).doesNotContain(secret);
			}
			if (event.getLoggerName().contains(".replan.")) {
				for (String identifier : identifiers) {
					assertThat(text).as("재계획 로그 한 줄(%s)", event.getLoggerName()).doesNotContain(identifier);
				}
			}
		}
		EditLogRow log = editLogs(editCase.id()).get(0);
		assertThat(log.reasonText()).isEqualTo(TEXT);
		assertThat(log.before().toString()).doesNotContain("35.8123").doesNotContain("127.1456").doesNotContain(TEXT);
		assertThat(log.after().toString()).doesNotContain("35.8123").doesNotContain("127.1456").doesNotContain(TEXT);
		for (EventRow row : eventRows(editCase.id(), "journey_item_removed")) {
			assertThat(row.payload().toString()).doesNotContain("35.8123").doesNotContain(TEXT);
		}
		Integer leaking = jdbc.queryForObject("""
				select count(*) from event_log
				where user_id = ? and (payload::text like ? or payload::text like ? or payload::text like ?)
				""", Integer.class, editCase.owner().userId(), "%35.8123%", "%127.1456%", "%" + TEXT + "%");
		assertThat(leaking).isZero();
	}

	// ---- D8 ----

	@Test
	@DisplayName("AC-RP-D8 fake 컨텍스트에 ReplanOrchestrator·ReplanPlanner 빈이 각 1개이고 JourneyEditController·JourneyEditOrchestrator·JourneyEditService·JourneyEngine·Clock 빈은 1개다")
	void contextHasSingleBeans() {
		assertThat(context.getBeansOfType(ReplanOrchestrator.class)).hasSize(1);
		assertThat(context.getBeansOfType(ReplanPlanner.class)).hasSize(1);
		assertThat(context.getBeansOfType(JourneyEditController.class)).hasSize(1);
		assertThat(context.getBeansOfType(JourneyEditOrchestrator.class)).hasSize(1);
		assertThat(context.getBeansOfType(JourneyEditService.class)).hasSize(1);
		assertThat(context.getBeansOfType(JourneyEngine.class)).hasSize(1);
		assertThat(context.getBeansOfType(Clock.class)).hasSize(1);
	}

	@Test
	@DisplayName("AC-RP-D8 재계획 로직은 WeatherClient·Clock 에 의존하지 않는다: ReplanOrchestrator·ReplanPlanner 의 생성자 인자에 없다")
	void replanBeansDoNotDependOnWeatherOrClock() {
		for (Class<?> type : List.of(ReplanOrchestrator.class, ReplanPlanner.class)) {
			for (var constructor : type.getDeclaredConstructors()) {
				assertThat(Arrays.stream(constructor.getParameterTypes()).map(Class::getName)).as(type.getSimpleName())
						.noneMatch(name -> name.endsWith("WeatherClient") || name.equals(Clock.class.getName()));
			}
		}
	}
}
