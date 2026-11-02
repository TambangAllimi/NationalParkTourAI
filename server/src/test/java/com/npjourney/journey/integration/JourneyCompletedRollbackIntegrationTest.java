package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.service.JourneyCompletedEvent;
import com.npjourney.journey.service.ProfilePromotionService;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 종료 이벤트와 상태 전이가 같은 트랜잭션임을 증명한다(AC-MG-E5). 테스트 전용 BEFORE_COMMIT 리스너가 종료 이벤트를 받으면
 * 예외를 던져 커밋을 실패시킨다: 상태 변경도, journey_completed 행도, 커밋 후 프로필 승격 호출도 없어야 한다.
 * 이 리스너는 테스트 소스에만 있고(main 스캔 규칙과 무관) 이 클래스의 컨텍스트에만 등록된다.
 */
@Import(JourneyCompletedRollbackIntegrationTest.FailingBeforeCommit.class)
@DisplayName("종료 이벤트 롤백 (통합: BEFORE_COMMIT 에서 커밋 실패 주입)")
class JourneyCompletedRollbackIntegrationTest extends ManageIntegrationSupport {

	/** 종료 이벤트를 받을 때마다 커밋 직전에 실패한다. */
	public static class FailingBeforeCommitListener {

		static final AtomicInteger INVOCATIONS = new AtomicInteger();

		@TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
		public void failBeforeCommit(JourneyCompletedEvent event) {
			INVOCATIONS.incrementAndGet();
			throw new IllegalStateException("의도된 커밋 직전 실패");
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	public static class FailingBeforeCommit {

		@Bean
		FailingBeforeCommitListener failingBeforeCommitListener() {
			return new FailingBeforeCommitListener();
		}
	}

	@MockitoBean
	private ProfilePromotionService profilePromotionService;

	@Autowired
	private FailingBeforeCommitListener failingListener;

	@BeforeEach
	void resetInvocations() {
		FailingBeforeCommitListener.INVOCATIONS.set(0);
	}

	@Test
	@DisplayName("AC-MG-E5 종료 요청의 커밋이 실패하면 500 INTERNAL_ERROR, Journey 는 진행중 그대로, journey_completed 행 0개, 프로필 승격 호출 0회다 — 상태 변경과 이벤트는 같은 트랜잭션")
	void failedCommitLeavesNeitherStatusChangeNorEventRow() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID id = insertJourney(owner.userId(), sessionId, LABEL_IN_PROGRESS, 3, 1);

		MvcResult result = patchStatusTo(owner.token(), id.toString(), "COMPLETED");

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		assertThat(failingListener).isNotNull();
		assertThat(FailingBeforeCommitListener.INVOCATIONS.get()).as("종료 이벤트가 트랜잭션 안에서 발행되었다").isEqualTo(1);
		assertThat(statusLabelOf(id)).as("롤백되어 진행중 그대로").isEqualTo(LABEL_IN_PROGRESS);
		assertThat(completedEventCount(id)).as("롤백되어 journey_completed 행 없음").isZero();
		verify(profilePromotionService, never()).promote(any());
	}

	@Test
	@DisplayName("AC-MG-E5 시작 전이는 종료 이벤트를 발행하지 않으므로 BEFORE_COMMIT 실패 리스너가 호출되지 않고 200 이다")
	void startTransitionDoesNotPublishTheCompletedEvent() throws Exception {
		Caller owner = newGuest();
		UUID id = insertJourney(owner.userId(), null, LABEL_PLANNING);

		ApiJson.successData(patchStatusTo(owner.token(), id.toString(), "IN_PROGRESS"), 200);

		assertThat(FailingBeforeCommitListener.INVOCATIONS.get()).isZero();
		assertThat(statusLabelOf(id)).isEqualTo(LABEL_IN_PROGRESS);
		verify(profilePromotionService, never()).promote(any());
	}
}
