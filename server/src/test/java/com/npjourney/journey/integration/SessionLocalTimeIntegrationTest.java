package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * 하루 중 시각(LocalTime) 컬럼 유지(AC-MG-T4, 통합). hibernate.jdbc.time_zone=UTC 때문에 9시간이 밀리지 않도록
 * SessionCondition 이 {@code @JdbcType(LocalTimeJdbcType.class)} 를 유지해야 하고, manage 변경(종료 이벤트·프로필 승격·
 * 정리기·앵커)이 세션의 이용 가능 시간을 바꾸거나 밀지 않아야 한다. DB 를 직접 읽어 확인한다.
 */
@DisplayName("세션 LocalTime 유지 (통합: DB 직접 읽기)")
class SessionLocalTimeIntegrationTest extends ProfilePromotionIntegrationSupport {

	private static final Path SESSION_CONDITION = Path
			.of("src/main/java/com/npjourney/session/entity/SessionCondition.java");

	private String timeColumn(String sessionId, String column) {
		return jdbc.queryForObject("select to_char(" + column + ", 'HH24:MI') from session_condition where session_id = ?",
				String.class, sessionId);
	}

	@Test
	@DisplayName("AC-MG-T4 SessionCondition 의 이용 가능 시간 두 필드는 @JdbcType(LocalTimeJdbcType.class) 를 유지한다(수정 없음)")
	void sessionConditionKeepsTheLocalTimeJdbcType() throws IOException {
		String source = Files.readString(SESSION_CONDITION);

		assertThat(source.split("@JdbcType\\(LocalTimeJdbcType\\.class\\)", -1).length - 1).isEqualTo(2);
	}

	@Test
	@DisplayName("AC-MG-T4 08:00~18:00 세션을 DB 에서 직접 읽으면 08:00/18:00 이고 SES-03 응답과 같다")
	void sessionTimesAreWallClockInTheDatabaseAndTheResponse() throws Exception {
		Caller owner = newGuest();
		String sessionId = promotableSession(owner.userId(), PHOTO, DB_PRIVATE_CAR);

		JsonNode data = ApiJson.successData(getSession(owner.token(), sessionId), 200);

		assertThat(timeColumn(sessionId, "available_time_start")).isEqualTo("08:00");
		assertThat(timeColumn(sessionId, "available_time_end")).isEqualTo("18:00");
		assertThat(data.get("availableTimeStart").stringValue()).isEqualTo("08:00");
		assertThat(data.get("availableTimeEnd").stringValue()).isEqualTo("18:00");
	}

	@Test
	@DisplayName("AC-MG-T4 종료 이벤트·프로필 승격을 거친 뒤에도 세션의 이용 가능 시간은 DB 와 prefill.lastSession 모두 08:00/18:00 그대로다(밀림 없음)")
	void completionAndPromotionDoNotShiftSessionTimes() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		UUID last = runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		String lastSessionId = journeyRow(last.toString()).sessionId();

		JsonNode lastSession = ApiJson.successData(getPrefill(owner.token(), owner.userId()), 200).get("lastSession");

		assertThat(profileRow(owner.userId())).as("승격이 일어났다").isNotNull();
		assertThat(timeColumn(lastSessionId, "available_time_start")).isEqualTo("08:00");
		assertThat(timeColumn(lastSessionId, "available_time_end")).isEqualTo("18:00");
		assertThat(lastSession.get("availableTimeStart").stringValue()).isEqualTo("08:00");
		assertThat(lastSession.get("availableTimeEnd").stringValue()).isEqualTo("18:00");
	}
}
