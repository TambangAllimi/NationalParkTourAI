package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * 편집 후 Step E 실행기 포화(AC-ED-S7, S12). 풀 1·대기열 0 인 별도 컨텍스트에서 첫 편집의 Step E 가 유일한 스레드를 점유한
 * 동안 두 번째 편집을 적용한다(대기열 0 은 SynchronousQueue 라 제출이 즉시 거절된다는 가정이며, 틀리면 FAILED 가 오지 않아
 * 이 테스트가 실패해 알려 준다).
 */
@TestPropertySource(properties = { "app.journey.reason-pool-size=1", "app.journey.reason-queue-capacity=0" })
@DisplayName("편집 후 Step E 실행기 포화 (통합: reason-pool-size=1, reason-queue-capacity=0, 별도 컨텍스트)")
class JourneyEditStepESaturationIntegrationTest extends JourneyEditIntegrationSupport {

	@Test
	@DisplayName("AC-ED-S7·S12 실행기가 가득 차면 두 번째 편집도 200(PENDING)이고 FAILED·cause=EXECUTOR_REJECTED·event_log 1행이며 포트는 두 번째에 대해 호출되지 않는다. release 후 첫 번째는 DONE")
	void rejectedSubmissionIsRecordedWithoutBreakingTheEdit() throws Exception {
		EditCase first = newEditCase();
		EditCase second = newEditCase();
		ApiJson.successData(applyEdit(first.token(), first.id(), ops(addOp(spot(6), 5))), 200);
		reasonGeneration.awaitCalls(1);

		JsonNode data = ApiJson.successData(
				applyEdit(second.token(), second.id(), ops(addOp(spot(6), 5))), 200);

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(data.get("items").size()).isEqualTo(6);
		awaitReasonStatus(second.id(), "FAILED");
		List<FailureEvent> events = failureEvents(second.id());
		assertThat(events).hasSize(1);
		assertThat(events.get(0).payload().get("cause").stringValue()).isEqualTo("EXECUTOR_REJECTED");
		assertThat(events.get(0).userId()).isEqualTo(second.owner().userId());
		assertThat(reasonGeneration.count()).as("포트는 두 번째 편집에 대해 호출되지 않았다").isEqualTo(1);
		assertThat(journeyRow(first.id()).reasonStatus()).isEqualTo("PENDING");
		assertThat(failureEvents(first.id())).isEmpty();

		reasonGeneration.release();

		awaitReasonStatus(first.id(), "DONE");
		assertThat(failureEvents(first.id())).isEmpty();
	}
}
