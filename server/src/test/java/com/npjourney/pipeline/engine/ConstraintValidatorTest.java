package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.dto.TimelineDto;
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
}
