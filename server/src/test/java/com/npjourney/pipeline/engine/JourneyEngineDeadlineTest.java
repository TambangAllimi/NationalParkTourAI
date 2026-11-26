package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.S1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.S2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.S3_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.S4_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.T1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Input;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.input;
import static com.npjourney.pipeline.engine.EngineFixtures.lastSlot;
import static com.npjourney.pipeline.engine.EngineFixtures.pointOf;
import static com.npjourney.pipeline.engine.EngineFixtures.poi;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.sightseeing;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.withLeg;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JourneyEngine 귀가 마감·교체·제거 (AC-D1~D8)")
class JourneyEngineDeadlineTest {

	private static List<PlaceCandidateDto> b0Plus(PlaceCandidateDto... extra) {
		List<PlaceCandidateDto> candidates = new ArrayList<>(b0Candidates());
		candidates.addAll(List.of(extra));
		return List.copyOf(candidates);
	}

	private static TimelineDto plan(List<PlaceCandidateDto> candidates, TravelTimeMatrix matrix, OffsetDateTime end) {
		return engine().plan(input(candidates, end), matrix);
	}

	// ---- AC-D2 Given ----

	private static TimelineDto planD2() {
		List<PlaceCandidateDto> candidates = b0Plus(sightseeing(S2_ID, 0.6));
		TravelTimeMatrix matrix = withLeg(uniformMatrix(candidates), pointOf(S2_ID), O, 2);
		return plan(candidates, matrix, at("13:05"));
	}

	// ---- AC-D5 · D6 Given: B0 + F2(score 0.5, stayMin 30) ----

	private static List<PlaceCandidateDto> d5Candidates() {
		return b0Plus(poi(F2_ID, PlaceCategory.FOOD, 0.5, 30));
	}

	private static TimelineDto planD4() {
		return engine().plan(b0Input(at("12:30")), b0Matrix());
	}

	private static TimelineDto planD6() {
		List<PlaceCandidateDto> candidates = d5Candidates();
		return plan(candidates, uniformMatrix(candidates), at("11:00"));
	}

	// ---- AC-D1 ----

	@Test
	@DisplayName("AC-D1: 귀가가 마감과 같으면(13:10) 허용 → B0 결과와 동일")
	void returnExactlyAtDeadlineIsAllowed() {
		TimelineDto atDeadline = engine().plan(b0Input(at("13:10")), b0Matrix());
		TimelineDto relaxed = engine().plan(b0Input(END), b0Matrix());

		assertThat(atDeadline.slots()).hasSize(3);
		assertThat(atDeadline.returnArrival()).isEqualTo(at("13:10"));
		assertThat(atDeadline).isEqualTo(relaxed);
	}

	// ---- AC-D2 ----

	@Test
	@DisplayName("AC-D2: 마감 초과 시 마지막 방문을 다음 순위 S2 로 교체 → [T1, F1, S2], 귀가 13:02")
	void lastVisitReplacedByNextRanked() {
		TimelineDto timeline = planD2();

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, S2_ID);
		assertThat(lastSlot(timeline).arrival()).isEqualTo(at("12:00"));
		assertThat(lastSlot(timeline).departure()).isEqualTo(at("13:00"));
		assertThat(timeline.returnTravelMin()).isEqualTo(2);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:02"));
	}

	// ---- AC-D3 ----

	@Test
	@DisplayName("AC-D3: 교체는 순위 순 — S2(13:08 초과) 다음 S3(13:03) 에서 멈춘다(S4 가 더 가까워도 시도 전)")
	void replacementFollowsRankOrder() {
		List<PlaceCandidateDto> candidates = b0Plus(
				sightseeing(S2_ID, 0.6), sightseeing(S3_ID, 0.5), sightseeing(S4_ID, 0.4));
		TravelTimeMatrix matrix = uniformMatrix(candidates);
		matrix = withLeg(matrix, pointOf(S2_ID), O, 8);
		matrix = withLeg(matrix, pointOf(S3_ID), O, 3);
		matrix = withLeg(matrix, pointOf(S4_ID), O, 1);

		TimelineDto timeline = plan(candidates, matrix, at("13:05"));

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, S3_ID);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:03"));
	}

	// ---- AC-D4 ----

	@Test
	@DisplayName("AC-D4: 마지막 카테고리 후보를 모두 시도해도 초과하면 제거 → [T1, F1], 귀가 12:00")
	void lastVisitDroppedWhenCategoryExhausted() {
		TimelineDto timeline = planD4();

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID);
		assertThat(lastSlot(timeline).travelToNextMin()).isNull();
		assertThat(lastSlot(timeline).travelEstimated()).isFalse();
		assertThat(timeline.returnTravelMin()).isEqualTo(10);
		assertThat(timeline.returnArrival()).isEqualTo(at("12:00"));
	}

	// ---- AC-D5 ----

	@Test
	@DisplayName("AC-D5: S1 제거 후 새 마지막 F1 도 초과하면 F2 로 교체 → [T1, F2], 귀가 11:30(== 마감)")
	void dropThenReplaceNewLast() {
		List<PlaceCandidateDto> candidates = d5Candidates();

		TimelineDto timeline = plan(candidates, uniformMatrix(candidates), at("11:30"));

		assertThat(refIds(timeline)).containsExactly(T1_ID, F2_ID);
		assertThat(lastSlot(timeline).arrival()).isEqualTo(at("10:50"));
		assertThat(lastSlot(timeline).departure()).isEqualTo(at("11:20"));
		assertThat(timeline.returnArrival()).isEqualTo(at("11:30"));
	}

	// ---- AC-D6 ----

	@Test
	@DisplayName("AC-D6: FOOD 까지 소진되면 다시 제거 → [T1], 귀가 10:50")
	void dropAgainAfterCategoryExhausted() {
		TimelineDto timeline = planD6();

		assertThat(refIds(timeline)).containsExactly(T1_ID);
		assertThat(timeline.slots().get(0).seqNo()).isEqualTo(1);
		assertThat(timeline.returnArrival()).isEqualTo(at("10:50"));
	}

	// ---- AC-D7 ----

	@Test
	@DisplayName("AC-D7: END == START 이면 모두 제거되어 빈 타임라인, 예외 없음")
	void everythingDroppedWhenEndEqualsStart() {
		TimelineDto timeline = engine().plan(b0Input(START), b0Matrix());

		assertThat(timeline).isEqualTo(new TimelineDto(START, null, false, List.of(), null, false, START));
	}

	@Test
	@DisplayName("AC-D7: END < START 여도 예외 없이 같은 빈 타임라인")
	void everythingDroppedWhenEndBeforeStart() {
		assertThatCode(() -> engine().plan(b0Input(START.minusHours(1)), b0Matrix())).doesNotThrowAnyException();

		TimelineDto timeline = engine().plan(b0Input(START.minusHours(1)), b0Matrix());

		assertThat(timeline).isEqualTo(new TimelineDto(START, null, false, List.of(), null, false, START));
	}

	// ---- AC-D8 ----

	@Test
	@DisplayName("AC-D8: D2·D4·D6 의 남은 앞부분 장소·순서는 마감이 넉넉한 B0 의 앞부분과 같다")
	void frontVisitsStayFixed() {
		List<Long> b0 = refIds(engine().plan(b0Input(END), b0Matrix()));

		assertThat(b0).containsExactly(T1_ID, F1_ID, S1_ID);
		assertThat(refIds(planD2()).subList(0, 2)).isEqualTo(b0.subList(0, 2));
		assertThat(refIds(planD4())).isEqualTo(b0.subList(0, 2));
		assertThat(refIds(planD6())).isEqualTo(b0.subList(0, 1));
	}
}
