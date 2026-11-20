package com.npjourney.common.security;

import static com.npjourney.common.security.EndpointPermissionTable.ROWS;
import static com.npjourney.common.security.EndpointPermissionTable.TABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.npjourney.auth.security.PublicEndpoints;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.EndpointGuard.Difference;
import com.npjourney.common.security.EndpointPermissionTable.Actor;
import com.npjourney.common.security.EndpointPermissionTable.Ctx;
import com.npjourney.common.security.EndpointPermissionTable.Expect;
import com.npjourney.common.security.EndpointPermissionTable.Row;
import com.npjourney.common.security.EndpointPermissionTable.Shape;
import com.npjourney.journey.integration.PermissionScenarioSupport;
import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.pipeline.dto.WeatherForecastDto.WeatherCondition;
import com.npjourney.session.support.ContractAssertions;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.PathContainer;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.pattern.PathPatternParser;
import tools.jackson.databind.JsonNode;

/**
 * 전 API 권한 표 주도 통합 테스트(AC-MG-W1~W7, Handoff 6.5·부록 B). 컨트롤러 엔드포인트를 열거해 표와 양방향으로 대조하고
 * (W1·W2), 표의 행마다 무토큰 401(W3)·위조/만료 토큰(W4)·타인 토큰 403(W5)·존재하지 않는 대상 404(W6)·본인 정상(W7)을
 * 실제 SecurityConfig·JWT·PostgreSQL 로 확인한다. 행마다 새 World(사용자·세션·Journey)를 만들어 테스트끼리 상태를 공유하지
 * 않는다. 기존 API 별 보안 테스트는 그대로 두고 "전수 표"를 더한다(W9).
 */
@DisplayName("전 API 권한 표 (통합: 실제 Security·JWT, Testcontainers PostgreSQL)")
class EndpointPermissionIntegrationTest extends PermissionScenarioSupport {

	private static final String BEARER_CHALLENGE = "Bearer";
	private static final String SPOOFED_USER_HEADER = "X-User-Id";

	@Autowired
	private ApplicationContext context;

	// ---- 파라미터 소스 ----

	static Stream<Row> allRows() {
		return ROWS.stream();
	}

	static Stream<Row> protectedRows() {
		return ROWS.stream().filter(row -> !row.isPublic());
	}

	static Stream<Row> publicRows() {
		return ROWS.stream().filter(Row::isPublic);
	}

	static Stream<Row> ownedRows() {
		return ROWS.stream().filter(Row::hasOwnership);
	}

	static Stream<Row> protectedOwnedRows() {
		return ROWS.stream().filter(row -> !row.isPublic() && row.hasOwnership());
	}

	static Stream<Row> rowsWithMissingTarget() {
		return ROWS.stream().filter(row -> row.missingTarget().applicable());
	}

	static Stream<Row> rowsWithMissingItem() {
		return ROWS.stream().filter(row -> row.missingItem().applicable());
	}

	static Stream<Row> rowsWhereMissingBeatsForbidden() {
		return ROWS.stream().filter(row -> row.hasOwnership() && row.missingTarget().applicable()
				&& row.missingActor() == Actor.OWNER);
	}

	static Stream<Arguments> forgedTokens() {
		return JwtTestSupport.expiredAndInvalidTokens();
	}

	// ---- 도우미 ----

	private static Ctx ctxOf(World world) {
		return new Ctx(world.ownerUserId(), world.sessionId(), world.createSessionId(), world.journeyId(),
				world.itemId(), world.photoId(), world.themeId(), world.poiId(), world.memberLoginId(), PASSWORD);
	}

	private static String tokenOf(Actor actor, World world) {
		return switch (actor) {
			case NONE -> null;
			case OWNER -> world.ownerToken();
			case STRANGER -> world.strangerToken();
			case STRANGER_MEMBER -> world.strangerMemberToken();
			case GHOST -> world.ghostToken();
		};
	}

	private MvcResult call(Row row, Ctx ctx, Shape shape, String tokenOrNull) throws Exception {
		return mockMvc.perform(withToken(row.request().build(ctx, shape), tokenOrNull)).andReturn();
	}

	/** 응답이 표의 한 칸과 같다: 성공이면 상태·봉투, 오류면 ErrorCode 의 상태·봉투·코드(고정 문구 대상은 기본 메시지까지). */
	private static void assertExpect(String context, MvcResult result, Expect expect) {
		assertThat(expect.applicable()).as("%s: 해당 없음 칸은 검증하지 않는다", context).isTrue();
		try {
			if (expect.isSuccess()) {
				ApiJson.successData(result, expect.status());
				return;
			}
			JsonNode error = ApiJson.error(result, expect.code());
			if (expect.defaultMessage()) {
				assertThat(error.get("message").stringValue()).isEqualTo(expect.code().defaultMessage());
			}
		}
		catch (AssertionError failure) {
			throw new AssertionError(context + " — " + failure.getMessage(), failure);
		}
	}

	/** 모든 응답에서 토큰을 쓰지 않는 쪽은 DB 가 바뀌지 않는다는 확인의 짝. */
	private void assertUnchanged(String context, World world, String before) {
		assertThat(fingerprint(world)).as("%s: 거절된 요청은 DB 를 바꾸지 않는다", context).isEqualTo(before);
	}

	// ---- W1 열거 가드 ----

	@Test
	@DisplayName("AC-MG-W1 RequestMappingHandlerMapping 으로 열거한 com.npjourney 컨트롤러 엔드포인트와 권한 표의 키 집합이 정확히 같다(표에 없는 엔드포인트도, 코드에 없는 표 행도 실패)")
	void tableKeysEqualTheEnumeratedControllerEndpoints() {
		SortedSet<String> enumerated = EndpointGuard.enumerate(context);

		Difference difference = EndpointGuard.compare(enumerated, TABLE.keySet());

		assertThat(enumerated).as("열거가 실제로 컨트롤러를 찾았다").contains("PATCH /api/v1/journeys/{journeyId}/status",
				"POST /api/v1/auth/login");
		assertThat(difference.notInTable()).as("표에 없는 엔드포인트 — EndpointPermissionTable 에 행을 추가하세요").isEmpty();
		assertThat(difference.notInCode()).as("코드에 없는 표 행 — 사라진 엔드포인트의 행을 지우세요").isEmpty();
	}

	@Test
	@DisplayName("AC-MG-W1 열거는 테스트 전용·내장 핸들러(BasicErrorController 등)를 포함하지 않는다: 모든 키가 /api/v1 아래다")
	void enumerationContainsOnlyApplicationApiEndpoints() {
		assertThat(EndpointGuard.enumerate(context)).allMatch(key -> key.contains(" /api/v1/"));
	}

	// ---- W2 공개 표시 일치 ----

	@Test
	@DisplayName("AC-MG-W2 표의 공개 플래그는 PublicEndpoints.PERMIT_ALL(메서드+패턴, {var}→예시 값 치환 후 PathPattern 매칭)과 키마다 일치하고, 토큰 선택/무시 구분도 같다")
	void publicFlagsMatchPublicEndpoints() {
		PathPatternParser parser = new PathPatternParser();
		List<String> problems = new ArrayList<>();

		for (Row row : ROWS) {
			PathContainer path = PathContainer.parsePath(row.path().replaceAll("\\{[^/}]+}", "x"));
			List<PublicEndpoints.Endpoint> matched = PublicEndpoints.PERMIT_ALL.stream()
					.filter(endpoint -> endpoint.method().name().equals(row.method())
							&& parser.parse(endpoint.pattern()).matches(path))
					.toList();
			if (matched.isEmpty() == row.isPublic()) {
				problems.add(row.key() + ": 표 공개=" + row.isPublic() + ", PublicEndpoints 일치=" + matched.size());
				continue;
			}
			boolean optional = PublicEndpoints.TOKEN_OPTIONAL.containsAll(matched) && !matched.isEmpty();
			boolean ignored = PublicEndpoints.TOKEN_IGNORED.containsAll(matched) && !matched.isEmpty();
			if (row.access() == EndpointPermissionTable.Access.PUBLIC_TOKEN_OPTIONAL && !optional) {
				problems.add(row.key() + ": 토큰 선택 공개가 아니다");
			}
			if (row.access() == EndpointPermissionTable.Access.PUBLIC_TOKEN_IGNORED && !ignored) {
				problems.add(row.key() + ": 토큰 무시 공개가 아니다");
			}
		}

		assertThat(problems).isEmpty();
	}

	// ---- W3 무토큰 401 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("protectedRows")
	@DisplayName("AC-MG-W3 공개가 아닌 엔드포인트에 토큰이 없으면 401 UNAUTHORIZED(ApiResultDto, WWW-Authenticate: Bearer)이고 DB 는 그대로다")
	void withoutTokenIsUnauthorized(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);

		MvcResult result = call(row, ctxOf(world), Shape.VALID, null);

		assertExpect(row.key() + " 무토큰", result, row.noToken());
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith(BEARER_CHALLENGE);
		assertThat(ApiJson.body(result)).isEqualTo(ApiJson.contract("auth.error.json").at("/responses/401/body"));
		assertUnchanged(row.key(), world, before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("protectedRows")
	@DisplayName("AC-MG-W3 401 은 본문 검증·경로 형식 400 보다 먼저다: 형식이 잘못된 요청도 토큰이 없으면 401")
	void unauthorizedComesBeforeBadRequest(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);

		MvcResult result = call(row, ctxOf(world), Shape.MALFORMED, null);

		assertExpect(row.key() + " 무토큰+형식 오류", result, row.noToken());
		assertUnchanged(row.key(), world, before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("publicRows")
	@DisplayName("AC-MG-W3 공개 엔드포인트는 토큰 없이 정상 응답이다(PublicEndpoints 기준)")
	void publicEndpointsWorkWithoutToken(Row row) throws Exception {
		World world = newWorld();

		MvcResult result = call(row, ctxOf(world), Shape.VALID, null);

		assertExpect(row.key() + " 무토큰(공개)", result, row.noToken());
	}

	@Test
	@DisplayName("AC-MG-W3 PublicEndpoints.PERMIT_ALL 의 모든 항목(컨트롤러가 아직 없는 themes·places·health 포함)은 토큰 없이 401·403 이 아니다")
	void everyPublicEndpointIsReachableWithoutToken() throws Exception {
		for (PublicEndpoints.Endpoint endpoint : PublicEndpoints.PERMIT_ALL) {
			String path = endpoint.pattern().replace("/**", "/x").replace("*", "1");

			MvcResult result = mockMvc.perform(request(endpoint.method(), path)).andReturn();

			assertThat(result.getResponse().getStatus()).as("%s %s", endpoint.method(), path).isNotIn(401, 403);
		}
	}

	// ---- W4 위조·만료 토큰 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("allRows")
	@DisplayName("AC-MG-W4 위조·만료 토큰은 보호 엔드포인트와 signup 에서 401, 토큰을 무시하는 공개 엔드포인트(login, guest)에서는 정상 처리다")
	void forgedAndExpiredTokens(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);
		List<Arguments> tokens = forgedTokens().toList();

		for (Arguments token : tokens) {
			String description = (String) token.get()[0];
			MvcResult result = call(row, ctxOf(world), Shape.VALID, (String) token.get()[1]);

			assertExpect(row.key() + " " + description, result, row.forgedToken());
		}

		if (!row.forgedToken().isSuccess()) {
			assertUnchanged(row.key(), world, before);
		}
	}

	// ---- W5 타인 토큰 403 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("ownedRows")
	@DisplayName("AC-MG-W5 소유권이 있는 엔드포인트에 타인(게스트·회원) 토큰이면 403 FORBIDDEN·data=null 이고, 본문에 소유자 userId·토큰·title·장소명이 없으며 DB 는 그대로다")
	void otherUsersAreForbidden(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);
		List<String> forbidden = new ArrayList<>(world.secrets());
		forbidden.add(world.strangerToken());
		forbidden.add(world.strangerMemberToken());

		for (Actor actor : row.otherActors()) {
			MvcResult result = call(row, ctxOf(world), Shape.VALID, tokenOf(actor, world));

			assertExpect(row.key() + " 타인(" + actor + ")", result, row.otherUser());
			ContractAssertions.assertNoLeak(result, forbidden.toArray(String[]::new));
		}

		assertUnchanged(row.key(), world, before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("protectedOwnedRows")
	@DisplayName("AC-MG-W5 X-User-Id 헤더는 무시된다: 타인 토큰 + 소유자 X-User-Id 도 403, 토큰 없이 헤더만 보내면 401")
	void userIdHeaderIsIgnored(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);
		Ctx ctx = ctxOf(world);

		MvcResult spoofed = mockMvc.perform(withToken(row.request().build(ctx, Shape.VALID), world.strangerToken())
				.header(SPOOFED_USER_HEADER, world.ownerUserId())).andReturn();
		MvcResult headerOnly = mockMvc.perform(
				row.request().build(ctx, Shape.VALID).header(SPOOFED_USER_HEADER, world.ownerUserId())).andReturn();

		assertExpect(row.key() + " 타인 토큰+위장 헤더", spoofed, row.otherUser());
		assertExpect(row.key() + " 헤더만", headerOnly, row.noToken());
		assertUnchanged(row.key(), world, before);
	}

	// ---- W6 존재하지 않는 대상 404 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("rowsWithMissingTarget")
	@DisplayName("AC-MG-W6 존재하지 않는 대상은 표의 *_NOT_FOUND 404 다(403 이 아니다). DB 는 그대로다")
	void missingTargetsAreNotFound(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);

		MvcResult result = call(row, ctxOf(world).withMissingPrimaryTarget(), Shape.VALID,
				tokenOf(row.missingActor(), world));

		assertExpect(row.key() + " 대상 없음", result, row.missingTarget());
		assertUnchanged(row.key(), world, before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("rowsWhereMissingBeatsForbidden")
	@DisplayName("AC-MG-W6 존재 → 소유권 순서: 타인 토큰이 존재하지 않는 대상을 부르면 403 이 아니라 404 다")
	void notFoundComesBeforeForbidden(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);

		MvcResult result = call(row, ctxOf(world).withMissingPrimaryTarget(), Shape.VALID, world.strangerToken());

		assertExpect(row.key() + " 타인 토큰+대상 없음", result, row.missingTarget());
		assertUnchanged(row.key(), world, before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("rowsWithMissingItem")
	@DisplayName("AC-MG-W6 본인 Journey 의 존재하지 않는 항목은 JOURNEY_ITEM_NOT_FOUND 404 다. DB 는 그대로다")
	void missingItemsAreNotFound(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);

		MvcResult result = call(row, ctxOf(world).withMissingItem(), Shape.VALID, world.ownerToken());

		assertExpect(row.key() + " 항목 없음", result, row.missingItem());
		assertUnchanged(row.key(), world, before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("rowsWithMissingItem")
	@DisplayName("AC-MG-W6 다른 사용자 Journey 의 항목 id 를 내 Journey 경로에 끼워 넣으면 JOURNEY_ITEM_NOT_FOUND 404 이고, 남의 Journey 도 내 Journey 도 바뀌지 않는다")
	void itemOfSomeoneElsesJourneyIsNotFoundAndUntouched(Row row) throws Exception {
		World world = newWorld();
		String before = fingerprint(world);
		String foreignBefore = stateOf(world.foreignJourneyId());

		MvcResult result = call(row, ctxOf(world).withItemId(world.foreignItemId()), Shape.VALID, world.ownerToken());

		assertExpect(row.key() + " 남의 항목", result, row.missingItem());
		assertUnchanged(row.key(), world, before);
		assertThat(stateOf(world.foreignJourneyId())).as("%s: 남의 Journey 는 바뀌지 않는다", row.key())
				.isEqualTo(foreignBefore);
	}

	@Test
	@DisplayName("AC-MG-W6 관찰: GET /journeys?userId= 는 존재 검증이 없어 없는 userId 도 소유권 403 이다(userId 존재 여부가 드러나지 않는다)")
	void listWithAnUnknownUserIdIsForbidden() throws Exception {
		World world = newWorld();
		String before = fingerprint(world);
		Row list = TABLE.get("GET /api/v1/journeys");

		MvcResult result = call(list, ctxOf(world).withMissingPrimaryTarget(), Shape.VALID, world.ownerToken());

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		assertUnchanged(list.key(), world, before);
	}

	@Test
	@DisplayName("AC-MG-W6 관찰: 토큰 사용자가 삭제된(서명은 유효하나 sub 가 DB 에 없는) 토큰으로 SES-01 을 부르면 USER_NOT_FOUND 404 이고 세션 행이 생기지 않는다")
	void sessionCreationWithADeletedTokenUserIsUserNotFound() throws Exception {
		World world = newWorld();
		String before = fingerprint(world);
		Row create = TABLE.get("POST /api/v1/sessions");

		MvcResult result = call(create, ctxOf(world), Shape.VALID, world.ghostToken());

		ApiJson.error(result, ErrorCode.USER_NOT_FOUND);
		assertUnchanged(create.key(), world, before);
	}

	// ---- W7 본인 정상 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("allRows")
	@DisplayName("AC-MG-W7 본인 토큰·유효한 요청은 표의 정상 상태(200/201)와 ApiResultDto 성공 봉투를 돌려준다")
	void ownersGetTheNormalResponse(Row row) throws Exception {
		World world = newWorld();
		if (row.path().contains("/replan")) {
			usePool(richPool());
		}
		if (row.path().endsWith("/story") || row.path().contains("/story/")) {
			seedStoryPrecondition(row, world);
		}
		if (row.key().equals(EndpointPermissionTable.WEATHER_KEY)) {
			// fake 날씨는 항상 empty 라 data=null 이 된다. 예보가 있는 정상 경로를 확인하려고 한 건을 준비한다.
			weatherClient.respondWith(new WeatherForecastDto(WeatherCondition.CLEAR, 18));
		}

		MvcResult result = call(row, ctxOf(world), Shape.VALID, world.ownerToken());

		assertExpect(row.key() + " 본인 정상", result, row.self());
		boolean dataIsNull = ApiJson.body(result).get("data").isNull();
		if (row.key().equals(EndpointPermissionTable.EVENTS_KEY)) {
			assertThat(dataIsNull).as("%s: 계약상 data 는 null", row.key()).isTrue();
			return;
		}
		assertThat(dataIsNull).as("%s: data 가 있다", row.key()).isFalse();
	}

	/**
	 * 여행기 API 의 본인 정상 응답에 필요한 상태(story Handoff 2.1): STY-01 은 근거(여행 메모)가 있고 여행기가 없어야 201,
	 * STY-02·03·04 는 AI 본문이 있는 여행기가 있어야 200 이다(STY-05 는 어느 쪽이든 200).
	 */
	private void seedStoryPrecondition(Row row, World world) {
		if (row.method().equals("POST")) {
			jdbc.update("update journey set memo = ? where journey_id = cast(? as uuid)", "권한 표 여행 메모",
					world.journeyId());
			return;
		}
		jdbc.update("insert into travel_story (journey_id, content) values (cast(? as uuid), ?)", world.journeyId(),
				"권한 표 여행기 본문");
	}
}
