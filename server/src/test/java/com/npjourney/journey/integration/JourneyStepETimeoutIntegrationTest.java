package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.journey.integration.JourneyPortStubs.ScriptableReasonGeneration.ReasonCall;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * Step E 호출자 타임아웃(AC-JR-A6). 호출자 타임아웃을 0.5초로 줄인 별도 컨텍스트에서 포트가 {@code hang()} 인 채로
 * JRN-01 을 호출한다.
 */
@TestPropertySource(properties = "app.journey.reason-timeout=PT0.5S")
@DisplayName("Step E 호출자 타임아웃 (통합: app.journey.reason-timeout=PT0.5S, 별도 컨텍스트)")
class JourneyStepETimeoutIntegrationTest extends JourneyIntegrationSupport {

	private static final Duration TIMEOUT = Duration.ofMillis(500);

	@Test
	@DisplayName("AC-JR-A6 포트가 응답하지 않으면 201 은 타임아웃을 기다리지 않고 돌아오고, FAILED·cause=TIMEOUT·event_log 1행이 남으며 스텁은 인터럽트(취소)를 받는다. 이어 새 Journey 는 DONE 까지 간다")
	void hangingPortIsCancelledAndRecordedAsTimeout() throws Exception {
		// 워밍업: 첫 요청의 클래스 로딩이 "타임아웃을 기다리지 않았다" 판정에 섞이지 않게 한 번 정상 흐름을 돌린다.
		reasonGeneration.release();
		awaitReasonStatus(createFullJourney().journeyId(), "DONE");
		reasonGeneration.reset();

		reasonGeneration.hang();

		NewJourney created = createFullJourney();
		long respondedAt = System.nanoTime();

		assertThat(created.data().get("reasonStatus").stringValue()).isEqualTo("PENDING");
		ReasonCall call = reasonGeneration.awaitCalls(1).get(0);
		assertThat(Duration.ofNanos(respondedAt - call.enteredAtNanos()))
				.as("응답은 포트 호출 진입 후 타임아웃(0.5초) 안에 돌아왔다(타임아웃을 기다리지 않았다)").isLessThan(TIMEOUT);
		awaitReasonStatus(created.journeyId(), "FAILED");
		assertSingleFailureEvent(created, "TIMEOUT");
		assertThat(itemRows(created.journeyId())).extracting(ItemRow::recommendReason).containsOnlyNulls();
		Eventually.await("스텁이 인터럽트(취소)를 받는 것", reasonGeneration::interruptCount, count -> count >= 1);

		reasonGeneration.respondWith(JourneyPortStubs.ScriptableReasonGeneration::defaultReasons);
		reasonGeneration.release();
		NewJourney next = createFullJourney();

		awaitReasonStatus(next.journeyId(), "DONE");
		assertThat(itemRows(next.journeyId())).extracting(ItemRow::recommendReason)
				.containsExactly("이유-1", "이유-2", "이유-3");
		assertThat(failureEvents(next.journeyId())).isEmpty();
	}
}
