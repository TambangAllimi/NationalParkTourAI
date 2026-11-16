package com.npjourney.record.service;

import static com.npjourney.record.service.StoryEntityFixtures.emptyJourney;
import static com.npjourney.record.service.StoryEntityFixtures.item;
import static com.npjourney.record.service.StoryEntityFixtures.naejang;
import static com.npjourney.record.service.StoryEntityFixtures.naejangPhotos;
import static com.npjourney.record.service.StoryEntityFixtures.photo;
import static com.npjourney.record.support.StoryFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.dto.VisitLogItemDto;
import com.npjourney.record.entity.Photo;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Step F 근거 수집(AC-ST-A1~A6). Spring 없음, DB 없음. */
@DisplayName("VisitLogAssembler 근거 수집 (단위)")
class VisitLogAssemblerTest {

	private static List<String> placeNames(VisitLogDto log) {
		return log.items().stream().map(VisitLogItemDto::placeName).toList();
	}

	// ---- A1

	@Test
	@DisplayName("AC-ST-A1 NAEJANG → NAEJANG_LOG 와 같다: 3번(케이블카)은 없고 4번(미완료+MANUAL 사진)은 있고 5번(완료·사진 없음)은 photoCount=0·memos=[]")
	void assemblesNaejang() {
		Journey journey = naejang();

		VisitLogDto log = VisitLogAssembler.assemble(journey, naejangPhotos(journey), DIARY);

		assertThat(log).isEqualTo(NAEJANG_LOG);
		assertThat(placeNames(log)).doesNotContain(CABLE_CAR).contains(TEA_HOUSE);
		assertThat(log.items().get(3)).isEqualTo(new VisitLogItemDto(ARRIVAL_5, MARKET, 0, List.of()));
	}

	// ---- A2

	@Test
	@DisplayName("AC-ST-A2 사진 takenAt 이 [10:15, 09:52] 순서로 와도 visitedAt 은 가장 이른 09:52")
	void visitedAtIsEarliestPhoto() {
		Journey journey = emptyJourney();
		JourneyItem trail = item(1, TRAIL, PlaceCategory.TRAIL, ARRIVAL_1, false);
		journey.addItem(trail);
		List<Photo> photos = List.of(photo(journey, trail, 12, MatchStatus.AUTO, TAKEN_12, null),
				photo(journey, trail, 11, MatchStatus.AUTO, TAKEN_11, null));

		VisitLogDto log = VisitLogAssembler.assemble(journey, photos, null);

		assertThat(log.items()).singleElement().satisfies(item -> {
			assertThat(item.visitedAt()).isEqualTo(TAKEN_11);
			assertThat(item.photoCount()).isEqualTo(2);
		});
	}

	@Test
	@DisplayName("AC-ST-A2 사진이 모두 takenAt=null 이면 visitedAt 은 항목의 arrival_time")
	void visitedAtFallsBackToArrival() {
		Journey journey = emptyJourney();
		JourneyItem trail = item(1, TRAIL, PlaceCategory.TRAIL, ARRIVAL_1, false);
		journey.addItem(trail);
		List<Photo> photos = List.of(photo(journey, trail, 11, MatchStatus.AUTO, null, null),
				photo(journey, trail, 12, MatchStatus.MANUAL, null, null));

		VisitLogDto log = VisitLogAssembler.assemble(journey, photos, null);

		assertThat(log.items()).singleElement()
				.satisfies(item -> assertThat(item.visitedAt()).isEqualTo(ARRIVAL_1));
	}

	@Test
	@DisplayName("AC-ST-A2 사진도 도착 시각도 없으면 visitedAt=null")
	void visitedAtNullWhenNoTime() {
		Journey journey = emptyJourney();
		journey.addItem(item(1, MARKET, PlaceCategory.COMMERCIAL, null, true));

		VisitLogDto log = VisitLogAssembler.assemble(journey, List.of(), null);

		assertThat(log.items()).singleElement().satisfies(item -> {
			assertThat(item.visitedAt()).isNull();
			assertThat(item.placeName()).isEqualTo(MARKET);
		});
	}

	// ---- A3

	@Test
	@DisplayName("AC-ST-A3 같은 항목 메모는 takenAt 오름차순(null 뒤), 같으면 photoId 순. strip 하고 빈·공백·null 메모는 빼되 photoCount 에는 센다")
	void memosAreOrderedAndNormalized() {
		Journey journey = emptyJourney();
		JourneyItem trail = item(1, TRAIL, PlaceCategory.TRAIL, ARRIVAL_1, false);
		journey.addItem(trail);
		List<Photo> photos = List.of(
				photo(journey, trail, 30, MatchStatus.AUTO, null, "시각 없는 메모"),
				photo(journey, trail, 22, MatchStatus.AUTO, at("10:00"), "같은 시각 둘째"),
				photo(journey, trail, 21, MatchStatus.AUTO, at("10:00"), "  같은 시각 첫째 "),
				photo(journey, trail, 10, MatchStatus.AUTO, at("09:00"), "가장 이른 메모"),
				photo(journey, trail, 40, MatchStatus.MANUAL, at("11:00"), ""),
				photo(journey, trail, 41, MatchStatus.MANUAL, at("11:01"), "   "),
				photo(journey, trail, 42, MatchStatus.MANUAL, at("11:02"), null));

		VisitLogDto log = VisitLogAssembler.assemble(journey, photos, null);

		assertThat(log.items()).singleElement().satisfies(item -> {
			assertThat(item.memos()).containsExactly("가장 이른 메모", "같은 시각 첫째", "같은 시각 둘째", "시각 없는 메모");
			assertThat(item.photoCount()).isEqualTo(7);
			assertThat(item.visitedAt()).isEqualTo(at("09:00"));
		});
	}

	// ---- A4

	@Test
	@DisplayName("AC-ST-A4 UNMATCHED 사진이 섞여 와도 메모·사진 수에 없고, UNMATCHED 사진만 있는 미완료 항목은 방문 장소가 아니며, journeyItem=null 인 AUTO 사진 메모도 없다")
	void unmatchedPhotosAreIgnored() {
		Journey journey = emptyJourney();
		JourneyItem trail = item(1, TRAIL, PlaceCategory.TRAIL, ARRIVAL_1, true);
		JourneyItem cableCar = item(2, CABLE_CAR, PlaceCategory.EXPERIENCE, ARRIVAL_3, false);
		journey.addItem(trail);
		journey.addItem(cableCar);
		List<Photo> photos = List.of(
				photo(journey, trail, 11, MatchStatus.AUTO, TAKEN_11, MEMO_LEAVES),
				photo(journey, trail, 12, MatchStatus.UNMATCHED, at("09:00"), "섞여 들어온 UNMATCHED 메모"),
				photo(journey, cableCar, 13, MatchStatus.UNMATCHED, TAKEN_15, MEMO_UNMATCHED),
				photo(journey, null, 14, MatchStatus.AUTO, at("13:00"), "항목이 지워진 사진 메모"));

		VisitLogDto log = VisitLogAssembler.assemble(journey, photos, null);

		assertThat(log.items()).containsExactly(new VisitLogItemDto(TAKEN_11, TRAIL, 1, List.of(MEMO_LEAVES)));
		assertThat(log.toString()).doesNotContain("UNMATCHED 메모").doesNotContain(MEMO_UNMATCHED)
				.doesNotContain("항목이 지워진");
	}

	// ---- A5

	/** 근거 없음 기준 상태: 미완료 항목 1개, 사진 없음, 여행 메모 공백, 일기 null. */
	private static Journey bareJourney() {
		Journey journey = emptyJourney();
		journey.addItem(item(1, CABLE_CAR, PlaceCategory.EXPERIENCE, ARRIVAL_3, false));
		journey.updateMemo("  \n");
		return journey;
	}

	private record Case(Function<Journey, Journey> journey, Function<Journey, List<Photo>> photos, String diary) {
	}

	static Stream<Arguments> evidenceCases() {
		return Stream.of(
				arguments("완료 항목 1개(사진 없음)", new Case(j -> {
					Journey journey = emptyJourney();
					journey.addItem(item(1, MARKET, PlaceCategory.COMMERCIAL, ARRIVAL_5, true));
					journey.updateMemo("  \n");
					return journey;
				}, j -> List.of(), null), false),
				arguments("메모 없는 매칭 사진 1장", new Case(Function.identity(),
						j -> List.of(photo(j, j.getItems().get(0), 11, MatchStatus.AUTO, TAKEN_11, null)), null), false),
				arguments("여행 메모 \"좋았다\"", new Case(j -> {
					j.updateMemo("좋았다");
					return j;
				}, j -> List.of(), null), false),
				arguments("일기 \"좋았다\"", new Case(Function.identity(), j -> List.of(), "좋았다"), false),
				arguments("일기 공백만", new Case(Function.identity(), j -> List.of(), " \n\t "), true));
	}

	@Test
	@DisplayName("AC-ST-A5 방문 장소 0 + 여행 메모 \"  \\n\" + 일기 null → isEmpty()=true, tripMemo·diary 는 null")
	void noEvidenceIsEmpty() {
		VisitLogDto log = VisitLogAssembler.assemble(bareJourney(), List.of(), null);

		assertThat(log.isEmpty()).isTrue();
		assertThat(log.items()).isEmpty();
		assertThat(log.tripMemo()).isNull();
		assertThat(log.diary()).isNull();
	}

	@ParameterizedTest(name = "AC-ST-A5 [{index}] {0} → isEmpty()={2}")
	@MethodSource("evidenceCases")
	void singleEvidenceMakesLogNonEmpty(String description, Case testCase, boolean expectedEmpty) {
		Journey journey = testCase.journey().apply(bareJourney());

		VisitLogDto log = VisitLogAssembler.assemble(journey, testCase.photos().apply(journey), testCase.diary());

		assertThat(log.isEmpty()).as(description).isEqualTo(expectedEmpty);
	}

	@Test
	@DisplayName("AC-ST-A5 여행 메모·일기는 strip 된 값으로 담긴다(안쪽 줄바꿈은 유지)")
	void memoAndDiaryAreStripped() {
		Journey journey = bareJourney();
		journey.updateMemo("  좋았다\n또 오고 싶다 \n");

		VisitLogDto log = VisitLogAssembler.assemble(journey, List.of(), "\n 첫 줄\n둘째 줄  ");

		assertThat(log.tripMemo()).isEqualTo("좋았다\n또 오고 싶다");
		assertThat(log.diary()).isEqualTo("첫 줄\n둘째 줄");
	}

	// ---- A6

	@Test
	@DisplayName("AC-ST-A6 items()·memos() 는 수정할 수 없다(UnsupportedOperationException)")
	void resultIsUnmodifiable() {
		Journey journey = naejang();

		VisitLogDto log = VisitLogAssembler.assemble(journey, naejangPhotos(journey), DIARY);

		assertThatThrownBy(() -> log.items().add(new VisitLogItemDto(null, "추가", 0, List.of())))
				.isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> log.items().get(0).memos().add("추가 메모"))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-ST-A6 조립 후 원본 사진 목록·DTO 생성에 쓴 목록을 바꿔도 결과 값이 그대로다")
	void resultDoesNotFollowSourceLists() {
		Journey journey = naejang();
		List<Photo> photos = naejangPhotos(journey);

		VisitLogDto log = VisitLogAssembler.assemble(journey, photos, DIARY);
		photos.clear();

		assertThat(log).isEqualTo(NAEJANG_LOG);

		List<String> memos = new ArrayList<>(List.of("메모"));
		List<VisitLogItemDto> items = new ArrayList<>(List.of(new VisitLogItemDto(null, MARKET, 1, memos)));
		VisitLogDto direct = new VisitLogDto(items, null, null);
		memos.add("나중에 넣은 메모");
		items.clear();

		assertThat(direct.items()).singleElement().satisfies(item -> assertThat(item.memos()).containsExactly("메모"));
	}
}
