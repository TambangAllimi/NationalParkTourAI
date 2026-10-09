package com.npjourney.session.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.TestcontainersConfiguration;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.enums.ParkName;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.repository.ThemeCardRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/**
 * session·journey 통합 테스트 공통 설정. 실제 PostgreSQL(Testcontainers)·Flyway 스키마·SecurityConfig 로 검증한다.
 *
 * <p>격리: {@code @Transactional} 롤백에 의존하지 않고 테스트마다 USR-01 로 새 사용자를 만든다. DB 확인은
 * JdbcTemplate 으로 session_id·user_id 조건을 걸어 조회한다. JRN-01·SES-03 의 사전 세션은 SES-01 이 아니라
 * JdbcTemplate 으로 직접 넣어, 한 API 의 결함이 다른 API 테스트 실패로 번지지 않게 한다(왕복 검증 테스트 제외).
 * 포트 주입 빈이 없으므로 fake 프로필은 쓰지 않는다(auth 통합 테스트와 같은 조건).
 */
@SpringBootTest
@ActiveProfiles("fake")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class SessionIntegrationTestSupport {

	protected static final String SESSIONS_URL = "/api/v1/sessions";
	protected static final String JOURNEYS_URL = "/api/v1/journeys";
	protected static final String GUEST_URL = "/api/v1/users/guest";
	protected static final String SIGNUP_URL = "/api/v1/auth/signup";
	protected static final String PASSWORD = "Passw0rd!";

	@Autowired
	protected MockMvc mockMvc;
	@Autowired
	protected JdbcTemplate jdbc;
	@Autowired
	protected ThemeCardRepository themeCardRepository;

	/** USR-01 또는 AUTH-01 로 받은 사용자와 토큰. */
	protected record Caller(String userId, String token) {
	}

	/** USR-01 로 새 게스트를 만든다. */
	protected Caller newGuest() throws Exception {
		JsonNode data = ApiJson.successData(mockMvc.perform(post(GUEST_URL)).andReturn(), 201);
		return new Caller(data.get("userId").stringValue(), data.get("accessToken").stringValue());
	}

	/** 게스트 토큰으로 AUTH-01 승격하고 새 회원 토큰을 받는다(userId 유지). */
	protected Caller upgrade(Caller guest) throws Exception {
		String loginId = "s" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
		String body = "{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}";
		MvcResult result = mockMvc.perform(withToken(post(SIGNUP_URL), guest.token())
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
		JsonNode data = ApiJson.successData(result, 201);
		return new Caller(data.get("userId").stringValue(), data.get("accessToken").stringValue());
	}

	/** 테스트 소스에서만 쓰는 테마 픽스처. */
	protected Long newTheme() {
		return themeCardRepository.save(ThemeCard.create("단풍 테마", ParkName.NAEJANGSAN, null, null, null, 0))
				.getThemeId();
	}

	protected static MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, String tokenOrNull) {
		return tokenOrNull == null ? request
				: request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
	}

	protected MvcResult postSession(String tokenOrNull, String body) throws Exception {
		return mockMvc.perform(withToken(post(SESSIONS_URL), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected MvcResult getSession(String tokenOrNull, String sessionId) throws Exception {
		return mockMvc.perform(withToken(get(SESSIONS_URL + "/" + sessionId), tokenOrNull)).andReturn();
	}

	protected MvcResult postJourney(String tokenOrNull, String body) throws Exception {
		return mockMvc.perform(withToken(post(JOURNEYS_URL), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected static String journeyBody(String sessionId) {
		return "{\"sessionId\":\"" + sessionId + "\"}";
	}

	/** SES-01 을 거치지 않고 세션 행을 직접 넣는다. regionDbValueOrNull 은 DB 값('내장산'·'덕유산'). */
	protected String insertSession(String ownerUserIdOrNull, String regionDbValueOrNull) {
		String sessionId = UUID.randomUUID().toString();
		jdbc.update("insert into session_condition (session_id, user_id, region) values (?, ?, ?)", sessionId,
				ownerUserIdOrNull, regionDbValueOrNull);
		return sessionId;
	}

	/** session_condition 의 한 행(없으면 null). */
	protected Map<String, Object> sessionRow(String sessionId) {
		List<Map<String, Object>> rows = jdbc.queryForList("select * from session_condition where session_id = ?",
				sessionId);
		return rows.isEmpty() ? null : rows.get(0);
	}

	protected int countSessionsOf(String userId) {
		Integer count = jdbc.queryForObject("select count(*) from session_condition where user_id = ?",
				Integer.class, userId);
		return count == null ? 0 : count;
	}

	protected int countRows(String table) {
		Integer count = jdbc.queryForObject("select count(*) from " + table, Integer.class);
		return count == null ? 0 : count;
	}
}
