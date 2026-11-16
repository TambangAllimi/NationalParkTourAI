package com.npjourney.journey.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.auth.support.ApiJson;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 프로필 승격(AC-MG-P13~P23) 통합 테스트 공통 설정. 승격 입력은 종료된 Journey 의 세션 조건(travel_style, transport)이라
 * 세션 행 삽입 뒤 travel_style 을 채운다(Handoff 6.4: {@code SessionRow} 를 바꾸지 않는다). 종료 전이는 마지막 한 건만
 * API 로 일으키고 나머지는 JDBC 로 넣어 "현재 종료 Journey 포함"(P17)을 한 번에 확인한다.
 *
 * <p>테스트 클래스에는 @Transactional 을 붙이지 않는다. 모든 테스트가 새 사용자를 쓰므로 행 정리는 하지 않는다.
 */
public abstract class ProfilePromotionIntegrationSupport extends ManageIntegrationSupport {

	protected static final String PHOTO = "사진 위주";
	protected static final String DB_PRIVATE_CAR = "자차";
	protected static final String DB_PUBLIC_TRANSPORT = "대중교통";
	protected static final String PROMOTION_FAILED_LOG = "journey.profile_promotion.failed";
	private static final String USERS_URL = "/api/v1/users";

	/** 세션 조건 행(travel_style 과 transport 를 지정)을 넣고 session_id 를 돌려준다. 둘 다 null 허용. */
	protected String promotableSession(String ownerUserId, String travelStyleOrNull, String transportDbOrNull) {
		String sessionId = insertSessionRow(ownerUserId, SessionRow.full().withTransport(transportDbOrNull));
		jdbc.update("update session_condition set travel_style = ? where session_id = ?", travelStyleOrNull, sessionId);
		return sessionId;
	}

	/** 세션(travelStyle·transport 지정)을 가진 Journey 를 해당 상태로 직접 넣는다. */
	protected UUID journeyWithSession(String ownerUserId, String statusLabel, String travelStyleOrNull,
			String transportDbOrNull) {
		return insertJourney(ownerUserId, promotableSession(ownerUserId, travelStyleOrNull, transportDbOrNull),
				statusLabel);
	}

	/** 종료된(JDBC) Journey n 개. */
	protected void insertCompleted(String ownerUserId, int count, String travelStyleOrNull, String transportDbOrNull) {
		for (int index = 0; index < count; index++) {
			journeyWithSession(ownerUserId, LABEL_COMPLETED, travelStyleOrNull, transportDbOrNull);
		}
	}

	/** 진행중(JDBC) Journey 를 넣고 API 로 종료한다(200 확인). 종료된 Journey id 를 돌려준다. */
	protected UUID runAndComplete(Caller owner, String travelStyleOrNull, String transportDbOrNull) throws Exception {
		UUID id = journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, travelStyleOrNull, transportDbOrNull);
		complete(owner, id);
		return id;
	}

	protected MvcResult completeRaw(Caller owner, UUID journeyId) throws Exception {
		return patchStatusTo(owner.token(), journeyId.toString(), "COMPLETED");
	}

	/** PATCH COMPLETED 가 200 이다. */
	protected void complete(Caller owner, UUID journeyId) throws Exception {
		ApiJson.successData(completeRaw(owner, journeyId), 200);
	}

	// ---- user_profile ----

	protected int countProfiles(String userId) {
		Integer count = jdbc.queryForObject("select count(*) from user_profile where user_id = ?", Integer.class, userId);
		return count == null ? 0 : count;
	}

	/** user_profile 한 행(없으면 null). */
	protected Map<String, Object> profileRow(String userId) {
		List<Map<String, Object>> rows = jdbc.queryForList("select * from user_profile where user_id = ?", userId);
		return rows.isEmpty() ? null : rows.get(0);
	}

	/** user_profile 행을 직접 넣는다. 값은 DB 값(한글)이며 null 허용. */
	protected void insertProfile(String userId, String staminaDb, String travelStyle, String foodPref,
			String mobilityDb, String interests) {
		jdbc.update("insert into user_profile (user_id, stamina_level, travel_style, food_pref, mobility_pref,"
				+ " interests) values (?, ?, ?, ?, ?, ?)", userId, staminaDb, travelStyle, foodPref, mobilityDb,
				interests);
	}

	// ---- USR-02·03·04 호출 ----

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
}
