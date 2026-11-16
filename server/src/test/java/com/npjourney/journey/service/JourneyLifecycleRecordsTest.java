package com.npjourney.journey.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.record.entity.EventLog;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

/**
 * JourneyLifecycleRecords.journeyCompleted(AC-MG-E8). payload 는 jsonb 라 DB 에서는 키 순서가 보존되지 않으므로,
 * 키 순서·공백·타입이 정확한 문자열은 이 생성 함수의 단위 테스트가 확인한다. Spring 없음.
 */
@DisplayName("JourneyLifecycleRecords 종료 이벤트 행 생성 (Spring 없음)")
class JourneyLifecycleRecordsTest {

	private static final UUID JOURNEY_ID = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");
	private static final String USER_ID = "user-lifecycle";
	private static final String SESSION_ID = "session-lifecycle";

	@Test
	@DisplayName("AC-MG-E8 eventType 은 journey_completed 이고 userId·sessionId·journeyId 컬럼은 인자 그대로다")
	void fillsColumnsFromArguments() {
		EventLog log = JourneyLifecycleRecords.journeyCompleted(USER_ID, SESSION_ID, JOURNEY_ID, 2, 5);

		assertThat(JourneyLifecycleRecords.JOURNEY_COMPLETED_EVENT_TYPE).isEqualTo("journey_completed");
		assertThat(log.getEventType()).isEqualTo("journey_completed");
		assertThat(log.getUserId()).isEqualTo(USER_ID);
		assertThat(log.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(log.getJourneyId()).isEqualTo(JOURNEY_ID);
	}

	@Test
	@DisplayName("AC-MG-E8 payload 문자열이 정확히 {\"journeyId\":\"<uuid>\",\"completedItemCount\":2,\"totalItemCount\":5} 이다(키 순서·공백 없음·타입)")
	void payloadStringIsExact() {
		EventLog log = JourneyLifecycleRecords.journeyCompleted(USER_ID, SESSION_ID, JOURNEY_ID, 2, 5);

		assertThat(log.getPayload()).isEqualTo(
				"{\"journeyId\":\"7c9e6679-7425-40de-944b-e07fc1f90ae7\",\"completedItemCount\":2,\"totalItemCount\":5}");
		JsonNode payload = ApiJson.parse(log.getPayload());
		assertThat(payload.get("journeyId").isString()).isTrue();
		assertThat(payload.get("completedItemCount").isNumber()).isTrue();
		assertThat(payload.get("totalItemCount").isNumber()).isTrue();
	}

	@Test
	@DisplayName("AC-MG-E8 sessionIdOrNull 이 null 이어도 행이 만들어지고 session_id 는 null, payload 형식은 같다")
	void allowsNullSessionId() {
		EventLog log = JourneyLifecycleRecords.journeyCompleted(USER_ID, null, JOURNEY_ID, 0, 0);

		assertThat(log.getSessionId()).isNull();
		assertThat(log.getPayload()).isEqualTo(
				"{\"journeyId\":\"7c9e6679-7425-40de-944b-e07fc1f90ae7\",\"completedItemCount\":0,\"totalItemCount\":0}");
	}

	@ParameterizedTest(name = "[{index}] {0}/{1}")
	@CsvSource({ "0,0", "0,7", "3,3", "12,40" })
	@DisplayName("AC-MG-E8 두 개수는 따옴표 없는 JSON 숫자로 그대로 들어간다")
	void countsAreWrittenAsPlainNumbers(int completed, int total) {
		EventLog log = JourneyLifecycleRecords.journeyCompleted(USER_ID, SESSION_ID, JOURNEY_ID, completed, total);

		assertThat(log.getPayload()).contains("\"completedItemCount\":" + completed + ",")
				.endsWith("\"totalItemCount\":" + total + "}");
	}

	@Test
	@DisplayName("AC-MG-E8 payload 에는 사용자 식별 값·세션 id 가 들어가지 않는다(키는 journeyId·completedItemCount·totalItemCount 뿐)")
	void payloadHasNoUserOrSessionIdentifiers() {
		EventLog log = JourneyLifecycleRecords.journeyCompleted(USER_ID, SESSION_ID, JOURNEY_ID, 1, 2);

		assertThat(log.getPayload()).doesNotContain(USER_ID).doesNotContain(SESSION_ID);
		assertThat(ApiJson.keys(ApiJson.parse(log.getPayload())))
				.containsExactly("completedItemCount", "journeyId", "totalItemCount");
	}
}
