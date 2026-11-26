package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.ReplanReason;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * 재계획 후 Step E 호출자 타임아웃(AC-RP-S3). 타임아웃을 0.5초로 줄인 별도 컨텍스트에서 포트가 hang() 인 채로 확정한다.
 */
@TestPropertySource(properties = "app.journey.reason-timeout=PT0.5S")
@DisplayName("재계획 후 Step E 호출자 타임아웃 (통합: app.journey.reason-timeout=PT0.5S, 별도 컨텍스트)")
class ReplanStepETimeoutIntegrationTest extends ReplanIntegrationSupport {

	@Test
	@DisplayName("AC-RP-S3 포트가 응답하지 않으면 EDT-06 은 200(PENDING)이고 이어 FAILED·cause=TIMEOUT·event_log 1행, 동결 항목의 이유는 그대로이며 스텁은 인터럽트를 받는다")
	void hangingPortIsRecordedAsTimeout() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(poolWithFrozenPlaces());
		reasonGeneration.hang();

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(data.get("items").size()).isGreaterThan(2);
		reasonGeneration.awaitCalls(1);
		awaitReasonStatus(editCase.id(), "FAILED");
		List<FailureEvent> events = failureEvents(editCase.id());
		assertThat(events).hasSize(1);
		assertThat(events.get(0).payload().get("cause").stringValue()).isEqualTo("TIMEOUT");
		assertThat(events.get(0).userId()).isEqualTo(editCase.owner().userId());
		Eventually.await("스텁이 인터럽트(취소)를 받는 것", reasonGeneration::interruptCount, count -> count >= 1);
		assertThat(recommendReasonOf(editCase.id(), 1)).isEqualTo(spot(1).reasonText());
		assertThat(recommendReasonOf(editCase.id(), 2)).isEqualTo(spot(2).reasonText());
		assertThat(recommendReasonOf(editCase.id(), 3)).isNull();
	}
}
