package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.B0_SCHEDULE;
import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.T1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.route;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.stays;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static com.npjourney.pipeline.engine.EngineFixtures.tourMinutes;
import static com.npjourney.pipeline.engine.EngineFixtures.travelEstimates;
import static com.npjourney.pipeline.engine.EngineFixtures.travelsToNext;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("JourneyEngine 휴식 간격 (AC-RE1~RE8)")
class JourneyEngineRestTest {

	private static TimelineDto planB0(OffsetDateTime end, StaminaLevel level, Integer restMin) {
		return engine().plan(inputWith(b0Candidates(), end, level, restMin), b0Matrix());
	}

	// ---- AC-RE1 ----

	@Test
	@DisplayName("AC-RE1: restMin=15 — 방문 사이마다 15분이 더해진다 (F1 11:05, S1 12:30, 귀가 13:40)")
	void acRe1_fifteenMinuteRestBetweenVisits() {
		TimelineDto timeline = planB0(END, null, 15);

		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 11:05~12:05", "21 12:30~13:30");
		assertThat(travelsToNext(timeline)).containsExactly(10, 10, null);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:40"));
	}

	@Test
	@DisplayName("AC-RE1: 각 쌍에서 arrival(i+1) - departure(i) - travelToNextMin(i) == 15")
	void acRe1_gapBetweenVisitsEqualsRestMin() {
		TimelineDto timeline = planB0(END, null, 15);
		List<TimelineSlotDto> slots = timeline.slots();

		assertThat(slots).hasSize(3);
		for (int i = 0; i + 1 < slots.size(); i++) {
			TimelineSlotDto current = slots.get(i);
			OffsetDateTime expectedWithoutRest = current.departure().plusMinutes(current.travelToNextMin());
			assertThat(slots.get(i + 1).arrival()).isEqualTo(expectedWithoutRest.plusMinutes(15));
		}
	}

	// ---- AC-RE2 ----

	@Test
	@DisplayName("AC-RE2: restMin=30 — F1 11:20, S1 13:00, 귀가 14:10")
	void acRe2_thirtyMinuteRest() {
		TimelineDto timeline = planB0(END, null, 30);

		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 11:20~12:20", "21 13:00~14:00");
		assertThat(timeline.returnArrival()).isEqualTo(at("14:10"));
	}

	// ---- AC-RE3 ----

	@ParameterizedTest(name = "AC-RE3: restMin={0} 은 휴식 없음 — B0 표와 같다")
	@NullSource
	@ValueSource(ints = {0, -5})
	void acRe3_missingOrNonPositiveRestMeansNoRest(Integer restMin) {
		TimelineDto timeline = planB0(END, null, restMin);

		assertThat(schedule(timeline)).isEqualTo(B0_SCHEDULE);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
	}

	// ---- AC-RE4 ----

	@Test
	@DisplayName("AC-RE4: 방문이 1곳이면 휴식이 없다 — 첫 방문 앞·귀가 구간 앞에는 두지 않는다")
	void acRe4_noRestBeforeFirstOrAfterLast() {
		List<PlaceCandidateDto> candidates = List.of(t1());

		TimelineDto timeline = engine().plan(
				inputWith(candidates, END, null, 30), uniformMatrix(candidates));

		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40");
		assertThat(timeline.originTravelMin()).isEqualTo(10);
		assertThat(timeline.returnTravelMin()).isEqualTo(10);
		assertThat(timeline.returnArrival()).isEqualTo(at("10:50"));
	}

	// ---- AC-RE5 ----

	@Test
	@DisplayName("AC-RE5(i): END 13:20 — 휴식 없음이면 3슬롯(귀가 13:10)")
	void acRe5_withoutRestThreeSlotsFit() {
		TimelineDto timeline = planB0(at("13:20"), null, null);

		assertThat(timeline.slots()).hasSize(3);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
	}

	@Test
	@DisplayName("AC-RE5(i): END 13:20, restMin=15 — 귀가 13:40 > 13:20 이라 S1 을 제거해 [T1,F1], 귀가 12:15")
	void acRe5_restPushesReturnPastDeadlineSoLastVisitIsDropped() {
		TimelineDto timeline = planB0(at("13:20"), null, 15);

		assertThat(refIds(timeline)).containsExactly(T1_ID, 11L);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 11:05~12:05");
		assertThat(timeline.returnArrival()).isEqualTo(at("12:15"));
	}

	@Test
	@DisplayName("AC-RE5(ii): restMin=30, END 12:30 — 귀가가 마감과 같은 12:30 이면 허용 ([T1,F1])")
	void acRe5_returnEqualToDeadlineIsAllowedWithRest() {
		TimelineDto timeline = planB0(at("12:30"), null, 30);

		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 11:20~12:20");
		assertThat(timeline.returnArrival()).isEqualTo(at("12:30"));
	}

	@Test
	@DisplayName("AC-RE5(ii): restMin=30, END 12:29 — F1 도 제거되고 식사 삽입도 마감 때문에 폐기되어 [T1], 귀가 10:50")
	void acRe5_oneMinuteLaterDeadlineDropsFoodAndInsertionIsDiscarded() {
		TimelineDto timeline = planB0(at("12:29"), null, 30);

		assertThat(refIds(timeline)).containsExactly(T1_ID);
		assertThat(timeline.returnArrival()).isEqualTo(at("10:50"));
	}

	// ---- AC-RE6 ----

	@Test
	@DisplayName("AC-RE6: LIGHT·restMin=45 — 탐방 230(휴식 제외) ≤ 300 이라 축소 없음, F1 11:35, S1 13:30, 귀가 14:40")
	void acRe6_restIsNotCountedInTourMinutes() {
		TimelineDto timeline = planB0(END, StaminaLevel.LIGHT, 45);

		assertThat(stays(timeline)).containsExactly(90, 60, 60);
		assertThat(tourMinutes(timeline)).isEqualTo(230);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 11:35~12:35", "21 13:30~14:30");
		assertThat(timeline.returnArrival()).isEqualTo(at("14:40"));
	}

	// ---- AC-RE7 ----

	@Test
	@DisplayName("AC-RE7: restMin=15 에서도 estimated 는 구간 값 그대로이고 travelToNextMin 은 휴식을 합산하지 않는다")
	void acRe7_estimatedFlagsAndPureTravelAreKept() {
		TravelTimeMatrix matrix = b0Matrix()
				.with(O, t1().point(), route(10, true))
				.with(t1().point(), f1().point(), route(10, false))
				.with(f1().point(), s1().point(), route(10, true))
				.with(s1().point(), O, route(10, true));

		TimelineDto timeline = engine().plan(inputWith(b0Candidates(), END, null, 15), matrix);

		assertThat(timeline.originTravelEstimated()).isTrue();
		assertThat(travelEstimates(timeline)).containsExactly(false, true, false);
		assertThat(timeline.returnTravelEstimated()).isTrue();
		assertThat(travelsToNext(timeline)).containsExactly(10, 10, null);
	}

	// ---- AC-RE8 ----

	@Test
	@DisplayName("AC-RE8: restMin=1000 이어도 예외 없이 [T1] 만 남는다 (T1 09:10~10:40, 귀가 10:50)")
	void acRe8_hugeRestDropsEverythingButFirstVisit() {
		TimelineDto timeline = planB0(END, null, 1000);

		assertThat(refIds(timeline)).containsExactly(T1_ID);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40");
		assertThat(timeline.returnArrival()).isEqualTo(at("10:50"));
	}
}
