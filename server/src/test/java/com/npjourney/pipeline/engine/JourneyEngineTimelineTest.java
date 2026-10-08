package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.S1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.T1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Input;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.input;
import static com.npjourney.pipeline.engine.EngineFixtures.l1;
import static com.npjourney.pipeline.engine.EngineFixtures.lastSlot;
import static com.npjourney.pipeline.engine.EngineFixtures.route;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineFixtures.RecordingWeights;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JourneyEngine 시각 배정·estimated·빈 후보 (AC-T1~T5, AC-ES1~ES2, AC-E1)")
class JourneyEngineTimelineTest {

	private static final ZoneOffset KST = ZoneOffset.ofHours(9);

	private static TimelineDto planB0() {
		return engine().plan(b0Input(END), b0Matrix());
	}

	private static List<OffsetDateTime> allTimes(TimelineDto timeline) {
		List<OffsetDateTime> times = new ArrayList<>();
		times.add(timeline.departure());
		for (TimelineSlotDto slot : timeline.slots()) {
			times.add(slot.arrival());
			times.add(slot.departure());
		}
		times.add(timeline.returnArrival());
		return times;
	}

	// ---- AC-T1 ----

	@Test
	@DisplayName("AC-T1: B0 슬롯 표(장소·arrival·departure·stayMin·travelToNextMin)")
	void b0SlotsMatchExpectedTable() {
		TimelineDto timeline = planB0();

		assertThat(timeline.slots())
				.extracting(TimelineSlotDto::seqNo, TimelineSlotDto::placeRefId, TimelineSlotDto::arrival,
						TimelineSlotDto::departure, TimelineSlotDto::stayMin, TimelineSlotDto::travelToNextMin)
				.containsExactly(
						tuple(1, T1_ID, at("09:10"), at("10:40"), 90, 10),
						tuple(2, F1_ID, at("10:50"), at("11:50"), 60, 10),
						tuple(3, S1_ID, at("12:00"), at("13:00"), 60, null));
	}

	@Test
	@DisplayName("AC-T1: B0 departure=09:00, originTravelMin=10, returnTravelMin=10, returnArrival=13:10")
	void b0TimelineHeaderMatches() {
		TimelineDto timeline = planB0();

		assertThat(timeline.departure()).isEqualTo(START);
		assertThat(timeline.originTravelMin()).isEqualTo(10);
		assertThat(timeline.returnTravelMin()).isEqualTo(10);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
		assertThat(lastSlot(timeline).travelToNextMin()).isNull();
	}

	// ---- AC-T2 ----

	@Test
	@DisplayName("AC-T2: departure = arrival + stayMin, arrival_i = departure_{i-1} + travelToNextMin_{i-1}, 귀가 = 마지막 departure + returnTravelMin")
	void chainRulesHold() {
		List<PlaceCandidateDto> candidates = b0Candidates();
		TravelTimeMatrix matrix = b0Matrix()
				.with(t1().point(), f1().point(), route(7, false))
				.with(f1().point(), s1().point(), route(13, false))
				.with(s1().point(), O, route(21, false));

		TimelineDto timeline = engine().plan(input(candidates, END), matrix);

		List<TimelineSlotDto> slots = timeline.slots();
		assertThat(slots).hasSize(3);
		for (int i = 0; i < slots.size(); i++) {
			TimelineSlotDto slot = slots.get(i);
			assertThat(slot.departure()).isEqualTo(slot.arrival().plusMinutes(slot.stayMin()));
			if (i > 0) {
				TimelineSlotDto previous = slots.get(i - 1);
				assertThat(slot.arrival()).isEqualTo(previous.departure().plusMinutes(previous.travelToNextMin()));
			}
		}
		assertThat(slots.get(0).travelToNextMin()).isEqualTo(7);
		assertThat(slots.get(1).travelToNextMin()).isEqualTo(13);
		assertThat(timeline.returnTravelMin()).isEqualTo(21);
		assertThat(timeline.returnArrival())
				.isEqualTo(lastSlot(timeline).departure().plusMinutes(timeline.returnTravelMin()));
	}

	// ---- AC-T3 ----

	@Test
	@DisplayName("AC-T3: 슬롯 필드(placeType, placeRefId, category, point, source, sourceUrl)는 후보 값, placeName=name")
	void slotFieldsAreCopiedFromCandidate() {
		TimelineDto timeline = planB0();
		Map<Long, PlaceCandidateDto> byId = Map.of(T1_ID, t1(), F1_ID, f1(), S1_ID, s1());

		for (TimelineSlotDto slot : timeline.slots()) {
			PlaceCandidateDto candidate = byId.get(slot.placeRefId());
			assertThat(candidate).as("slot %d", slot.seqNo()).isNotNull();
			assertThat(slot.placeType()).isEqualTo(candidate.placeType());
			assertThat(slot.category()).isEqualTo(candidate.category());
			assertThat(slot.point()).isEqualTo(candidate.point());
			assertThat(slot.source()).isEqualTo(candidate.source());
			assertThat(slot.sourceUrl()).isEqualTo(candidate.sourceUrl());
			assertThat(slot.placeName()).isEqualTo(candidate.name());
		}
	}

	@Test
	@DisplayName("AC-T3: source·sourceUrl 이 있는 후보(T1)는 그대로, null 인 후보(F1)는 null 그대로")
	void sourceFieldsKeepValueOrNull() {
		TimelineDto timeline = planB0();

		assertThat(timeline.slots().get(0).source()).isEqualTo(t1().source()).isNotNull();
		assertThat(timeline.slots().get(0).sourceUrl()).isEqualTo(t1().sourceUrl()).isNotNull();
		assertThat(timeline.slots().get(1).source()).isNull();
		assertThat(timeline.slots().get(1).sourceUrl()).isNull();
	}

	// ---- AC-T4 ----

	@Test
	@DisplayName("AC-T4(i): START 가 +09:00 이면 모든 출력 시각의 오프셋이 +09:00")
	void outputKeepsKstOffset() {
		TimelineDto timeline = planB0();

		assertThat(allTimes(timeline)).hasSize(8).allSatisfy(time -> assertThat(time.getOffset()).isEqualTo(KST));
	}

	@Test
	@DisplayName("AC-T4(ii): 같은 순간을 Z 로 주면 모든 출력 오프셋이 Z 이고 각 시각은 (i) 과 isEqual")
	void outputKeepsUtcOffsetAndSameInstants() {
		OffsetDateTime startUtc = START.withOffsetSameInstant(ZoneOffset.UTC);
		OffsetDateTime endUtc = END.withOffsetSameInstant(ZoneOffset.UTC);

		TimelineDto kst = planB0();
		TimelineDto utc = engine().plan(input(b0Candidates(), startUtc, endUtc), b0Matrix());

		List<OffsetDateTime> kstTimes = allTimes(kst);
		List<OffsetDateTime> utcTimes = allTimes(utc);
		assertThat(utcTimes).hasSize(kstTimes.size())
				.allSatisfy(time -> assertThat(time.getOffset()).isEqualTo(ZoneOffset.UTC));
		for (int i = 0; i < kstTimes.size(); i++) {
			assertThat(utcTimes.get(i).isEqual(kstTimes.get(i))).as("time #%d", i).isTrue();
		}
	}

	// ---- AC-T5 ----

	@Test
	@DisplayName("AC-T5: 체류 0분(LODGING)·0분 구간이면 arrival == departure, 예외 없음")
	void zeroStayAndZeroTravel() {
		List<PlaceCandidateDto> candidates = List.of(l1());

		TimelineDto timeline = engine().plan(input(candidates, END), uniformMatrix(O, candidates, 0, false));

		assertThat(timeline.slots()).singleElement().satisfies(slot -> {
			assertThat(slot.stayMin()).isZero();
			assertThat(slot.arrival()).isEqualTo(START);
			assertThat(slot.departure()).isEqualTo(slot.arrival());
		});
		assertThat(timeline.returnArrival()).isEqualTo(START);
	}

	// ---- AC-ES1 · ES2 ----

	@Test
	@DisplayName("AC-ES1: 구간 estimated 를 그대로 옮기고, 마지막 슬롯은 travelEstimated=false·travelToNextMin=null")
	void estimatedFlagsAreCopiedPerLeg() {
		TravelTimeMatrix matrix = b0Matrix()
				.with(O, t1().point(), route(10, true))
				.with(t1().point(), f1().point(), route(10, false))
				.with(f1().point(), s1().point(), route(10, true))
				.with(s1().point(), O, route(10, true));

		TimelineDto timeline = engine().plan(b0Input(END), matrix);

		assertThat(timeline.originTravelEstimated()).isTrue();
		assertThat(timeline.slots()).extracting(TimelineSlotDto::travelEstimated).containsExactly(false, true, false);
		assertThat(lastSlot(timeline).travelToNextMin()).isNull();
		assertThat(timeline.returnTravelEstimated()).isTrue();
	}

	@Test
	@DisplayName("AC-ES2: 모든 구간 estimated=false 면 출력의 모든 estimated 가 false")
	void allFalseEstimatedStaysFalse() {
		TimelineDto timeline = planB0();

		assertThat(timeline.slots()).hasSize(3);
		assertThat(timeline.originTravelEstimated()).isFalse();
		assertThat(timeline.returnTravelEstimated()).isFalse();
		assertThat(timeline.slots()).extracting(TimelineSlotDto::travelEstimated).containsOnly(false);
	}

	// ---- AC-E1 ----

	@Test
	@DisplayName("AC-E1: 후보 0개·빈 행렬 → 빈 타임라인, weightOf 0회")
	void emptyCandidatesGiveEmptyTimeline() {
		RecordingWeights weights = RecordingWeights.neutral();

		TimelineDto timeline = engine(weights).plan(input(List.of(), END), TravelTimeMatrix.empty());

		assertThat(timeline.slots()).isEmpty();
		assertThat(timeline.departure()).isEqualTo(START);
		assertThat(timeline.returnArrival()).isEqualTo(START);
		assertThat(timeline.originTravelMin()).isNull();
		assertThat(timeline.returnTravelMin()).isNull();
		assertThat(timeline.originTravelEstimated()).isFalse();
		assertThat(timeline.returnTravelEstimated()).isFalse();
		assertThat(weights.calls()).isEmpty();
	}

	@Test
	@DisplayName("AC-E1: 빈 결과는 AC-T6 assign 직접 호출 결과와 같은 값이다")
	void emptyPlanEqualsEmptyAssign() {
		TimelineDto planned = engine().plan(input(List.of(), END), TravelTimeMatrix.empty());
		TimelineDto assigned = new TimeslotAssigner(new StayTimePolicy(StayTimeProperties.defaults()))
				.assign(input(List.of(), END), List.of(), TravelTimeMatrix.empty());

		assertThat(planned).isEqualTo(assigned);
	}
}
