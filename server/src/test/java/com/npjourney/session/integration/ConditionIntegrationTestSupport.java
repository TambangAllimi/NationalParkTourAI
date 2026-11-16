package com.npjourney.session.integration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.port.ConditionExtraction;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * condition 슬라이스(SES-02, USR-02~04) 통합 테스트 공통 설정. 기존 {@link SessionIntegrationTestSupport} 를 상속하고
 * {@code ConditionExtraction} 을 Mockito mock 으로 대체한다(호출 횟수·실패 주입은 Fake 로 검증할 수 없다).
 *
 * <p>mock 의 기본 반환값은 null 이고 이는 실패 경로(extractionFailed=true)다. 성공 시나리오는 반드시
 * {@link #givenExtraction(ExtractedConditionDto)} 로 응답을 지정한다. 테스트 메서드에 {@code @Transactional} 을 붙이지 않는다
 * (붙이면 테스트 트랜잭션이 활성이라 트랜잭션 밖 호출 확인이 무의미해진다).
 */
public abstract class ConditionIntegrationTestSupport extends SessionIntegrationTestSupport {

	protected static final String EXTRACT_URL = SESSIONS_URL + "/extract";
	protected static final String USERS_URL = "/api/v1/users";
	protected static final JsonMapper JSON = JsonMapper.builder().build();

	@MockitoBean
	protected ConditionExtraction conditionExtraction;

	// ---- 요청

	/** SES-02 body. userText 가 null 이면 키를 만들지 않는다. */
	protected static String extractBody(String sessionId, String userTextOrNull, String... chips) {
		ObjectNode body = JSON.createObjectNode();
		body.put("sessionId", sessionId);
		if (userTextOrNull != null) {
			body.put("userText", userTextOrNull);
		}
		if (chips.length > 0) {
			ArrayNode array = body.putArray("quickAnswers");
			for (String chip : chips) {
				array.add(chip);
			}
		}
		return body.toString();
	}

	protected MvcResult postExtract(String tokenOrNull, String body) throws Exception {
		return mockMvc.perform(withToken(post(EXTRACT_URL), tokenOrNull).contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected MvcResult getProfile(String tokenOrNull, String userId) throws Exception {
		return mockMvc.perform(withToken(get(USERS_URL + "/" + userId + "/profile"), tokenOrNull)).andReturn();
	}

	protected MvcResult putProfile(String tokenOrNull, String userId, String body) throws Exception {
		return mockMvc.perform(withToken(put(USERS_URL + "/" + userId + "/profile"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected MvcResult getPrefill(String tokenOrNull, String userId) throws Exception {
		return mockMvc.perform(withToken(get(USERS_URL + "/" + userId + "/prefill"), tokenOrNull)).andReturn();
	}

	// ---- ConditionExtraction mock

	protected void givenExtraction(ExtractedConditionDto result) {
		given(conditionExtraction.extract(any(), any())).willReturn(result);
	}

	// ---- 세션 행 준비

	/**
	 * 지정한 text 컬럼만 채운 세션 행을 직접 넣는다(SES-01 을 거치지 않는다). 컬럼 값은 DB 값(한글)이다.
	 * 컬럼 이름은 테스트 코드의 상수만 쓴다.
	 */
	protected String insertSessionWith(String ownerUserIdOrNull, Map<String, String> textColumns) {
		String sessionId = UUID.randomUUID().toString();
		List<String> columns = new ArrayList<>(List.of("session_id", "user_id"));
		List<Object> values = new ArrayList<>(Arrays.asList(sessionId, ownerUserIdOrNull));
		textColumns.forEach((column, value) -> {
			columns.add(column);
			values.add(value);
		});
		String placeholders = String.join(", ", Collections.nCopies(columns.size(), "?"));
		jdbc.update("insert into session_condition (" + String.join(", ", columns) + ") values (" + placeholders + ")",
				values.toArray());
		return sessionId;
	}

	/** 계약 예시와 같은 폼 값(08:00~18:00, 좌표 포함)이 모두 채워진 세션. travel_style·rest_level·refine_text 는 NULL. */
	protected String insertFullFormSession(String ownerUserId) {
		String sessionId = UUID.randomUUID().toString();
		jdbc.update("insert into session_condition (session_id, user_id, region, purpose, companion, food_pref, date,"
				+ " duration_type, departure_point, departure_lat, departure_lng, available_time_start,"
				+ " available_time_end, transport, max_walk_level) values (?, ?, '내장산', '단풍 구경', '부모님', '한식',"
				+ " date '2026-10-17', '당일', '전주시 덕진구', 35.847, 127.13, time '08:00', time '18:00', '자차', '보통')",
				sessionId, ownerUserId);
		return sessionId;
	}

	protected void setSessionCreatedAt(String sessionId, Instant createdAt) {
		jdbc.update("update session_condition set created_at = ? where session_id = ?", Timestamp.from(createdAt),
				sessionId);
	}

	/** 두 행에서 값이 다른 컬럼 이름 집합. */
	protected static Set<String> changedColumns(Map<String, Object> before, Map<String, Object> after) {
		Set<String> changed = new TreeSet<>();
		for (String column : before.keySet()) {
			Object a = before.get(column);
			Object b = after.get(column);
			if (a == null ? b != null : !a.equals(b)) {
				changed.add(column);
			}
		}
		return changed;
	}

	protected String timeColumn(String sessionId, String column) {
		return jdbc.queryForObject("select to_char(" + column + ", 'HH24:MI') from session_condition where session_id = ?",
				String.class, sessionId);
	}

	// ---- 프로필 행 준비

	/** user_profile 행을 직접 넣는다. 값은 DB 값(한글)이며 null 허용. */
	protected void insertProfile(String userId, String staminaDb, String travelStyle, String foodPref,
			String mobilityDb, String interests) {
		jdbc.update("insert into user_profile (user_id, stamina_level, travel_style, food_pref, mobility_pref,"
				+ " interests) values (?, ?, ?, ?, ?, ?)", userId, staminaDb, travelStyle, foodPref, mobilityDb,
				interests);
	}

	protected int countProfiles(String userId) {
		Integer count = jdbc.queryForObject("select count(*) from user_profile where user_id = ?", Integer.class,
				userId);
		return count == null ? 0 : count;
	}

	protected Map<String, Object> profileRow(String userId) {
		List<Map<String, Object>> rows = jdbc.queryForList("select * from user_profile where user_id = ?", userId);
		return rows.isEmpty() ? null : rows.get(0);
	}

	// ---- event_log

	/** 해당 세션의 condition_conflict 행(event_id 순). payload 는 jsonb 를 text 로 읽는다. */
	protected List<Map<String, Object>> conflictRows(String sessionId) {
		return jdbc.queryForList("select event_id, user_id, session_id, journey_id, event_type, payload::text as payload"
				+ " from event_log where session_id = ? and event_type = 'condition_conflict' order by event_id",
				sessionId);
	}

	protected int countEvents(String sessionId, String eventType) {
		Integer count = jdbc.queryForObject("select count(*) from event_log where session_id = ? and event_type = ?",
				Integer.class, sessionId, eventType);
		return count == null ? 0 : count;
	}

	protected int countAllEvents() {
		return countRows("event_log");
	}

	protected static JsonNode payloadOf(Map<String, Object> eventRow) {
		return ApiJson.parse((String) eventRow.get("payload"));
	}

	protected static List<String> fieldsOf(List<Map<String, Object>> rows) {
		return rows.stream().map(row -> payloadOf(row).get("field").stringValue()).toList();
	}
}
