package com.npjourney.record.service;

import static com.npjourney.record.support.StoryFixtures.NAEJANG_LOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.record.dto.VisitLogDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** fake 프로필용 Step F 문구(AC-ST-H4). Spring 없음. */
@DisplayName("FakeStoryGeneration 결정적 문구 (단위)")
class FakeStoryGenerationTest {

	private final FakeStoryGeneration generation = new FakeStoryGeneration();

	@Test
	@DisplayName("AC-ST-H4 NAEJANG_LOG → 첫 장소 이름과 장소 수(4곳)로 만든 문구")
	void naejangSentence() {
		assertThat(generation.generate(NAEJANG_LOG)).isEqualTo(
				"내장산 일주문~내장사 탐방로에서 시작해 4곳을 다녀온 하루를 기록했다.\n\n(샘플 여행기 — 로컬 LLM 없이 만든 문구)");
	}

	@Test
	@DisplayName("AC-ST-H4 방문 장소 없이 일기만 있으면 두 번째 문구, 같은 입력은 같은 결과")
	void noPlaceSentence() {
		VisitLogDto diaryOnly = new VisitLogDto(List.of(), null, "일기만 있다");

		String first = generation.generate(diaryOnly);

		assertThat(first).isEqualTo("오늘의 기록을 바탕으로 쓴 여행기다.\n\n(샘플 여행기 — 로컬 LLM 없이 만든 문구)");
		assertThat(generation.generate(diaryOnly)).isEqualTo(first);
	}

	@Test
	@DisplayName("AC-ST-H4 null → NullPointerException, 빈 입력 → IllegalArgumentException")
	void rejectsCallerBugs() {
		assertThatThrownBy(() -> generation.generate(null)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> generation.generate(new VisitLogDto(List.of(), null, null)))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
