package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.journey.event.JourneyCreatedEventListener;
import com.npjourney.journey.service.ProfilePromotionService;
import com.npjourney.pipeline.orchestration.LogCapture;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 승격 실패가 종료 응답을 깨지 않는다(AC-MG-P18, 통합). 승격 서비스를 예외를 던지는 Mockito 빈으로 대체한다. 이 클래스는
 * 자기 컨텍스트를 쓰므로 다른 종료 테스트에 영향이 없다.
 */
@DisplayName("프로필 승격 실패 격리 (통합: ProfilePromotionService 가 예외를 던지는 컨텍스트)")
class ProfilePromotionFailureIntegrationTest extends ProfilePromotionIntegrationSupport {

	private static final String SECRET_MESSAGE = "승격-서비스-비밀-메시지-5d0e";

	@MockitoBean
	private ProfilePromotionService profilePromotionService;

	private static List<ILoggingEvent> warnings(LogCapture logs) {
		return logs.events().stream().filter(entry -> entry.getLevel() == Level.WARN).toList();
	}

	@Test
	@DisplayName("AC-MG-P18 승격 서비스가 예외를 던져도 종료 PATCH 는 200, Journey 는 종료, journey_completed 행 1개, 프로필 불변이고 WARN journey.profile_promotion.failed journeyId=… errorType=… 가 남는다(예외 메시지·userId 없음)")
	void completionSucceedsWhenPromotionThrows() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		UUID id = journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, PHOTO, DB_PRIVATE_CAR);
		doThrow(new IllegalStateException(SECRET_MESSAGE)).when(profilePromotionService).promote(any());

		try (LogCapture logs = LogCapture.of(JourneyCreatedEventListener.class)) {
			MvcResult result = completeRaw(owner, id);

			ApiJson.successData(result, 200);
			assertThat(ApiJson.bodyText(result)).doesNotContain(SECRET_MESSAGE);
			assertThat(statusLabelOf(id)).isEqualTo(LABEL_COMPLETED);
			assertThat(completedEventCount(id)).as("journey_completed 행").isEqualTo(1);
			assertThat(countProfiles(owner.userId())).as("프로필 불변").isZero();
			verify(profilePromotionService, times(1)).promote(owner.userId());
			List<ILoggingEvent> warnings = warnings(logs);
			assertThat(warnings).hasSize(1);
			assertThat(warnings.get(0).getFormattedMessage())
					.isEqualTo(PROMOTION_FAILED_LOG + " journeyId=" + id + " errorType=IllegalStateException");
			for (String text : logs.fullTexts().stream().filter(line -> line.contains(PROMOTION_FAILED_LOG)).toList()) {
				assertThat(text).doesNotContain(SECRET_MESSAGE).doesNotContain(owner.userId());
			}
		}
	}

	@Test
	@DisplayName("AC-MG-P18 승격이 계속 실패해도 이후 종료도 각각 200 이고 종료 이벤트 행은 Journey 마다 정확히 1개다")
	void everyCompletionStaysSuccessful() throws Exception {
		Caller owner = newGuest();
		doThrow(new IllegalStateException(SECRET_MESSAGE)).when(profilePromotionService).promote(any());
		UUID first = journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, PHOTO, DB_PRIVATE_CAR);
		UUID second = journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, PHOTO, DB_PRIVATE_CAR);

		complete(owner, first);
		complete(owner, second);

		assertThat(statusLabelOf(first)).isEqualTo(LABEL_COMPLETED);
		assertThat(statusLabelOf(second)).isEqualTo(LABEL_COMPLETED);
		assertThat(completedEventCount(first)).isEqualTo(1);
		assertThat(completedEventCount(second)).isEqualTo(1);
		verify(profilePromotionService, times(2)).promote(owner.userId());
	}

	@Test
	@DisplayName("AC-MG-P21 승격은 종료가 커밋된 뒤에만 불린다: promote 가 실행되는 순간 다른 커넥션에서 보면 Journey 는 이미 종료이고 journey_completed 행이 있다")
	void promotionRunsOnlyAfterTheCompletionIsCommitted() throws Exception {
		Caller owner = newGuest();
		UUID id = journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, PHOTO, DB_PRIVATE_CAR);
		AtomicReference<String> statusSeenByPromotion = new AtomicReference<>();
		AtomicInteger eventsSeenByPromotion = new AtomicInteger(-1);
		doAnswer(invocation -> {
			statusSeenByPromotion.set(statusLabelOf(id));
			eventsSeenByPromotion.set(completedEventCount(id));
			return false;
		}).when(profilePromotionService).promote(any());

		complete(owner, id);

		verify(profilePromotionService, times(1)).promote(owner.userId());
		assertThat(statusSeenByPromotion.get()).as("promote 시점에 이미 커밋된 상태").isEqualTo(LABEL_COMPLETED);
		assertThat(eventsSeenByPromotion.get()).as("promote 시점에 이미 커밋된 이벤트 행").isEqualTo(1);
	}

	@Test
	@DisplayName("AC-MG-P21 시작 전이·건너뛰기·재종료(409)·남의 Journey(403)·없는 Journey(404) 에서는 승격을 호출하지 않는다")
	void nonCompletingOrRejectedRequestsNeverPromote() throws Exception {
		Caller owner = newGuest();
		Caller stranger = newGuest();
		UUID planning = journeyWithSession(owner.userId(), LABEL_PLANNING, PHOTO, DB_PRIVATE_CAR);
		UUID running = journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, PHOTO, DB_PRIVATE_CAR);
		UUID done = journeyWithSession(owner.userId(), LABEL_COMPLETED, PHOTO, DB_PRIVATE_CAR);

		assertThat(httpStatusOf(patchStatusTo(owner.token(), planning.toString(), "COMPLETED"))).as("건너뛰기").isEqualTo(409);
		assertThat(httpStatusOf(patchStatusTo(owner.token(), done.toString(), "COMPLETED"))).as("재종료").isEqualTo(409);
		assertThat(httpStatusOf(patchStatusTo(stranger.token(), running.toString(), "COMPLETED"))).as("남의 Journey")
				.isEqualTo(403);
		assertThat(httpStatusOf(patchStatusTo(owner.token(), UUID.randomUUID().toString(), "COMPLETED")))
				.as("없는 Journey").isEqualTo(404);
		Caller starter = newGuest();
		UUID notStarted = journeyWithSession(starter.userId(), LABEL_PLANNING, PHOTO, DB_PRIVATE_CAR);
		assertThat(httpStatusOf(patchStatusTo(starter.token(), notStarted.toString(), "IN_PROGRESS"))).as("시작 전이")
				.isEqualTo(200);

		verify(profilePromotionService, never()).promote(any());
	}
}
