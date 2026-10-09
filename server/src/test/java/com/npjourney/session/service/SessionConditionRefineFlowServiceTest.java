package com.npjourney.session.service;

import static com.npjourney.auth.support.BusinessAssertions.assertBusiness;
import static com.npjourney.session.support.ConditionFixtures.formCondition;
import static com.npjourney.session.support.SessionFixtures.fullRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.dto.RefineInputResult;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.dto.SessionPrefillResponseDto;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.policy.ConditionConflict;
import com.npjourney.session.policy.ConditionMergeResult;
import com.npjourney.session.policy.QuickAnswer;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.theme.repository.ThemeCardRepository;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.user.repository.UserProfileRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;

@ExtendWith(MockitoExtension.class)
@DisplayName("SessionConditionService 단위 테스트: SES-02 tx1·tx2, USR-04 prefill (Repository·CurrentUserProvider mock)")
class SessionConditionRefineFlowServiceTest {

	private static final String USER_ID = "user-a";
	private static final String SESSION_ID = "session-1";
	private static final OffsetDateTime UPDATED_AT = OffsetDateTime.parse("2026-10-09T10:30:00+09:00");

	@Mock
	SessionConditionRepository sessionConditionRepository;
	@Mock
	AppUserRepository appUserRepository;
	@Mock
	ThemeCardRepository themeCardRepository;
	@Mock
	CurrentUserProvider currentUserProvider;
	@Mock
	UserProfileRepository userProfileRepository;
	@Mock
	EventLogRepository eventLogRepository;

	@InjectMocks
	SessionConditionService service;

	private final AppUser owner = AppUser.createGuest(USER_ID);

	/** 폼 값이 있는 본인 세션. travelStyle·restLevel·refineText 는 비어 있다. */
	private SessionCondition ownedFormSession() {
		SessionCondition session = SessionCondition.create(SESSION_ID, owner);
		session.applyForm(fullRequest(null), null);
		return session;
	}

	private void givenOwnedSession(SessionCondition session) {
		given(sessionConditionRepository.findById(SESSION_ID)).willReturn(Optional.of(session));
	}

	private UserProfile profileWithValues() {
		UserProfile profile = UserProfile.create(owner);
		profile.update(StaminaLevel.LIGHT, "힐링,사진", "한식", TransportType.PRIVATE_CAR, "역사,문화,사진");
		ReflectionTestUtils.setField(profile, "userId", USER_ID);
		ReflectionTestUtils.setField(profile, "updatedAt", UPDATED_AT);
		return profile;
	}

	// ---- tx1: applyRefineInput

	@Nested
	@DisplayName("applyRefineInput (SES-02 tx1)")
	class ApplyRefineInput {

		@Test
		@DisplayName("AC-G3·G10 세션이 없으면 SESSION_NOT_FOUND 이고 assertOwner 를 호출하지 않는다")
		void rejectsMissingSession() {
			given(sessionConditionRepository.findById(SESSION_ID)).willReturn(Optional.empty());

			assertBusiness(() -> service.applyRefineInput(SESSION_ID, List.of(QuickAnswer.PHOTO_FOCUS), "text"),
					ErrorCode.SESSION_NOT_FOUND);

			verify(currentUserProvider, never()).assertOwner(any());
			verify(sessionConditionRepository, times(1)).findById(SESSION_ID);
		}

		@Test
		@DisplayName("AC-G2·G10 남의 세션이면 FORBIDDEN 이고 칩·텍스트가 반영되지 않는다")
		void forbiddenLeavesSessionUntouched() {
			SessionCondition session = ownedFormSession();
			givenOwnedSession(session);
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner(USER_ID);

			assertBusiness(() -> service.applyRefineInput(SESSION_ID,
					List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.REST_OFTEN), "텍스트"), ErrorCode.FORBIDDEN);

			assertThat(session.getTravelStyle()).isNull();
			assertThat(session.getRestLevel()).isNull();
			assertThat(session.getRefineText()).isNull();
			verify(sessionConditionRepository, times(1)).findById(SESSION_ID);
			verify(currentUserProvider, times(1)).assertOwner(USER_ID);
		}

		@Test
		@DisplayName("AC-G9 소유자가 NULL 인 세션은 assertOwner(null) 로 검사한다")
		void checksNullOwner() {
			given(sessionConditionRepository.findById(SESSION_ID))
					.willReturn(Optional.of(SessionCondition.create(SESSION_ID, null)));
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner(null);

			assertBusiness(() -> service.applyRefineInput(SESSION_ID, List.of(), null), ErrorCode.FORBIDDEN);
		}

		@Test
		@DisplayName("AC-C1 칩만 있으면 칩을 반영하고 refineText 는 건드리지 않으며, 응답과 스냅샷에 칩 반영 값이 있다")
		void appliesChipsOnly() {
			SessionCondition session = ownedFormSession();
			givenOwnedSession(session);

			RefineInputResult result = service.applyRefineInput(SESSION_ID,
					List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.REST_OFTEN), null);

			assertThat(session.getTravelStyle()).isEqualTo("사진 위주");
			assertThat(session.getRestLevel()).isEqualTo(RestLevel.OFTEN);
			assertThat(session.getRefineText()).isNull();
			assertThat(result.response()).isEqualTo(SessionConditionResponseDto.from(session));
			assertThat(result.response().travelStyle()).isEqualTo("사진 위주");
			assertThat(result.response().restLevel()).isEqualTo(RestLevel.OFTEN);
			assertThat(result.currentCondition()).isEqualTo(new ExtractedConditionDto(ParkName.NAEJANGSAN, "부모님",
					DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, WalkLevel.NORMAL, "한식", "사진 위주",
					RestLevel.OFTEN));
			verify(currentUserProvider, times(1)).assertOwner(USER_ID);
		}

		@Test
		@DisplayName("AC-C12 칩과 userText 가 있으면 둘 다 반영하고 refineText 는 원문 그대로다")
		void appliesChipsAndRefineText() {
			SessionCondition session = ownedFormSession();
			givenOwnedSession(session);

			RefineInputResult result = service.applyRefineInput(SESSION_ID, List.of(QuickAnswer.QUIET_SCENERY),
					"  가나다 ");

			assertThat(session.getTravelStyle()).isEqualTo("경치는 한적");
			assertThat(session.getRefineText()).isEqualTo("  가나다 ");
			assertThat(result.currentCondition().travelStyle()).isEqualTo("경치는 한적");
		}

		@Test
		@DisplayName("AC-D3 스냅샷은 칩 반영 후 현재 조건이며 값 없는 필드는 null 이다")
		void snapshotIsConditionAfterChips() {
			SessionCondition session = SessionCondition.create(SESSION_ID, owner);
			session.applyForm(fullRequest(null), null);
			ReflectionTestUtils.setField(session, "durationType", null);
			ReflectionTestUtils.setField(session, "transport", null);
			ReflectionTestUtils.setField(session, "maxWalkLevel", null);
			givenOwnedSession(session);

			RefineInputResult result = service.applyRefineInput(SESSION_ID,
					List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.REST_OFTEN), "텍스트");

			ExtractedConditionDto current = result.currentCondition();
			assertThat(current).isNotNull();
			assertThat(current.travelStyle()).isEqualTo("사진 위주");
			assertThat(current.restLevel()).isEqualTo(RestLevel.OFTEN);
			assertThat(current.region()).isEqualTo(ParkName.NAEJANGSAN);
			assertThat(current.companion()).isEqualTo("부모님");
			assertThat(current.foodPref()).isEqualTo("한식");
			assertThat(current.durationType()).isNull();
			assertThat(current.transport()).isNull();
			assertThat(current.maxWalkLevel()).isNull();
		}

		@Test
		@DisplayName("빈 세션 + 칩 없음이면 스냅샷은 ExtractedConditionDto.empty() 와 equals (AC-D3)")
		void emptySessionSnapshotIsEmpty() {
			givenOwnedSession(SessionCondition.create(SESSION_ID, owner));

			RefineInputResult result = service.applyRefineInput(SESSION_ID, List.of(), "텍스트");

			assertThat(result.currentCondition()).isEqualTo(ExtractedConditionDto.empty());
		}

		@Test
		@DisplayName("AC-C9 foodPref 칩은 폼 값이 있으면 무시하고 비어 있을 때만 채운다")
		void foodPrefChipDoesNotOverwriteForm() {
			SessionCondition withFood = SessionCondition.create(SESSION_ID, owner);
			ReflectionTestUtils.setField(withFood, "foodPref", "중식");
			givenOwnedSession(withFood);

			RefineInputResult kept = service.applyRefineInput(SESSION_ID, List.of(QuickAnswer.LUNCH_KOREAN), null);

			assertThat(kept.response().foodPref()).isEqualTo("중식");
			assertThat(withFood.getFoodPref()).isEqualTo("중식");
		}

		@Test
		@DisplayName("AC-B10 userText 가 공백이면 기존 refineText 를 건드리지 않는다")
		void blankTextKeepsRefineText() {
			SessionCondition session = ownedFormSession();
			ReflectionTestUtils.setField(session, "refineText", "이전 입력");
			givenOwnedSession(session);

			service.applyRefineInput(SESSION_ID, List.of(), "   ");

			assertThat(session.getRefineText()).isEqualTo("이전 입력");
		}

		@Test
		@DisplayName("AC-C4·C7 칩 없음·SKIP_TODAY 만이면 세션이 그대로이고 응답은 세션 값과 같다")
		void noEffectInputLeavesSessionAsIs() {
			SessionCondition session = ownedFormSession();
			SessionConditionResponseDto before = SessionConditionResponseDto.from(session);
			givenOwnedSession(session);

			RefineInputResult none = service.applyRefineInput(SESSION_ID, List.of(), null);
			RefineInputResult skip = service.applyRefineInput(SESSION_ID, List.of(QuickAnswer.SKIP_TODAY), null);

			assertThat(none.response()).isEqualTo(before);
			assertThat(skip.response()).isEqualTo(before);
			assertThat(none.currentCondition()).isEqualTo(formCondition());
			assertThat(skip.currentCondition()).isEqualTo(formCondition());
		}
	}

	// ---- tx2: applyExtractionResult

	@Nested
	@DisplayName("applyExtractionResult (SES-02 tx2)")
	class ApplyExtractionResult {

		private ConditionMergeResult merge(ExtractedConditionDto applied, ConditionConflict... conflicts) {
			return new ConditionMergeResult(applied, List.of(conflicts));
		}

		@Test
		@DisplayName("AC-G3 세션이 없으면 SESSION_NOT_FOUND 이고 저장하지 않는다(재확인)")
		void rejectsMissingSession() {
			given(sessionConditionRepository.findById(SESSION_ID)).willReturn(Optional.empty());

			assertBusiness(() -> service.applyExtractionResult(SESSION_ID, merge(ExtractedConditionDto.empty())),
					ErrorCode.SESSION_NOT_FOUND);

			verifyNoInteractions(eventLogRepository);
		}

		@Test
		@DisplayName("AC-G2 소유권 재확인에서 FORBIDDEN 이면 값을 반영하지 않고 event_log 도 남기지 않는다")
		void forbiddenAppliesNothing() {
			SessionCondition session = SessionCondition.create(SESSION_ID, owner);
			givenOwnedSession(session);
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner(USER_ID);

			assertBusiness(() -> service.applyExtractionResult(SESSION_ID,
					merge(new ExtractedConditionDto(null, "부모님", null, null, null, null, null, null),
							new ConditionConflict("foodPref", "한식", "중식"))),
					ErrorCode.FORBIDDEN);

			assertThat(session.getCompanion()).isNull();
			verifyNoInteractions(eventLogRepository);
		}

		@Test
		@DisplayName("AC-F10 충돌 0건이면 eventLogRepository.save 를 호출하지 않고 applied 를 반영한 응답을 돌려준다")
		void noConflictsNoEventLog() {
			SessionCondition session = SessionCondition.create(SESSION_ID, owner);
			givenOwnedSession(session);

			SessionConditionResponseDto response = service.applyExtractionResult(SESSION_ID,
					merge(new ExtractedConditionDto(null, "부모님", null, TransportType.PRIVATE_CAR, null, null, null,
							RestLevel.OFTEN)));

			verify(eventLogRepository, never()).save(any());
			assertThat(session.getCompanion()).isEqualTo("부모님");
			assertThat(session.getTransport()).isEqualTo(TransportType.PRIVATE_CAR);
			assertThat(session.getRestLevel()).isEqualTo(RestLevel.OFTEN);
			assertThat(response).isEqualTo(SessionConditionResponseDto.from(session));
			assertThat(response.companion()).isEqualTo("부모님");
		}

		@Test
		@DisplayName("AC-F10 applied 와 conflicts 가 모두 비어 있어도 정상 응답한다(항상 호출되는 경로)")
		void emptyMergeResultIsFine() {
			SessionCondition session = ownedFormSession();
			givenOwnedSession(session);

			SessionConditionResponseDto response = service.applyExtractionResult(SESSION_ID,
					merge(ExtractedConditionDto.empty()));

			assertThat(response).isEqualTo(SessionConditionResponseDto.from(session));
			verify(eventLogRepository, never()).save(any());
		}

		@Test
		@DisplayName("AC-F10 충돌 1건이면 save 1회, 타입 condition_conflict·소유자·세션·journey null·4키 payload")
		void oneConflictSavesOneEventLog() {
			SessionCondition session = ownedFormSession();
			givenOwnedSession(session);

			service.applyExtractionResult(SESSION_ID, merge(ExtractedConditionDto.empty(),
					new ConditionConflict("foodPref", "한식", "중식")));

			ArgumentCaptor<EventLog> captor = ArgumentCaptor.forClass(EventLog.class);
			verify(eventLogRepository, times(1)).save(captor.capture());
			EventLog saved = captor.getValue();
			assertThat(saved.getEventType()).isEqualTo("condition_conflict");
			assertThat(saved.getUserId()).isEqualTo(USER_ID);
			assertThat(saved.getSessionId()).isEqualTo(SESSION_ID);
			assertThat(saved.getJourneyId()).isNull();
			JsonNode payload = ApiJson.parse(saved.getPayload());
			assertThat(ApiJson.keys(payload)).containsExactly("extractedValue", "field", "formValue", "sessionId");
			assertThat(payload.get("field").stringValue()).isEqualTo("foodPref");
			assertThat(payload.get("formValue").stringValue()).isEqualTo("한식");
			assertThat(payload.get("extractedValue").stringValue()).isEqualTo("중식");
			assertThat(payload.get("sessionId").stringValue()).isEqualTo(SESSION_ID);
			assertThat(session.getFoodPref()).isEqualTo("한식");
		}

		@Test
		@DisplayName("AC-F3·F10 충돌 2건이면 save 2회이고 충돌 순서대로 저장한다")
		void twoConflictsSaveTwoEventLogsInOrder() {
			SessionCondition session = ownedFormSession();
			givenOwnedSession(session);

			service.applyExtractionResult(SESSION_ID, merge(ExtractedConditionDto.empty(),
					new ConditionConflict("region", "NAEJANGSAN", "DEOGYUSAN"),
					new ConditionConflict("foodPref", "한식", "중식")));

			ArgumentCaptor<EventLog> captor = ArgumentCaptor.forClass(EventLog.class);
			verify(eventLogRepository, times(2)).save(captor.capture());
			List<String> fields = captor.getAllValues().stream()
					.map(event -> ApiJson.parse(event.getPayload()).get("field").stringValue()).toList();
			assertThat(fields).containsExactly("region", "foodPref");
			assertThat(captor.getAllValues()).allSatisfy(event -> {
				assertThat(event.getEventType()).isEqualTo("condition_conflict");
				assertThat(event.getUserId()).isEqualTo(USER_ID);
			});
		}

		@Test
		@DisplayName("AC-F5·F10 applyExtracted 는 병합 결과의 applied 로 정확히 1회 호출되고 충돌 필드는 반영되지 않는다")
		void applyExtractedCalledOnceWithApplied() {
			SessionCondition session = spy(ownedFormSession());
			givenOwnedSession(session);
			ExtractedConditionDto applied = new ExtractedConditionDto(null, null, null, null, null, null, "야경", null);

			service.applyExtractionResult(SESSION_ID,
					merge(applied, new ConditionConflict("foodPref", "한식", "중식")));

			verify(session, times(1)).applyExtracted(applied);
			assertThat(session.getTravelStyle()).isEqualTo("야경");
			assertThat(session.getFoodPref()).isEqualTo("한식");
		}

		@Test
		@DisplayName("AC-H5 event_log 저장이 실패하면 예외를 그대로 전파한다")
		void propagatesEventLogFailure() {
			givenOwnedSession(ownedFormSession());
			RuntimeException failure = new RuntimeException("insert failed");
			given(eventLogRepository.save(any(EventLog.class))).willThrow(failure);

			org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.applyExtractionResult(SESSION_ID,
					merge(ExtractedConditionDto.empty(), new ConditionConflict("foodPref", "한식", "중식"))))
					.isSameAs(failure);
		}
	}

	// ---- prefill (USR-04)

	@Nested
	@DisplayName("prefill (USR-04)")
	class Prefill {

		@Test
		@DisplayName("AC-K9 사용자가 없으면 USER_NOT_FOUND 이고 assertOwner·프로필·세션 조회를 하지 않는다")
		void rejectsUnknownUser() {
			given(appUserRepository.existsById(USER_ID)).willReturn(false);

			assertBusiness(() -> service.prefill(USER_ID), ErrorCode.USER_NOT_FOUND);

			verify(currentUserProvider, never()).assertOwner(any());
			verifyNoInteractions(userProfileRepository, sessionConditionRepository);
		}

		@Test
		@DisplayName("AC-K9 assertOwner 가 FORBIDDEN 이면 프로필·세션 조회를 하지 않는다")
		void forbiddenSkipsLookups() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner(USER_ID);

			assertBusiness(() -> service.prefill(USER_ID), ErrorCode.FORBIDDEN);

			verifyNoInteractions(userProfileRepository, sessionConditionRepository);
		}

		@Test
		@DisplayName("AC-K9 존재 확인 → assertOwner(1회) 순서이고 그 뒤에 프로필·세션을 조회한다")
		void checksExistenceThenOwnershipThenLookups() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());
			given(sessionConditionRepository.findFirstByUser_UserIdOrderByCreatedAtDesc(USER_ID))
					.willReturn(Optional.empty());

			service.prefill(USER_ID);

			InOrder order = inOrder(appUserRepository, currentUserProvider, userProfileRepository,
					sessionConditionRepository);
			order.verify(appUserRepository).existsById(USER_ID);
			order.verify(currentUserProvider, times(1)).assertOwner(USER_ID);
			order.verify(userProfileRepository).findById(USER_ID);
			order.verify(sessionConditionRepository).findFirstByUser_UserIdOrderByCreatedAtDesc(USER_ID);
		}

		@Test
		@DisplayName("AC-K2 프로필도 세션도 없으면 profile 은 7필드가 모두 null 인 객체, lastSession 은 null")
		void firstVisit() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());
			given(sessionConditionRepository.findFirstByUser_UserIdOrderByCreatedAtDesc(USER_ID))
					.willReturn(Optional.empty());

			SessionPrefillResponseDto result = service.prefill(USER_ID);

			assertThat(result.profile()).isNotNull()
					.isEqualTo(new UserProfileResponseDto(null, null, null, null, null, null, null));
			assertThat(result.lastSession()).isNull();
		}

		@Test
		@DisplayName("AC-K1·K3 프로필과 세션이 있으면 profile 은 프로필 값, lastSession 은 최신 세션 값이다")
		void profileAndLastSession() {
			SessionCondition latest = ownedFormSession();
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.of(profileWithValues()));
			given(sessionConditionRepository.findFirstByUser_UserIdOrderByCreatedAtDesc(USER_ID))
					.willReturn(Optional.of(latest));

			SessionPrefillResponseDto result = service.prefill(USER_ID);

			assertThat(result.profile()).isEqualTo(new UserProfileResponseDto(USER_ID, StaminaLevel.LIGHT, "힐링,사진",
					"한식", TransportType.PRIVATE_CAR, "역사,문화,사진", UPDATED_AT));
			assertThat(result.lastSession()).isEqualTo(SessionConditionResponseDto.from(latest));
		}

		@Test
		@DisplayName("AC-K3 프로필만 있으면 lastSession 은 null, 세션만 있으면 profile 은 전부 null")
		void onlyOneSideExists() {
			SessionCondition latest = ownedFormSession();
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.of(profileWithValues()),
					Optional.empty());
			given(sessionConditionRepository.findFirstByUser_UserIdOrderByCreatedAtDesc(USER_ID))
					.willReturn(Optional.empty(), Optional.of(latest));

			SessionPrefillResponseDto profileOnly = service.prefill(USER_ID);
			SessionPrefillResponseDto sessionOnly = service.prefill(USER_ID);

			assertThat(profileOnly.profile().userId()).isEqualTo(USER_ID);
			assertThat(profileOnly.lastSession()).isNull();
			assertThat(sessionOnly.profile()).isEqualTo(new UserProfileResponseDto(null, null, null, null, null,
					null, null));
			assertThat(sessionOnly.lastSession()).isEqualTo(SessionConditionResponseDto.from(latest));
		}

		@Test
		@DisplayName("AC-K9 최근 세션은 findFirst... 한 번만 쓰고 목록 조회(findByUser_UserIdOrderByCreatedAtDesc)는 호출하지 않는다")
		void doesNotLoadSessionList() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());
			given(sessionConditionRepository.findFirstByUser_UserIdOrderByCreatedAtDesc(USER_ID))
					.willReturn(Optional.empty());

			service.prefill(USER_ID);

			verify(sessionConditionRepository, times(1)).findFirstByUser_UserIdOrderByCreatedAtDesc(USER_ID);
			verify(sessionConditionRepository, never()).findByUser_UserIdOrderByCreatedAtDesc(any());
			verifyNoMoreInteractions(sessionConditionRepository);
		}

		@Test
		@DisplayName("AC-K6 prefill 은 아무것도 저장하지 않는다")
		void neverWrites() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());
			given(sessionConditionRepository.findFirstByUser_UserIdOrderByCreatedAtDesc(USER_ID))
					.willReturn(Optional.empty());

			service.prefill(USER_ID);

			verify(userProfileRepository, never()).save(any());
			verify(userProfileRepository, never()).saveAndFlush(any());
			verify(sessionConditionRepository, never()).save(any());
			verifyNoInteractions(eventLogRepository);
		}
	}
}
