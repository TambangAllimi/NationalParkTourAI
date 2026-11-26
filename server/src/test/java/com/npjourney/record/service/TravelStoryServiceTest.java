package com.npjourney.record.service;

import static com.npjourney.record.service.StoryEntityFixtures.JOURNEY_ID;
import static com.npjourney.record.service.StoryEntityFixtures.OWNER_ID;
import static com.npjourney.record.service.StoryEntityFixtures.emptyJourney;
import static com.npjourney.record.service.StoryEntityFixtures.item;
import static com.npjourney.record.service.StoryEntityFixtures.naejang;
import static com.npjourney.record.service.StoryEntityFixtures.naejangMatchedPhotos;
import static com.npjourney.record.support.StoryFixtures.ARRIVAL_3;
import static com.npjourney.record.support.StoryFixtures.CABLE_CAR;
import static com.npjourney.record.support.StoryFixtures.DIARY;
import static com.npjourney.record.support.StoryFixtures.NAEJANG_LOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.dto.TravelStoryResponseDto;
import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.entity.TravelStory;
import com.npjourney.record.repository.PhotoRepository;
import com.npjourney.record.repository.TravelStoryRepository;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행기 서비스(AC-ST-F10·F11 앞 절반, STY-02~05 흐름 2.5). 저장소·소유권은 mock. PR #8 테스트를 새 계약(생성자 4인자,
 * content, GET 없음 → 404, /context 삭제)으로 다시 쓴 것이다.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("TravelStoryService 확인 순서·저장 (단위)")
class TravelStoryServiceTest {

	@Mock
	private JourneyRepository journeys;
	@Mock
	private TravelStoryRepository stories;
	@Mock
	private PhotoRepository photos;
	@Mock
	private CurrentUserProvider users;

	private TravelStoryService service;

	@BeforeEach
	void setUp() {
		service = new TravelStoryService(journeys, stories, photos, users);
	}

	private static TravelStory story(Journey journey, String contentOrNull, String diaryOrNull) {
		TravelStory story = TravelStory.create(journey, contentOrNull);
		story.updateDiary(diaryOrNull);
		ReflectionTestUtils.setField(story, "storyId", 3001L);
		return story;
	}

	private static ErrorCode errorCodeOf(Throwable thrown) {
		assertThat(thrown).isInstanceOf(BusinessException.class);
		return ((BusinessException) thrown).errorCode();
	}

	private void ownerIsSomeoneElse() {
		willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(users).assertOwner(OWNER_ID);
	}

	private void saveReturnsArgument() {
		given(stories.saveAndFlush(any(TravelStory.class))).willAnswer(invocation -> invocation.getArgument(0));
	}

	// ================= STY-01 tx1 (AC-ST-F10)

	@Nested
	@DisplayName("prepareGeneration (STY-01 tx1)")
	class PrepareGeneration {

		@Test
		@DisplayName("AC-ST-F10 없는 Journey → 404 JOURNEY_NOT_FOUND, assertOwner·여행기·사진 조회 없음")
		void missingJourney() {
			given(journeys.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());

			Throwable thrown = catchThrowable(() -> service.prepareGeneration(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.JOURNEY_NOT_FOUND);
			verifyNoInteractions(users, stories, photos);
		}

		@Test
		@DisplayName("AC-ST-F10 남의 Journey → 403 FORBIDDEN, 여행기·사진 조회 없음")
		void foreignJourney() {
			given(journeys.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(naejang()));
			ownerIsSomeoneElse();

			Throwable thrown = catchThrowable(() -> service.prepareGeneration(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.FORBIDDEN);
			verifyNoInteractions(stories, photos);
		}

		@Test
		@DisplayName("AC-ST-F10 AI 본문이 이미 있음 → 409 DUPLICATE_STORY, 사진 조회 없음")
		void existingContent() {
			Journey journey = naejang();
			given(journeys.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(story(journey, "본문", null)));

			Throwable thrown = catchThrowable(() -> service.prepareGeneration(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.DUPLICATE_STORY);
			verifyNoInteractions(photos);
		}

		@Test
		@DisplayName("AC-ST-F10 근거 없음 → 400 INVALID_REQUEST(NO_RECORDS_MESSAGE)")
		void noEvidence() {
			Journey journey = emptyJourney();
			journey.addItem(item(1, CABLE_CAR, PlaceCategory.EXPERIENCE, ARRIVAL_3, false));
			journey.updateMemo("   ");
			given(journeys.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.empty());
			given(photos.findByJourney_JourneyIdAndMatchStatusNot(JOURNEY_ID, MatchStatus.UNMATCHED))
					.willReturn(List.of());

			Throwable thrown = catchThrowable(() -> service.prepareGeneration(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.INVALID_REQUEST);
			assertThat(thrown).hasMessage(TravelStoryService.NO_RECORDS_MESSAGE);
		}

		@Test
		@DisplayName("2.5 일기만 있던 행 + 매칭 사진(UNMATCHED 제외 조회) → NAEJANG_LOG(일기 포함), 저장 없음")
		void assemblesVisitLogWithDiary() {
			Journey journey = naejang();
			given(journeys.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(story(journey, null, DIARY)));
			given(photos.findByJourney_JourneyIdAndMatchStatusNot(JOURNEY_ID, MatchStatus.UNMATCHED))
					.willReturn(naejangMatchedPhotos(journey));

			VisitLogDto log = service.prepareGeneration(JOURNEY_ID);

			assertThat(log).isEqualTo(NAEJANG_LOG);
			verify(users).assertOwner(OWNER_ID);
			verify(stories, never()).saveAndFlush(any());
		}

		@Test
		@DisplayName("5장 소유자 없는 Journey 는 assertOwner(null) 로 검사해 403")
		void ownerlessJourneyChecksNullOwner() {
			Journey journey = naejang();
			ReflectionTestUtils.setField(journey, "user", null);
			given(journeys.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(users).assertOwner(null);

			Throwable thrown = catchThrowable(() -> service.prepareGeneration(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.FORBIDDEN);
			verifyNoInteractions(stories, photos);
		}
	}

	// ================= STY-01 tx2 (AC-ST-F11 앞 절반)

	@Nested
	@DisplayName("saveGenerated (STY-01 tx2)")
	class SaveGenerated {

		@Test
		@DisplayName("2.5 행이 없으면 Journey 잠금 후 새 행에 본문을 저장한다")
		void createsNewRow() {
			Journey journey = naejang();
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.empty());
			saveReturnsArgument();

			TravelStoryResponseDto result = service.saveGenerated(JOURNEY_ID, "새 본문");

			ArgumentCaptor<TravelStory> saved = ArgumentCaptor.forClass(TravelStory.class);
			verify(stories).saveAndFlush(saved.capture());
			assertThat(saved.getValue().getContent()).isEqualTo("새 본문");
			assertThat(saved.getValue().getJourney()).isSameAs(journey);
			assertThat(result.content()).isEqualTo("새 본문");
			assertThat(result.diaryContent()).isNull();
			assertThat(result.journeyId()).isEqualTo(JOURNEY_ID);
		}

		@Test
		@DisplayName("2.5 일기만 있던 행이면 그 행(같은 storyId)에 본문을 채우고 일기는 그대로 둔다")
		void fillsDiaryOnlyRow() {
			Journey journey = naejang();
			TravelStory diaryOnly = story(journey, null, DIARY);
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(diaryOnly));
			saveReturnsArgument();

			TravelStoryResponseDto result = service.saveGenerated(JOURNEY_ID, "새 본문");

			verify(stories).saveAndFlush(diaryOnly);
			assertThat(result.storyId()).isEqualTo(3001L);
			assertThat(result.content()).isEqualTo("새 본문");
			assertThat(result.diaryContent()).isEqualTo(DIARY);
		}

		@Test
		@DisplayName("2.5 생성 중 다른 요청이 본문을 저장했으면 409 DUPLICATE_STORY, 저장 없음")
		void contentAppearedMeanwhile() {
			Journey journey = naejang();
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(story(journey, "먼저 저장", null)));

			Throwable thrown = catchThrowable(() -> service.saveGenerated(JOURNEY_ID, "새 본문"));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.DUPLICATE_STORY);
			verify(stories, never()).saveAndFlush(any());
		}

		@Test
		@DisplayName("2.5 생성 중 Journey 가 삭제됐으면 404 JOURNEY_NOT_FOUND, 저장 없음")
		void journeyGone() {
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());

			Throwable thrown = catchThrowable(() -> service.saveGenerated(JOURNEY_ID, "새 본문"));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.JOURNEY_NOT_FOUND);
			verifyNoInteractions(stories);
		}

		@Test
		@DisplayName("5장 tx2 에서도 소유권을 다시 검사한다(403, 저장 없음)")
		void rechecksOwnership() {
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(naejang()));
			ownerIsSomeoneElse();

			Throwable thrown = catchThrowable(() -> service.saveGenerated(JOURNEY_ID, "새 본문"));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.FORBIDDEN);
			verifyNoInteractions(stories);
		}

		@Test
		@DisplayName("AC-ST-F11 saveAndFlush 가 DataIntegrityViolationException(UNIQUE) → BusinessException(DUPLICATE_STORY)")
		void uniqueViolationBecomesDuplicate() {
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(naejang()));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.empty());
			given(stories.saveAndFlush(any(TravelStory.class)))
					.willThrow(new DataIntegrityViolationException("uk_travel_story_journey_id"));

			Throwable thrown = catchThrowable(() -> service.saveGenerated(JOURNEY_ID, "새 본문"));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.DUPLICATE_STORY);
		}
	}

	// ================= STY-02

	@Nested
	@DisplayName("get (STY-02)")
	class Get {

		@Test
		@DisplayName("없는 Journey → 404 JOURNEY_NOT_FOUND, 소유권·여행기 조회 없음")
		void missingJourney() {
			given(journeys.findById(JOURNEY_ID)).willReturn(Optional.empty());

			Throwable thrown = catchThrowable(() -> service.get(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.JOURNEY_NOT_FOUND);
			verifyNoInteractions(users, stories, photos);
		}

		@Test
		@DisplayName("남의 Journey → 403, 여행기 조회 없음(PR #8: 일기를 읽기 전에 거절)")
		void foreignJourney() {
			given(journeys.findById(JOURNEY_ID)).willReturn(Optional.of(naejang()));
			ownerIsSomeoneElse();

			Throwable thrown = catchThrowable(() -> service.get(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.FORBIDDEN);
			verifyNoInteractions(stories, photos);
		}

		@Test
		@DisplayName("행 없음 → 404 TRAVEL_STORY_NOT_FOUND(PR #8 의 빈 DTO 200 이 아니다)")
		void noRow() {
			given(journeys.findById(JOURNEY_ID)).willReturn(Optional.of(naejang()));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.empty());

			Throwable thrown = catchThrowable(() -> service.get(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.TRAVEL_STORY_NOT_FOUND);
		}

		@Test
		@DisplayName("빈 행(본문·일기 모두 null) → 404 TRAVEL_STORY_NOT_FOUND")
		void emptyRow() {
			Journey journey = naejang();
			given(journeys.findById(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(story(journey, null, null)));

			Throwable thrown = catchThrowable(() -> service.get(JOURNEY_ID));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.TRAVEL_STORY_NOT_FOUND);
		}

		@Test
		@DisplayName("일기만 있음 → content=null 인 응답")
		void diaryOnly() {
			Journey journey = naejang();
			given(journeys.findById(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(story(journey, null, DIARY)));

			TravelStoryResponseDto result = service.get(JOURNEY_ID);

			assertThat(result.content()).isNull();
			assertThat(result.diaryContent()).isEqualTo(DIARY);
			assertThat(result.storyId()).isEqualTo(3001L);
		}
	}

	// ================= STY-03

	@Nested
	@DisplayName("updateContent (STY-03)")
	class UpdateContent {

		@Test
		@DisplayName("본문이 있는 행 → Journey 잠금 후 본문만 그대로(strip 없이) 바꾼다")
		void replacesContent() {
			Journey journey = naejang();
			TravelStory existing = story(journey, "옛 본문", DIARY);
			existing.rate((short) 4, true);
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(existing));
			saveReturnsArgument();

			TravelStoryResponseDto result = service.updateContent(JOURNEY_ID, "  새 본문 \n");

			assertThat(result.content()).isEqualTo("  새 본문 \n");
			assertThat(result.diaryContent()).isEqualTo(DIARY);
			assertThat(result.rating()).isEqualTo(4);
			assertThat(result.reuseIntent()).isTrue();
			verify(stories).saveAndFlush(existing);
		}

		@Test
		@DisplayName("일기만 있는 행 → 404 TRAVEL_STORY_NOT_FOUND, 저장 없음")
		void diaryOnlyIsNotFound() {
			Journey journey = naejang();
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(story(journey, null, DIARY)));

			Throwable thrown = catchThrowable(() -> service.updateContent(JOURNEY_ID, "새 본문"));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.TRAVEL_STORY_NOT_FOUND);
			verify(stories, never()).saveAndFlush(any());
		}

		@Test
		@DisplayName("남의 Journey → 403, 여행기 조회 없음")
		void foreignJourney() {
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(naejang()));
			ownerIsSomeoneElse();

			Throwable thrown = catchThrowable(() -> service.updateContent(JOURNEY_ID, "새 본문"));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.FORBIDDEN);
			verifyNoInteractions(stories);
		}
	}

	// ================= STY-04

	@Nested
	@DisplayName("rate (STY-04)")
	class Rate {

		@Test
		@DisplayName("rating Integer 5 → 엔티티 Short 5 → 응답 Integer 5, 본문·일기 그대로")
		void ratesStory() {
			Journey journey = naejang();
			TravelStory existing = story(journey, "본문", DIARY);
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(existing));
			saveReturnsArgument();

			TravelStoryResponseDto result = service.rate(JOURNEY_ID, 5, true);

			assertThat(existing.getRating()).isEqualTo((short) 5);
			assertThat(result.rating()).isEqualTo(5);
			assertThat(result.reuseIntent()).isTrue();
			assertThat(result.content()).isEqualTo("본문");
			assertThat(result.diaryContent()).isEqualTo(DIARY);
		}

		@Test
		@DisplayName("rating·reuseIntent null → 두 칸을 지운다")
		void nullClears() {
			Journey journey = naejang();
			TravelStory existing = story(journey, "본문", null);
			existing.rate((short) 3, false);
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(existing));
			saveReturnsArgument();

			TravelStoryResponseDto result = service.rate(JOURNEY_ID, null, null);

			assertThat(result.rating()).isNull();
			assertThat(result.reuseIntent()).isNull();
		}

		@Test
		@DisplayName("빈 행 → 404 TRAVEL_STORY_NOT_FOUND, 저장 없음")
		void emptyRowIsNotFound() {
			Journey journey = naejang();
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(story(journey, null, null)));

			Throwable thrown = catchThrowable(() -> service.rate(JOURNEY_ID, 5, true));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.TRAVEL_STORY_NOT_FOUND);
			verify(stories, never()).saveAndFlush(any());
		}
	}

	// ================= STY-05

	@Nested
	@DisplayName("saveDiary (STY-05)")
	class SaveDiary {

		@Test
		@DisplayName("PR #8 유지: 일기 저장은 AI 본문을 덮어쓰지 않는다")
		void diaryUpdateDoesNotOverwriteAiContent() {
			Journey journey = naejang();
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.of(story(journey, "기존 AI 본문", null)));
			saveReturnsArgument();

			TravelStoryResponseDto result = service.saveDiary(JOURNEY_ID, "내가 직접 쓴 일기\n둘째 줄");

			assertThat(result.content()).isEqualTo("기존 AI 본문");
			assertThat(result.diaryContent()).isEqualTo("내가 직접 쓴 일기\n둘째 줄");
		}

		@Test
		@DisplayName("PR #8 유지: 행이 없으면 본문 없는 새 행을 만든다")
		void diaryCanExistWithoutGeneratedStory() {
			Journey journey = naejang();
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
			given(stories.findByJourney_JourneyId(JOURNEY_ID)).willReturn(Optional.empty());
			saveReturnsArgument();

			TravelStoryResponseDto result = service.saveDiary(JOURNEY_ID, "나의 일기");

			ArgumentCaptor<TravelStory> saved = ArgumentCaptor.forClass(TravelStory.class);
			verify(stories).saveAndFlush(saved.capture());
			assertThat(saved.getValue().getJourney()).isSameAs(journey);
			assertThat(result.content()).isNull();
			assertThat(result.diaryContent()).isEqualTo("나의 일기");
		}

		@Test
		@DisplayName("PR #8 유지: 남의 Journey 면 일기를 읽기 전에 403")
		void rejectsOtherUserBeforeReadingDiary() {
			given(journeys.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(naejang()));
			ownerIsSomeoneElse();

			Throwable thrown = catchThrowable(() -> service.saveDiary(JOURNEY_ID, "일기"));

			assertThat(errorCodeOf(thrown)).isEqualTo(ErrorCode.FORBIDDEN);
			verifyNoInteractions(stories);
		}
	}

	// ================= 트랜잭션 표시 (AC-ST-H1 일부)

	@Test
	@DisplayName("AC-ST-H1 updateContent·rate·saveDiary·saveGenerated 는 @Transactional(readOnly 아님), 클래스는 readOnly, get·prepareGeneration 은 메서드 표시 없음")
	void transactionalMarkers() throws NoSuchMethodException {
		Class<TravelStoryService> type = TravelStoryService.class;
		assertThat(type.getAnnotation(Transactional.class).readOnly()).isTrue();
		for (Method method : List.of(
				type.getMethod("updateContent", UUID.class, String.class),
				type.getMethod("rate", UUID.class, Integer.class, Boolean.class),
				type.getMethod("saveDiary", UUID.class, String.class),
				type.getMethod("saveGenerated", UUID.class, String.class))) {
			Transactional marker = method.getAnnotation(Transactional.class);
			assertThat(marker).as(method.getName()).isNotNull();
			assertThat(marker.readOnly()).as(method.getName()).isFalse();
		}
		assertThat(type.getMethod("get", UUID.class).getAnnotation(Transactional.class)).isNull();
		assertThat(type.getMethod("prepareGeneration", UUID.class).getAnnotation(Transactional.class)).isNull();
	}
}
