package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * Step E 실행기 포화(AC-JR-A7). 풀 1·대기열 0 인 별도 컨텍스트에서 첫 Journey 의 Step E 가 유일한 스레드를 점유한 동안
 * 두 번째 JRN-01 을 호출한다. 대기열 0 은 SynchronousQueue 이므로 두 번째 제출은 즉시 거절된다는 가정이다
 * (가정이 틀리면 두 번째 작업이 대기하게 되어 FAILED 가 오지 않으므로 이 테스트가 실패해 알려 준다).
 */
@TestPropertySource(properties = { "app.journey.reason-pool-size=1", "app.journey.reason-queue-capacity=0" })
@DisplayName("Step E 실행기 포화 (통합: reason-pool-size=1, reason-queue-capacity=0, 별도 컨텍스트)")
class JourneyStepESaturationIntegrationTest extends JourneyIntegrationSupport {

	@Test
	@DisplayName("AC-JR-A7 실행기가 가득 차면 두 번째 JRN-01 은 201(PENDING)이고 FAILED·cause=EXECUTOR_REJECTED·event_log 1행이며 포트는 두 번째에 대해 호출되지 않는다. release 후 첫 번째는 DONE")
	void rejectedSubmissionIsRecordedAsFailedWithoutBreakingCreation() throws Exception {
		NewJourney first = createFullJourney();
		reasonGeneration.awaitCalls(1);

		NewJourney second = createFullJourney();

		JsonNode secondData = second.data();
		assertThat(secondData.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(secondData.get("items").size()).isEqualTo(3);
		awaitReasonStatus(second.journeyId(), "FAILED");
		assertSingleFailureEvent(second, "EXECUTOR_REJECTED");
		assertThat(itemRows(second.journeyId())).extracting(ItemRow::recommendReason).containsOnlyNulls();
		assertThat(reasonGeneration.count()).as("포트는 두 번째 Journey 에 대해 호출되지 않았다").isEqualTo(1);
		assertThat(journeyRow(first.journeyId()).reasonStatus()).isEqualTo("PENDING");
		assertThat(failureEvents(first.journeyId())).isEmpty();

		reasonGeneration.release();

		awaitReasonStatus(first.journeyId(), "DONE");
		assertThat(reasonGeneration.count()).isEqualTo(1);
		assertThat(failureEvents(first.journeyId())).isEmpty();
	}
}
