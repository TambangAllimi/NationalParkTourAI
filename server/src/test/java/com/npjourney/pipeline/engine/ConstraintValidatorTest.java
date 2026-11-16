package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ConstraintValidator.meetsReturnDeadline (AC-D9)")
class ConstraintValidatorTest {

	private static final OffsetDateTime DEADLINE = at("13:10");

	private final ConstraintValidator validator = new ConstraintValidator();

	private static TimelineDto returningAt(OffsetDateTime returnArrival) {
		return new TimelineDto(START, null, false, List.of(), null, false, returnArrival);
	}

	@Test
	@DisplayName("AC-D9: 귀가가 마감 1분 전이면 true")
	void oneMinuteBeforeDeadlineMeets() {
		assertThat(validator.meetsReturnDeadline(returningAt(DEADLINE.minusMinutes(1)), DEADLINE)).isTrue();
	}

	@Test
	@DisplayName("AC-D9: 귀가가 마감과 같으면 true")
	void exactlyAtDeadlineMeets() {
		assertThat(validator.meetsReturnDeadline(returningAt(DEADLINE), DEADLINE)).isTrue();
	}

	@Test
	@DisplayName("AC-D9: 귀가가 마감 1분 뒤면 false")
	void oneMinuteAfterDeadlineFails() {
		assertThat(validator.meetsReturnDeadline(returningAt(DEADLINE.plusMinutes(1)), DEADLINE)).isFalse();
	}

	@Test
	@DisplayName("AC-D9: 오프셋이 다른 같은 순간(13:10+09:00 vs 04:10Z)이면 true")
	void sameInstantWithDifferentOffsetMeets() {
		OffsetDateTime deadlineUtc = OffsetDateTime.parse("2026-10-10T04:10:00Z");

		assertThat(validator.meetsReturnDeadline(returningAt(DEADLINE), deadlineUtc)).isTrue();
	}

	// ---- engine-2 확장: AC-ST9 (체력 상한), AC-ME10 (coversMeal) ----

	private static final OffsetDateTime WINDOW_START = at("11:30");
	private static final OffsetDateTime WINDOW_END = at("13:30");

	private static TimelineSlotDto slotOf(PlaceCategory category, OffsetDateTime arrival, int stayMin,
			Integer travelToNextMin) {
		return new TimelineSlotDto(1, PlaceType.LOCAL_POI, 11L, "장소", category, EngineFixtures.pointOf(11L),
				arrival, arrival.plusMinutes(stayMin), stayMin, travelToNextMin, false, null, null);
	}

	private static TimelineDto withSlots(List<TimelineSlotDto> slots) {
		return new TimelineDto(START, null, false, slots, null, false, START);
	}

	private static TimelineDto stayAndTravel() {
		return withSlots(List.of(
				slotOf(PlaceCategory.TRAIL, at("09:10"), 60, 20),
				slotOf(PlaceCategory.FOOD, at("10:30"), 30, null)));
	}

	@Test
	@DisplayName("AC-ST9: 체류 [60,30] + 방문 간 이동 [20,null] 의 탐방 시간은 110")
	void acSt9_tourMinutesSumsStayAndLegTravel() {
		assertThat(validator.tourMinutesOf(stayAndTravel())).isEqualTo(110);
	}

	@Test
	@DisplayName("AC-ST9: meetsTourLimit — 110 은 true(같으면 허용), 109 는 false")
	void acSt9_tourLimitBoundary() {
		assertThat(validator.meetsTourLimit(stayAndTravel(), 110)).isTrue();
		assertThat(validator.meetsTourLimit(stayAndTravel(), 109)).isFalse();
	}

	@Test
	@DisplayName("AC-ST9: meetsLegTravelLimit — 20 은 true(같으면 허용), 19 는 false")
	void acSt9_legTravelLimitBoundary() {
		assertThat(validator.meetsLegTravelLimit(stayAndTravel(), 20)).isTrue();
		assertThat(validator.meetsLegTravelLimit(stayAndTravel(), 19)).isFalse();
	}

	@Test
	@DisplayName("AC-ST9: 슬롯 0개면 탐방 0, 두 상한 검사 모두 true")
	void acSt9_emptyTimelineMeetsBothLimits() {
		TimelineDto empty = withSlots(List.of());

		assertThat(validator.tourMinutesOf(empty)).isZero();
		assertThat(validator.meetsTourLimit(empty, 0)).isTrue();
		assertThat(validator.meetsLegTravelLimit(empty, 0)).isTrue();
	}

	@Test
	@DisplayName("AC-ME10: FOOD 11:00~11:30 은 창 시작과 경계만 닿아 false")
	void acMe10_touchingWindowStartIsNotCovered() {
		TimelineDto timeline = withSlots(List.of(slotOf(PlaceCategory.FOOD, at("11:00"), 30, null)));

		assertThat(validator.coversMeal(timeline, WINDOW_START, WINDOW_END)).isFalse();
	}

	@Test
	@DisplayName("AC-ME10: FOOD 11:00~11:31 은 1분 겹쳐 true")
	void acMe10_oneMinuteOverlapAtStartIsCovered() {
		TimelineDto timeline = withSlots(List.of(slotOf(PlaceCategory.FOOD, at("11:00"), 31, null)));

		assertThat(validator.coversMeal(timeline, WINDOW_START, WINDOW_END)).isTrue();
	}

	@Test
	@DisplayName("AC-ME10: FOOD 13:29~14:00 은 창 끝에 1분 겹쳐 true")
	void acMe10_oneMinuteOverlapAtEndIsCovered() {
		TimelineDto timeline = withSlots(List.of(slotOf(PlaceCategory.FOOD, at("13:29"), 31, null)));

		assertThat(validator.coversMeal(timeline, WINDOW_START, WINDOW_END)).isTrue();
	}

	@Test
	@DisplayName("AC-ME10: FOOD 13:30~14:30 은 창 끝과 경계만 닿아 false")
	void acMe10_touchingWindowEndIsNotCovered() {
		TimelineDto timeline = withSlots(List.of(slotOf(PlaceCategory.FOOD, at("13:30"), 60, null)));

		assertThat(validator.coversMeal(timeline, WINDOW_START, WINDOW_END)).isFalse();
	}

	@Test
	@DisplayName("AC-ME10: 체류 0분 FOOD 12:00~12:00 이 창 안에 있으면 true")
	void acMe10_zeroStayInsideWindowIsCovered() {
		TimelineDto timeline = withSlots(List.of(slotOf(PlaceCategory.FOOD, at("12:00"), 0, null)));

		assertThat(validator.coversMeal(timeline, WINDOW_START, WINDOW_END)).isTrue();
	}

	@Test
	@DisplayName("AC-ME10: FOOD 가 아닌 SIGHTSEEING 12:00~13:00 은 false")
	void acMe10_nonFoodIsNotCovered() {
		TimelineDto timeline = withSlots(List.of(slotOf(PlaceCategory.SIGHTSEEING, at("12:00"), 60, null)));

		assertThat(validator.coversMeal(timeline, WINDOW_START, WINDOW_END)).isFalse();
	}

	@Test
	@DisplayName("AC-ME10: 슬롯이 0개면 false")
	void acMe10_emptyTimelineIsNotCovered() {
		assertThat(validator.coversMeal(withSlots(List.of()), WINDOW_START, WINDOW_END)).isFalse();
	}
}
