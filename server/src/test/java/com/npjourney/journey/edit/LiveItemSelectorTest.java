package com.npjourney.journey.edit;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** JRN-06 현재·다음 판정표(AC-ED-L1). 시계 없는 순수 함수이므로 now 를 명시한다. */
@DisplayName("LiveItemSelector (AC-ED-L1 판정표, Spring 없음)")
class LiveItemSelectorTest {

	private static final ZoneOffset KST = ZoneOffset.ofHours(9);

	private static OffsetDateTime at(String hhmm) {
		return OffsetDateTime.of(2026, 10, 17, 0, 0, 0, 0, KST).with(LocalTime.parse(hhmm));
	}

	private static JourneyItemResponseDto item(long itemId, int seqNo, String arrival, String departure,
			boolean completed) {
		return new JourneyItemResponseDto(itemId, seqNo, PlaceType.LOCAL_POI, 910_000L + seqNo, "장소-" + seqNo,
				PlaceCategory.SIGHTSEEING, 35.4, 126.8, arrival == null ? null : at(arrival),
				departure == null ? null : at(departure), 60, seqNo < 3 ? 10 : null, false, completed, null,
				DataSource.PLAN_B_PUBLIC, null, AddedVia.INITIAL);
	}

	/** A 09:00~10:00, B 10:30~11:30, C 12:00~13:00 (모두 미완료). */
	private static List<JourneyItemResponseDto> threeItems() {
		return List.of(item(101, 1, "09:00", "10:00", false), item(102, 2, "10:30", "11:30", false),
				item(103, 3, "12:00", "13:00", false));
	}

	private static void assertSelection(List<JourneyItemResponseDto> items, String now, Long currentId, Long nextId) {
		LiveSelection selection = LiveItemSelector.select(items, at(now));

		assertThat(selection.current() == null ? null : selection.current().itemId()).as("now=%s current", now)
				.isEqualTo(currentId);
		assertThat(selection.next() == null ? null : selection.next().itemId()).as("now=%s next", now)
				.isEqualTo(nextId);
	}

	@Test
	@DisplayName("AC-ED-L1 첫 도착 전: current=null, next=1번")
	void beforeFirstArrival() {
		assertSelection(threeItems(), "08:00", null, 101L);
	}

	@Test
	@DisplayName("AC-ED-L1 체류 중(arrival ≤ now < departure): current=그 항목, next=다음 항목")
	void duringStay() {
		assertSelection(threeItems(), "09:30", 101L, 102L);
		assertSelection(threeItems(), "10:59", 102L, 103L);
	}

	@Test
	@DisplayName("AC-ED-L1 now == arrival 이면 current 이다(도착 순간부터 체류 중)")
	void atArrivalInstantIsCurrent() {
		assertSelection(threeItems(), "09:00", 101L, 102L);
		assertSelection(threeItems(), "10:30", 102L, 103L);
	}

	@Test
	@DisplayName("AC-ED-L1 now == departure 이면 current=null(이동 시작), next=다음 항목")
	void atDepartureInstantIsTravelling() {
		assertSelection(threeItems(), "10:00", null, 102L);
	}

	@Test
	@DisplayName("AC-ED-L1 이동 중(앞 항목 출발 후 다음 도착 전): current=null, next=다음 항목")
	void whileTravelling() {
		assertSelection(threeItems(), "10:15", null, 102L);
		assertSelection(threeItems(), "11:45", null, 103L);
	}

	@Test
	@DisplayName("AC-ED-L1 마지막 항목 체류 중: current=그 항목, next=null")
	void duringLastStay() {
		assertSelection(threeItems(), "12:30", 103L, null);
	}

	@Test
	@DisplayName("AC-ED-L1 마지막 출발 이후(출발 순간 포함): current·next 모두 null")
	void afterLastDeparture() {
		assertSelection(threeItems(), "13:00", null, null);
		assertSelection(threeItems(), "15:00", null, null);
	}

	@Test
	@DisplayName("AC-ED-L1 모든 항목이 완료면 어느 시각이든 current·next 모두 null")
	void everythingCompleted() {
		List<JourneyItemResponseDto> items = List.of(item(101, 1, "09:00", "10:00", true),
				item(102, 2, "10:30", "11:30", true), item(103, 3, "12:00", "13:00", true));

		assertSelection(items, "08:00", null, null);
		assertSelection(items, "09:30", null, null);
		assertSelection(items, "12:30", null, null);
	}

	@Test
	@DisplayName("AC-ED-L1 체류 중이지만 이미 완료 처리된 항목은 건너뛴다(current=null, next=다음 미완료)")
	void completedCurrentItemIsSkipped() {
		List<JourneyItemResponseDto> items = List.of(item(101, 1, "09:00", "10:00", true),
				item(102, 2, "10:30", "11:30", false), item(103, 3, "12:00", "13:00", false));

		assertSelection(items, "09:30", null, 102L);
	}

	@Test
	@DisplayName("AC-ED-L1 시간이 지났는데 미완료인 항목은 current·next 모두 아니고 다음 항목이 있으면 그것이 next 다")
	void overdueUncompletedItemIsNeitherCurrentNorNext() {
		assertSelection(threeItems(), "11:45", null, 103L);
		assertSelection(threeItems(), "12:10", 103L, null);
	}

	@Test
	@DisplayName("AC-ED-L1 체류 0분 항목(arrival == departure)은 current 가 될 수 없고 도착 전까지는 next 가 될 수 있다")
	void zeroMinuteStayIsNeverCurrent() {
		List<JourneyItemResponseDto> items = List.of(item(101, 1, "09:00", "09:00", false),
				item(102, 2, "10:00", "11:00", false));

		assertSelection(items, "08:59", null, 101L);
		assertSelection(items, "09:00", null, 102L);
	}

	@Test
	@DisplayName("AC-ED-L1 arrival·departure 가 없는 항목은 판정 대상이 아니다")
	void itemsWithoutTimesAreIgnored() {
		List<JourneyItemResponseDto> items = List.of(item(101, 1, null, null, false),
				item(102, 2, "10:00", null, false), item(103, 3, "12:00", "13:00", false));

		assertSelection(items, "09:00", null, 103L);
	}

	@Test
	@DisplayName("AC-ED-L1 항목이 없으면 current·next 모두 null 이다")
	void emptyItems() {
		assertSelection(List.of(), "09:00", null, null);
	}

	@Test
	@DisplayName("AC-ED-L1 current 와 next 는 seqNo 오름차순의 첫 항목이다(시간이 겹쳐도 앞 번호가 current)")
	void firstBySeqNoWins() {
		List<JourneyItemResponseDto> overlapping = List.of(item(101, 1, "09:00", "11:00", false),
				item(102, 2, "10:00", "12:00", false), item(103, 3, "13:00", "14:00", false));

		assertSelection(overlapping, "10:30", 101L, 103L);
	}
}
