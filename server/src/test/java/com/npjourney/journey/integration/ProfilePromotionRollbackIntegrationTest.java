package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.journey.event.JourneyCreatedEventListener;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.user.entity.UserProfile;
import com.npjourney.user.repository.UserProfileRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 승격 트랜잭션의 롤백이 종료 트랜잭션을 되돌리지 않는다(AC-MG-P19, 통합). 실제 ProfilePromotionService 를 쓰고
 * UserProfileRepository 의 저장을 실패시켜(중복 PK 유도와 같은 DB 오류) 승격 트랜잭션만 롤백되게 한다. 이 클래스는 자기
 * 컨텍스트를 쓴다.
 */
@DisplayName("프로필 승격 롤백 격리 (통합: UserProfileRepository 저장 실패 주입)")
class ProfilePromotionRollbackIntegrationTest extends ProfilePromotionIntegrationSupport {

	private static final String SECRET_MESSAGE = "프로필-저장-비밀-메시지-c41a";

	@MockitoSpyBean
	private UserProfileRepository userProfileRepository;

	private void failProfileWrites() {
		doThrow(new DataIntegrityViolationException(SECRET_MESSAGE)).when(userProfileRepository)
				.save(any(UserProfile.class));
		doThrow(new DataIntegrityViolationException(SECRET_MESSAGE)).when(userProfileRepository)
				.saveAndFlush(any(UserProfile.class));
	}

	@Test
	@DisplayName("AC-MG-P19 승격 중 DB 오류로 승격 트랜잭션이 롤백돼도 종료 PATCH 는 200, Journey 는 종료 그대로, journey_completed 행 1개이고 프로필 행은 없다")
	void promotionRollbackDoesNotUndoTheCompletion() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		UUID id = journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, PHOTO, DB_PRIVATE_CAR);
		failProfileWrites();

		try (LogCapture logs = LogCapture.of(JourneyCreatedEventListener.class)) {
			String body = ApiJson.bodyText(completeRawChecked(owner, id));

			assertThat(body).doesNotContain(SECRET_MESSAGE);
			assertThat(statusLabelOf(id)).as("종료는 되돌려지지 않는다").isEqualTo(LABEL_COMPLETED);
			assertThat(completedEventCount(id)).isEqualTo(1);
			assertThat(countProfiles(owner.userId())).as("승격 트랜잭션은 롤백됨").isZero();
			List<ILoggingEvent> warnings = logs.events().stream().filter(entry -> entry.getLevel() == Level.WARN)
					.toList();
			assertThat(warnings).hasSize(1);
			assertThat(warnings.get(0).getFormattedMessage()).isEqualTo(
					PROMOTION_FAILED_LOG + " journeyId=" + id + " errorType=DataIntegrityViolationException");
			assertThat(logs.fullTexts()).noneMatch(line -> line.contains(SECRET_MESSAGE));
		}
	}

	@Test
	@DisplayName("AC-MG-P19 승격 실패는 고착되지 않는다: 저장이 다시 되면 다음 종료 때 전체 재계산으로 승격된다(자가 복구)")
	void nextCompletionRecoversAfterAFailedPromotion() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		failProfileWrites();
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		assertThat(countProfiles(owner.userId())).as("실패한 시도 뒤").isZero();
		reset(userProfileRepository);

		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);

		Map<String, Object> row = profileRow(owner.userId());
		assertThat(row).as("다음 종료 뒤 승격됨").isNotNull();
		assertThat(row.get("travel_style")).isEqualTo(PHOTO);
		assertThat(row.get("mobility_pref")).isEqualTo(DB_PRIVATE_CAR);
	}

	private MvcResult completeRawChecked(Caller owner, UUID id) throws Exception {
		MvcResult result = completeRaw(owner, id);
		ApiJson.successData(result, 200);
		return result;
	}
}
