package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Input;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.B0_SCHEDULE;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("TimeslotAssigner (AC-T6)")
class TimeslotAssignerTest {

	private final TimeslotAssigner assigner =
			new TimeslotAssigner(new StayTimePolicy(StayTimeProperties.defaults()));

	@Test
	@DisplayName("AC-T6: 방문이 비면 빈 타임라인(slots=[], departure=returnArrival=START, 이동 null, estimated false)")
	void emptyVisitsGiveEmptyTimeline() {
		TimelineDto timeline = assigner.assign(b0Input(END), List.of(), b0Matrix());

		assertThat(timeline).isEqualTo(new TimelineDto(START, null, false, List.of(), null, false, START));
	}

	// ---- engine-2 확장: AC-RE9 ----

	private static final List<PlaceCandidateDto> VISITS = List.of(t1(), f1(), s1());

	@Test
	@DisplayName("AC-RE9(i): 3인자 assign(restMin=null) 은 engine-1 AC-T1 표(B0)와 같다")
	void acRe9_threeArgAssignWithoutRestMatchesB0() {
		TimelineDto timeline = assigner.assign(b0Input(END), VISITS, b0Matrix());

		assertThat(schedule(timeline)).isEqualTo(B0_SCHEDULE);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
	}

	@Test
	@DisplayName("AC-RE9(ii): 4인자 assign(stays=[90,30,60]) 은 F1 stayMin=30, departure == arrival + 30")
	void acRe9_fourArgAssignUsesExplicitStays() {
		TimelineDto timeline = assigner.assign(b0Input(END), VISITS, List.of(90, 30, 60), b0Matrix());

		TimelineSlotDto food = timeline.slots().get(1);
		assertThat(food.stayMin()).isEqualTo(30);
		assertThat(food.departure()).isEqualTo(food.arrival().plusMinutes(30));
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 10:50~11:20", "21 11:30~12:30");
		assertThat(timeline.returnArrival()).isEqualTo(at("12:40"));
	}

	@Test
	@DisplayName("AC-RE9(iii): restMin=15 인 3인자 assign 에서 F1 arrival 은 11:05")
	void acRe9_threeArgAssignAppliesRestMin() {
		TimelineDto timeline = assigner.assign(
				inputWith(b0Candidates(), END, null, 15), VISITS, b0Matrix());

		assertThat(timeline.slots().get(1).arrival()).isEqualTo(at("11:05"));
	}

	@Test
	@DisplayName("AC-RE9: 4인자 assign 도 restMin 을 적용하고 휴식은 stayMin·travelToNextMin 에 합산하지 않는다")
	void acRe9_fourArgAssignAppliesRestMin() {
		TimelineDto timeline = assigner.assign(
				inputWith(b0Candidates(), END, null, 15), VISITS, List.of(90, 60, 60), b0Matrix());

		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 11:05~12:05", "21 12:30~13:30");
		assertThat(timeline.slots()).extracting(TimelineSlotDto::travelToNextMin).containsExactly(10, 10, null);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:40"));
	}
}
