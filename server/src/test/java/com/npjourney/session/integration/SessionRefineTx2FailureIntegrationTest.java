package com.npjourney.session.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;

/**
 * AC-H6(선택): tx2 의 event_log 저장이 실패하면 응답은 500 이고, tx1 반영분만 남고 tx2 반영분(적용 값, event_log)은 롤백된다.
 * Repository 프록시 spy 를 쓰므로 별도 컨텍스트로 분리했다(다른 통합 테스트에 영향을 주지 않는다).
 */
@DisplayName("SES-02 tx2 실패 (통합, AC-H6)")
class SessionRefineTx2FailureIntegrationTest extends ConditionIntegrationTestSupport {

	@MockitoSpyBean
	EventLogRepository eventLogRepository;

	@Test
	@DisplayName("AC-H6·A11 event_log 저장 실패 시 500 INTERNAL_ERROR(extractionFailed 로 바꾸지 않음), tx1 반영분(travel_style, refine_text)은 남고 tx2 반영분(적용 값, event_log)은 없다")
	void tx2FailureRollsBackOnlyTx2() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("food_pref", "한식"));
		givenExtraction(new ExtractedConditionDto(null, "부모님", null, null, null, "중식", null, null));
		doThrow(new IllegalStateException("insert failed")).when(eventLogRepository).save(any(EventLog.class));

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, "자유 텍스트", "PHOTO_FOCUS"));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		assertThat(ApiJson.bodyText(result)).doesNotContain("insert failed");
		Map<String, Object> row = sessionRow(sessionId);
		assertThat(row.get("travel_style")).as("tx1 반영분").isEqualTo("사진 위주");
		assertThat(row.get("refine_text")).as("tx1 반영분").isEqualTo("자유 텍스트");
		assertThat(row.get("companion")).as("tx2 반영분은 롤백").isNull();
		assertThat(conflictRows(sessionId)).isEmpty();
	}
}
