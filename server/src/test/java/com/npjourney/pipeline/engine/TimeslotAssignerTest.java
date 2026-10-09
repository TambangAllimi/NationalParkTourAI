package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Input;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.dto.TimelineDto;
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
}
