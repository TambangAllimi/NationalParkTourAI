package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.journey.service.ProfilePromotionService;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.user.policy.SessionSignal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ProfilePromotionService 를 HTTP 없이 직접 부르는 통합 테스트(AC-MG-P15·P16·P19·P22 의 DB 부분). 실제 PostgreSQL 에서
 * 신호 조회 쿼리(읽기 전용 JPQL), 프로필 생성 조건, 멱등, REQUIRES_NEW 를 확인한다.
 */
@DisplayName("ProfilePromotionService (통합: 실제 PostgreSQL, 서비스 직접 호출)")
class ProfilePromotionServiceIntegrationTest extends ProfilePromotionIntegrationSupport {

	@Autowired
	private ProfilePromotionService promotionService;
	@Autowired
	private JourneyRepository journeyRepository;
	@Autowired
	private PlatformTransactionManager transactionManager;

	// ---- P16 신호 조회 범위 (쿼리는 S2 에서 이미 있다: 회귀 보호막) ----

	@Test
	@DisplayName("AC-MG-P16 신호 조회는 해당 사용자의 COMPLETED Journey 중 세션이 있는 것의 (travelStyle, transport) 만 돌려준다")
	void signalQueryReturnsOnlyOwnCompletedJourneysWithASession() throws Exception {
		Caller owner = newGuest();
		Caller other = newGuest();
		journeyWithSession(owner.userId(), LABEL_COMPLETED, PHOTO, DB_PRIVATE_CAR);
		journeyWithSession(owner.userId(), LABEL_COMPLETED, null, DB_PUBLIC_TRANSPORT);
		journeyWithSession(owner.userId(), LABEL_PLANNING, "계획중-태그", DB_PRIVATE_CAR);
		journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, "진행중-태그", DB_PRIVATE_CAR);
		insertJourney(owner.userId(), null, LABEL_COMPLETED);
		journeyWithSession(other.userId(), LABEL_COMPLETED, "남의-태그", DB_PRIVATE_CAR);

		List<SessionSignal> signals = journeyRepository.findSessionSignalsByUserIdAndStatus(owner.userId(),
				JourneyStatus.COMPLETED);

		assertThat(signals).containsExactlyInAnyOrder(new SessionSignal(PHOTO, TransportType.PRIVATE_CAR),
				new SessionSignal(null, TransportType.PUBLIC_TRANSPORT));
	}

	// ---- P22 통합: 생성 조건·멱등 ----

	@Test
	@DisplayName("AC-MG-P22 기준 미만이면 false 이고 프로필 행을 만들지 않는다. 3회가 되면 true 로 만들고, 다시 불러도 false 이며 행은 그대로다(멱등)")
	void createsTheRowOnlyAtTheThresholdAndIsIdempotent() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);

		boolean belowThreshold = promotionService.promote(owner.userId());
		insertCompleted(owner.userId(), 1, PHOTO, DB_PRIVATE_CAR);
		boolean atThreshold = promotionService.promote(owner.userId());
		Map<String, Object> created = profileRow(owner.userId());
		boolean again = promotionService.promote(owner.userId());

		assertThat(belowThreshold).isFalse();
		assertThat(atThreshold).isTrue();
		assertThat(created).isNotNull();
		assertThat(created.get("travel_style")).isEqualTo(PHOTO);
		assertThat(created.get("mobility_pref")).isEqualTo(DB_PRIVATE_CAR);
		assertThat(again).as("같은 입력으로 다시 불러도 변화 없음").isFalse();
		assertThat(profileRow(owner.userId())).as("행도 updated_at 도 그대로").isEqualTo(created);
	}

	@Test
	@DisplayName("AC-MG-P22 기준 미만일 때 호출 전후 user_profile 행 수가 같다(프로필 행을 만들지 않는다)")
	void doesNotCreateARowBelowTheThreshold() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		int before = countRows("user_profile");

		boolean promoted = promotionService.promote(owner.userId());

		assertThat(promoted).isFalse();
		assertThat(countRows("user_profile")).isEqualTo(before);
		assertThat(countProfiles(owner.userId())).isZero();
	}

	@Test
	@DisplayName("AC-MG-P22 이미 같은 값이 반영된 프로필 행은 다시 쓰지 않는다: false 이고 updated_at 포함 행이 그대로다")
	void doesNotRewriteAnUpToDateProfile() throws Exception {
		Caller owner = newGuest();
		insertProfile(owner.userId(), "보통", PHOTO, "한식", DB_PRIVATE_CAR, "역사");
		insertCompleted(owner.userId(), 3, PHOTO, DB_PRIVATE_CAR);
		Map<String, Object> before = profileRow(owner.userId());

		boolean promoted = promotionService.promote(owner.userId());

		assertThat(promoted).isFalse();
		assertThat(profileRow(owner.userId())).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-MG-P22 이동수단이 3:3 으로 갈리면 이동수단은 승격하지 않고 태그만 승격한다")
	void tieDoesNotPromoteTheTransport() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 3, PHOTO, DB_PRIVATE_CAR);
		insertCompleted(owner.userId(), 3, PHOTO, DB_PUBLIC_TRANSPORT);

		boolean promoted = promotionService.promote(owner.userId());

		assertThat(promoted).isTrue();
		assertThat(profileRow(owner.userId()).get("travel_style")).isEqualTo(PHOTO);
		assertThat(profileRow(owner.userId()).get("mobility_pref")).isNull();
	}

	@Test
	@DisplayName("AC-MG-P22 사용자가 없으면(삭제됨) false 이고 프로필 행을 만들지 않으며 WARN 도 남기지 않는다")
	void missingUserIsFalseWithoutWarning() {
		String ghost = UUID.randomUUID().toString();

		try (LogCapture logs = LogCapture.root()) {
			boolean promoted = promotionService.promote(ghost);

			assertThat(promoted).isFalse();
			assertThat(countProfiles(ghost)).isZero();
			assertThat(logs.events()).filteredOn(entry -> entry.getLevel().isGreaterOrEqual(Level.WARN))
					.noneMatch(entry -> entry.getLoggerName().contains("ProfilePromotionService"));
		}
	}

	// ---- P19 REQUIRES_NEW ----

	@Test
	@DisplayName("AC-MG-P19 promote 는 바깥 트랜잭션과 별개의 새 트랜잭션이다: 바깥 트랜잭션을 롤백해도 승격 결과는 커밋돼 남는다")
	void promotionCommitsInItsOwnTransaction() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 3, PHOTO, DB_PRIVATE_CAR);
		TransactionTemplate outer = new TransactionTemplate(transactionManager);

		Boolean promoted = outer.execute(status -> {
			status.setRollbackOnly();
			return promotionService.promote(owner.userId());
		});

		assertThat(promoted).isTrue();
		assertThat(profileRow(owner.userId())).as("바깥 롤백과 무관하게 커밋됨").isNotNull();
		assertThat(profileRow(owner.userId()).get("travel_style")).isEqualTo(PHOTO);
	}
}
