package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.journey.recovery.StalePendingReasonSweeper;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 정리기의 실행 시점(AC-MG-S6 통합)과 시계 빈(AC-MG-S8 통합). sweep() 은 스텁해 두어 이 테스트가 공유 DB 의 다른 행을
 * 건드리지 않는다. 정리 동작 자체는 {@link StalePendingSweepIntegrationTest} 가 본다.
 */
@DisplayName("PENDING 정리기 기동 연결 (통합: ApplicationReadyEvent 발행, 스파이)")
class StalePendingSweepStartupIntegrationTest extends ManageIntegrationSupport {

	@MockitoSpyBean
	private StalePendingReasonSweeper sweeper;

	@Autowired
	private ConfigurableApplicationContext context;

	@Test
	@DisplayName("AC-MG-S6 ApplicationReadyEvent 를 발행하면 sweep() 이 정확히 1회 실행된다")
	void applicationReadyEventRunsSweepExactlyOnce() {
		doReturn(0).when(sweeper).sweep();
		clearInvocations(sweeper);

		context.publishEvent(new ApplicationReadyEvent(new SpringApplication(Object.class), new String[0], context,
				Duration.ZERO));

		verify(sweeper, times(1)).sweep();
	}

	@Test
	@DisplayName("AC-MG-S6 ApplicationReadyEvent 가 아닌 다른 이벤트로는 sweep() 이 실행되지 않는다")
	void otherEventsDoNotTriggerTheSweep() {
		doReturn(0).when(sweeper).sweep();
		clearInvocations(sweeper);

		context.publishEvent("다른 이벤트");

		verify(sweeper, times(0)).sweep();
	}

	@Test
	@DisplayName("AC-MG-S8 컨텍스트에 Clock 빈은 1개뿐이고 정리기가 그것을 쓴다(새 Clock 빈 없음)")
	void contextHasASingleClockBean() {
		assertThat(context.getBeansOfType(Clock.class)).hasSize(1);
		assertThat(context.getBeansOfType(StalePendingReasonSweeper.class)).hasSize(1);
	}
}
