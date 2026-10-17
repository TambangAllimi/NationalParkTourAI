package com.npjourney.journey.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
import com.npjourney.user.policy.SessionSignal;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.user.repository.UserProfileRepository;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * ProfilePromotionService.promote 의 호출 순서와 분기(AC-MG-P22, 단위). Repository 는 mock 이고 규칙(decide)은 진짜
 * 정책 함수를 쓴다. 순서: lockByUserId(비면 false) → 신호 조회 → decide → (비어 있으면 false, 프로필 접근·save 0회) →
 * 프로필 조회/생성 → applyPromotion → 바뀐 때만 save.
 */
@DisplayName("ProfilePromotionService.promote (Spring 없음: Repository mock)")
class ProfilePromotionServiceTest {

	private static final String USER_ID = "user-promotion";
	private static final String PHOTO = "사진 위주";

	private AppUserRepository appUserRepository;
	private UserProfileRepository userProfileRepository;
	private JourneyRepository journeyRepository;
	private ProfilePromotionService service;
	private AppUser user;

	@BeforeEach
	void setUp() {
		appUserRepository = mock(AppUserRepository.class);
		userProfileRepository = mock(UserProfileRepository.class);
		journeyRepository = mock(JourneyRepository.class);
		service = new ProfilePromotionService(appUserRepository, userProfileRepository, journeyRepository);
		user = AppUser.createGuest(USER_ID);
		given(appUserRepository.lockByUserId(USER_ID)).willReturn(Optional.of(user));
	}

	private static List<SessionSignal> signals(String style, TransportType transport, int times) {
		return IntStream.range(0, times).mapToObj(index -> new SessionSignal(style, transport)).toList();
	}

	private void givenSignals(List<SessionSignal> signals) {
		given(journeyRepository.findSessionSignalsByUserIdAndStatus(USER_ID, JourneyStatus.COMPLETED))
				.willReturn(signals);
	}

	// ---- 1단계: 잠금 ----

	@Test
	@DisplayName("AC-MG-P22 lockByUserId 가 비어 있으면(사용자 삭제) false 이고 신호 조회·프로필 접근이 전혀 없다")
	void returnsFalseWhenTheUserIsGone() {
		given(appUserRepository.lockByUserId(USER_ID)).willReturn(Optional.empty());

		boolean promoted = service.promote(USER_ID);

		assertThat(promoted).isFalse();
		verifyNoInteractions(journeyRepository, userProfileRepository);
	}

	// ---- 3단계: 승격할 것이 없으면 프로필을 만들지 않는다 ----

	@Test
	@DisplayName("AC-MG-P22 decide 결과가 비어 있으면 false 이고 프로필 조회·save 가 0회다(행을 만들지 않는다)")
	void doesNotTouchTheProfileWhenNothingToPromote() {
		givenSignals(signals(PHOTO, TransportType.PRIVATE_CAR, 2));

		boolean promoted = service.promote(USER_ID);

		assertThat(promoted).isFalse();
		verify(userProfileRepository, never()).findById(any());
		verify(userProfileRepository, never()).save(any());
		verify(userProfileRepository, never()).saveAndFlush(any());
	}

	@Test
	@DisplayName("AC-MG-P22 완료된 Journey 가 하나도 없으면 false 이고 프로필에 접근하지 않는다")
	void noCompletedJourneysMeansNothing() {
		givenSignals(List.of());

		assertThat(service.promote(USER_ID)).isFalse();

		verify(userProfileRepository, never()).findById(any());
		verify(userProfileRepository, never()).save(any());
	}

	// ---- 4단계: 프로필이 없으면 생성 ----

	@Test
	@DisplayName("AC-MG-P22 프로필이 없고 승격할 값이 있으면 새로 만들어 값을 채우고 save 1회, true")
	void createsTheProfileOnlyWhenThereIsSomethingToPromote() {
		givenSignals(signals(PHOTO, TransportType.PRIVATE_CAR, 3));
		given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());

		boolean promoted = service.promote(USER_ID);

		assertThat(promoted).isTrue();
		ArgumentCaptor<UserProfile> saved = ArgumentCaptor.forClass(UserProfile.class);
		verify(userProfileRepository).save(saved.capture());
		assertThat(saved.getValue().getUser()).isSameAs(user);
		assertThat(saved.getValue().getTravelStyle()).isEqualTo(PHOTO);
		assertThat(saved.getValue().getMobilityPref()).isEqualTo(TransportType.PRIVATE_CAR);
		assertThat(saved.getValue().getStaminaLevel()).isNull();
	}

	@Test
	@DisplayName("AC-MG-P22 태그만 승격할 때도(이동수단이 갈림) 프로필이 없으면 생성하고 이동수단은 비워 둔다")
	void createsWithTagsOnly() {
		givenSignals(IntStream.range(0, 4)
				.mapToObj(index -> new SessionSignal(PHOTO, index % 2 == 0 ? TransportType.PRIVATE_CAR
						: TransportType.PUBLIC_TRANSPORT)).toList());
		given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());

		boolean promoted = service.promote(USER_ID);

		assertThat(promoted).isTrue();
		ArgumentCaptor<UserProfile> saved = ArgumentCaptor.forClass(UserProfile.class);
		verify(userProfileRepository).save(saved.capture());
		assertThat(saved.getValue().getTravelStyle()).isEqualTo(PHOTO);
		assertThat(saved.getValue().getMobilityPref()).isNull();
	}

	// ---- 5단계: 기존 프로필 ----

	@Test
	@DisplayName("AC-MG-P22 기존 프로필이 있으면 기존 값을 보존한 채 없는 값만 더하고 바뀐 때 save 1회, true")
	void updatesAnExistingProfileWithoutOverwriting() {
		UserProfile existing = UserProfile.create(user);
		existing.update(StaminaLevel.LIGHT, "힐링", "한식", TransportType.PUBLIC_TRANSPORT, "역사");
		givenSignals(signals(PHOTO, TransportType.PRIVATE_CAR, 3));
		given(userProfileRepository.findById(USER_ID)).willReturn(Optional.of(existing));

		boolean promoted = service.promote(USER_ID);

		assertThat(promoted).isTrue();
		assertThat(existing.getTravelStyle()).isEqualTo("힐링,사진 위주");
		assertThat(existing.getMobilityPref()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
		assertThat(existing.getStaminaLevel()).isEqualTo(StaminaLevel.LIGHT);
		verify(userProfileRepository).save(existing);
	}

	@Test
	@DisplayName("AC-MG-P22 멱등: 이미 반영돼 변화가 없으면 false 이고 save 0회다")
	void doesNotSaveWhenNothingChanged() {
		UserProfile existing = UserProfile.create(user);
		existing.update(null, PHOTO, null, TransportType.PRIVATE_CAR, null);
		givenSignals(signals(PHOTO, TransportType.PRIVATE_CAR, 3));
		given(userProfileRepository.findById(USER_ID)).willReturn(Optional.of(existing));

		boolean promoted = service.promote(USER_ID);

		assertThat(promoted).isFalse();
		assertThat(existing.getTravelStyle()).isEqualTo(PHOTO);
		verify(userProfileRepository, never()).save(any());
		verify(userProfileRepository, never()).saveAndFlush(any());
	}

	// ---- 순서·인자 ----

	@Test
	@DisplayName("AC-MG-P22 호출 순서: lockByUserId → 신호 조회(COMPLETED) → 프로필 조회 → save")
	void callsFollowTheContractOrder() {
		givenSignals(signals(PHOTO, TransportType.PRIVATE_CAR, 3));
		given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());

		service.promote(USER_ID);

		InOrder order = inOrder(appUserRepository, journeyRepository, userProfileRepository);
		order.verify(appUserRepository).lockByUserId(USER_ID);
		order.verify(journeyRepository).findSessionSignalsByUserIdAndStatus(USER_ID, JourneyStatus.COMPLETED);
		order.verify(userProfileRepository).findById(USER_ID);
		order.verify(userProfileRepository).save(any(UserProfile.class));
	}

	@Test
	@DisplayName("AC-MG-P22 집계 대상은 해당 사용자의 COMPLETED 상태 Journey 의 세션 신호다(다른 상태로 조회하지 않는다)")
	void queriesOnlyCompletedJourneysOfTheUser() {
		givenSignals(List.of());

		service.promote(USER_ID);

		verify(journeyRepository).findSessionSignalsByUserIdAndStatus(USER_ID, JourneyStatus.COMPLETED);
		verify(journeyRepository, never()).findSessionSignalsByUserIdAndStatus(any(), eq(JourneyStatus.IN_PROGRESS));
		verify(journeyRepository, never()).findSessionSignalsByUserIdAndStatus(any(), eq(JourneyStatus.PLANNING));
	}

	// ---- 트랜잭션 ----

	@Test
	@DisplayName("AC-MG-P22 promote 는 @Transactional(propagation=REQUIRES_NEW, readOnly=false) 이고 클래스 기본은 readOnly=true 다")
	void promoteIsARequiresNewWriteTransaction() throws NoSuchMethodException {
		Method promote = ProfilePromotionService.class.getMethod("promote", String.class);

		Transactional onMethod = promote.getAnnotation(Transactional.class);
		Transactional onClass = ProfilePromotionService.class.getAnnotation(Transactional.class);

		assertThat(onMethod).isNotNull();
		assertThat(onMethod.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
		assertThat(onMethod.readOnly()).isFalse();
		assertThat(onClass).isNotNull();
		assertThat(onClass.readOnly()).isTrue();
		assertThat(promote.getReturnType()).isEqualTo(boolean.class);
	}
}
