package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.controller.JourneyEditController;
import com.npjourney.journey.edit.EditPlanner;
import com.npjourney.journey.edit.JourneyEditOrchestrator;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.InsertedJourney;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.session.support.ContractAssertions;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;

/**
 * 6개 엔드포인트의 보안·웹(통합, AC-ED-W1·W2·W3·W5·W6·W8, A9, D10). 실제 SecurityConfig·JWT 로 검증하고 쓰기 API 는 거절 시
 * DB 가 그대로임을 확인한다.
 */
@DisplayName("편집·완료·진행 화면 보안 (통합: 실제 Security·JWT, Testcontainers PostgreSQL)")
class JourneyEditSecurityIntegrationTest extends JourneyEditIntegrationSupport {

	@Autowired
	private ApplicationContext context;

	enum Api {
		PREVIEW, APPLY, CANDIDATES, COMPLETE, UNCOMPLETE, LIVE;

		boolean writes() {
			return this == APPLY || this == COMPLETE || this == UNCOMPLETE;
		}

		boolean takesItem() {
			return this != LIVE;
		}
	}

	private MvcResult call(Api api, String tokenOrNull, String journeyId, long itemId) throws Exception {
		return switch (api) {
			case PREVIEW -> previewEdit(tokenOrNull, journeyId, ops(removeOp(itemId)));
			case APPLY -> applyEdit(tokenOrNull, journeyId, ops(removeOp(itemId)));
			case CANDIDATES -> getCandidates(tokenOrNull, journeyId, itemId);
			case COMPLETE -> completeItem(tokenOrNull, journeyId, itemId);
			case UNCOMPLETE -> uncompleteItem(tokenOrNull, journeyId, itemId);
			case LIVE -> getLive(tokenOrNull, journeyId);
		};
	}

	// ---- W1 ----

	@Test
	@DisplayName("AC-ED-W1 토큰 없음·만료·위조 토큰 → 6개 모두 401 UNAUTHORIZED 이고 WWW-Authenticate: Bearer 이며 DB 는 그대로다")
	void unauthenticatedRequestsAreRejected() throws Exception {
		EditCase editCase = newEditCase();
		String before = stateOf(editCase.id());

		for (Api api : Api.values()) {
			MvcResult noToken = call(api, null, editCase.id(), editCase.itemId(3));
			ApiJson.errorWithDefaultMessage(noToken, ErrorCode.UNAUTHORIZED);
			assertThat(noToken.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).as(api.name())
					.startsWith("Bearer");
			JwtTestSupport.expiredAndInvalidTokens().forEach(tokenCase -> {
				try {
					MvcResult result = call(api, (String) tokenCase.get()[1], editCase.id(), editCase.itemId(3));
					ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
				}
				catch (Exception e) {
					throw new IllegalStateException(e);
				}
			});
		}

		assertThat(stateOf(editCase.id())).isEqualTo(before);
		assertThat(candidateSearch.log().count()).isZero();
		assertThat(placeResolver.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-ED-W1 401 이 본문 검증(400)·경로 형식(400)보다 먼저다")
	void unauthorizedBeatsValidation() throws Exception {
		MvcResult emptyBody = previewEdit(null, UUID.randomUUID().toString(), "{}");
		MvcResult badPath = getLive(null, "abc");

		ApiJson.errorWithDefaultMessage(emptyBody, ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(badPath, ErrorCode.UNAUTHORIZED);
	}

	// ---- W2 ----

	@Test
	@DisplayName("AC-ED-W2 남의 Journey 는 6개 모두 403 FORBIDDEN·data=null 이고 본문에 소유자 userId·토큰·title·장소명이 없으며 쓰기 API 는 DB 불변이다")
	void otherUsersJourneyIsForbidden() throws Exception {
		EditCase victim = newEditCase();
		EditCase attacker = newEditCase();
		String before = stateOf(victim.id());

		for (Api api : Api.values()) {
			MvcResult result = call(api, attacker.token(), victim.id(), victim.itemId(3));

			ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
			ContractAssertions.assertNoLeak(result, victim.owner().userId(), victim.token(), attacker.token(),
					"내장산 국립공원 당일여행", spot(3).name(), spot(1).name(), victim.sessionId());
		}

		assertThat(stateOf(victim.id())).isEqualTo(before);
		assertThat(candidateSearch.log().count()).isZero();
		assertThat(placeResolver.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-ED-A9 journey.user_id 가 NULL 이면 누구에게나 6개 모두 403 이다")
	void ownerlessJourneyIsForbiddenEverywhere() throws Exception {
		Caller someone = newGuest();
		EditScenario orphan = EditFixtures.scenario().owner(null).session(null).build();
		InsertedJourney inserted = orphan.insertInto(fixtures);

		for (Api api : Api.values()) {
			ApiJson.errorWithDefaultMessage(call(api, someone.token(), inserted.id(), inserted.itemId(3)),
					ErrorCode.FORBIDDEN);
		}
	}

	// ---- W3 ----

	@Test
	@DisplayName("AC-ED-W3 없는 Journey UUID 는 6개 모두 404 JOURNEY_NOT_FOUND 다")
	void missingJourneyIsNotFound() throws Exception {
		Caller caller = newGuest();
		String missing = UUID.randomUUID().toString();

		for (Api api : Api.values()) {
			ApiJson.errorWithDefaultMessage(call(api, caller.token(), missing, 1L), ErrorCode.JOURNEY_NOT_FOUND);
		}
	}

	@Test
	@DisplayName("AC-ED-W3 항목 대상 API 는 없는 itemId·다른 Journey 의 itemId 에 404 JOURNEY_ITEM_NOT_FOUND 다(존재 여부를 알려 주지 않는다)")
	void foreignOrUnknownItemIsNotFound() throws Exception {
		EditCase editCase = newEditCase();
		EditCase other = newEditCase();

		for (Api api : Api.values()) {
			if (!api.takesItem()) {
				continue;
			}
			ApiJson.errorWithDefaultMessage(call(api, editCase.token(), editCase.id(), 999_999L),
					ErrorCode.JOURNEY_ITEM_NOT_FOUND);
			ApiJson.errorWithDefaultMessage(call(api, editCase.token(), editCase.id(), other.itemId(1)),
					ErrorCode.JOURNEY_ITEM_NOT_FOUND);
		}
		assertThat(itemRows(other.id())).extracting(ItemRow::completed).containsOnly(false);
	}

	// ---- W5 ----

	@Test
	@DisplayName("AC-ED-W5 B 토큰 + X-User-Id: A 로 A 의 Journey 를 부르면 403, 토큰 없이 헤더만 보내면 401 이다")
	void userIdHeaderIsIgnored() throws Exception {
		EditCase victim = newEditCase();
		EditCase attacker = newEditCase();
		String before = stateOf(victim.id());
		String url = JOURNEYS_URL + "/" + victim.id() + "/items/" + victim.itemId(3) + "/complete";

		MvcResult spoofed = mockMvc.perform(withToken(MockMvcRequestBuilders.patch(url), attacker.token())
				.header("X-User-Id", victim.owner().userId())).andReturn();
		MvcResult headerOnly = mockMvc.perform(MockMvcRequestBuilders.patch(url)
				.header("X-User-Id", victim.owner().userId())).andReturn();
		MvcResult liveSpoofed = mockMvc.perform(withToken(
				MockMvcRequestBuilders.get(JOURNEYS_URL + "/" + victim.id() + "/live"), attacker.token())
				.header("X-User-Id", victim.owner().userId())).andReturn();

		ApiJson.errorWithDefaultMessage(spoofed, ErrorCode.FORBIDDEN);
		ApiJson.errorWithDefaultMessage(headerOnly, ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(liveSpoofed, ErrorCode.FORBIDDEN);
		assertThat(stateOf(victim.id())).isEqualTo(before);
	}

	// ---- W6 ----

	@Test
	@DisplayName("AC-ED-W6 게스트가 만든 Journey 를 AUTH-01 승격 후 새 토큰으로 6개 호출하면 모두 200 이다")
	void upgradeKeepsAccess() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionRow(guest.userId(), SessionRow.full());
		EditScenario scenario = EditFixtures.scenario().owner(guest.userId()).session(sessionId).build();
		InsertedJourney inserted = scenario.insertInto(fixtures);
		travelTimeService.respondWith(EditFixtures.fullMatrix());
		Caller member = upgrade(guest);

		assertThat(member.userId()).isEqualTo(guest.userId());
		assertThat(call(Api.PREVIEW, member.token(), inserted.id(), inserted.itemId(3)).getResponse().getStatus())
				.isEqualTo(200);
		assertThat(call(Api.CANDIDATES, member.token(), inserted.id(), inserted.itemId(3)).getResponse().getStatus())
				.isEqualTo(200);
		assertThat(call(Api.COMPLETE, member.token(), inserted.id(), inserted.itemId(1)).getResponse().getStatus())
				.isEqualTo(200);
		assertThat(call(Api.UNCOMPLETE, member.token(), inserted.id(), inserted.itemId(1)).getResponse().getStatus())
				.isEqualTo(200);
		assertThat(call(Api.LIVE, member.token(), inserted.id(), inserted.itemId(1)).getResponse().getStatus())
				.isEqualTo(200);
		assertThat(call(Api.APPLY, member.token(), inserted.id(), inserted.itemId(3)).getResponse().getStatus())
				.isEqualTo(200);
	}

	// ---- W8 ----

	@Test
	@DisplayName("AC-ED-W8 성공·실패 응답 본문에 토큰·다른 사용자 userId·스택트레이스·출발지 좌표(journey 응답 제외)가 없다")
	void responsesDoNotLeak() throws Exception {
		EditCase editCase = newEditCase();
		EditCase stranger = newEditCase();
		List<String> forbidden = Arrays.asList(editCase.token(), stranger.owner().userId(), "35.847", "127.13");

		for (Api api : List.of(Api.PREVIEW, Api.CANDIDATES, Api.COMPLETE, Api.UNCOMPLETE)) {
			MvcResult ok = call(api, editCase.token(), editCase.id(), editCase.itemId(3));
			assertThat(ok.getResponse().getStatus()).as(api.name()).isEqualTo(200);
			ContractAssertions.assertNoLeak(ok, forbidden.toArray(String[]::new));
		}
		for (Api api : Api.values()) {
			ContractAssertions.assertNoLeak(call(api, stranger.token(), editCase.id(), editCase.itemId(3)),
					forbidden.toArray(String[]::new));
			ContractAssertions.assertNoLeak(call(api, editCase.token(), UUID.randomUUID().toString(), 1L),
					forbidden.toArray(String[]::new));
		}
		MvcResult invalid = previewEdit(editCase.token(), editCase.id(), "{\"operations\":[{\"type\":\"REMOVE\"}]}");
		ContractAssertions.assertNoLeak(invalid, forbidden.toArray(String[]::new));
		JsonNode error = ApiJson.error(invalid, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isNotBlank();
	}

	// ---- D10 ----

	@Test
	@DisplayName("AC-ED-D10 fake 컨텍스트에 JourneyEditController·JourneyEditOrchestrator·EditPlanner·JourneyEditService 빈이 각 1개이고 JourneyEngine·Clock 빈은 1개다")
	void contextHasSingleBeans() {
		assertThat(context.getBeansOfType(JourneyEditController.class)).hasSize(1);
		assertThat(context.getBeansOfType(JourneyEditOrchestrator.class)).hasSize(1);
		assertThat(context.getBeansOfType(EditPlanner.class)).hasSize(1);
		assertThat(context.getBeansOfType(JourneyEditService.class)).hasSize(1);
		assertThat(context.getBeansOfType(JourneyEngine.class)).hasSize(1);
		assertThat(context.getBeansOfType(Clock.class)).hasSize(1);
	}
}
