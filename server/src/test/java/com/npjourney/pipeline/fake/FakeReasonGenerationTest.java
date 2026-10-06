package com.npjourney.pipeline.fake;

import static com.npjourney.pipeline.contract.PortContractAssertions.assertReasonsMatchSlots;
import static com.npjourney.pipeline.support.DtoFixtures.candidate;
import static com.npjourney.pipeline.support.DtoFixtures.slot;
import static com.npjourney.pipeline.support.DtoFixtures.timeline;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("FakeReasonGeneration")
class FakeReasonGenerationTest {

	private final FakeReasonGeneration generation = new FakeReasonGeneration();

	private static TimelineDto threeSlotTimeline() {
		return timeline(List.of(slot(1, "첫째 장소"), slot(2, "둘째 장소"), slot(3, "셋째 장소")));
	}

	@Test
	@DisplayName("AC-E11: 슬롯 3개면 결과도 3개이다")
	void returnsOneResultPerSlot() {
		List<ReasonResultDto> results = generation.generate(threeSlotTimeline(), List.of());

		assertThat(results).hasSize(3);
	}

	@Test
	@DisplayName("AC-E11: 결과 seqNo 는 슬롯과 같은 순서로 일치한다")
	void seqNosMatchSlotsInOrder() {
		List<ReasonResultDto> results = generation.generate(threeSlotTimeline(), List.of());

		assertThat(results).extracting(ReasonResultDto::seqNo).containsExactly(1, 2, 3);
	}

	@Test
	@DisplayName("AC-E11: reason 은 비어 있지 않고 해당 슬롯의 placeName 을 포함한다")
	void reasonIsNotBlankAndContainsPlaceName() {
		TimelineDto timeline = threeSlotTimeline();

		List<ReasonResultDto> results = generation.generate(timeline, List.of());

		assertThat(results).hasSize(3);
		for (int i = 0; i < results.size(); i++) {
			assertThat(results.get(i).reason()).isNotBlank().contains(timeline.slots().get(i).placeName());
		}
	}

	@Test
	@DisplayName("AC-E11: 결과는 계약(assertReasonsMatchSlots)을 지킨다")
	void resultSatisfiesContract() {
		TimelineDto timeline = threeSlotTimeline();

		assertReasonsMatchSlots(timeline, generation.generate(timeline, List.of()));
	}

	@Test
	@DisplayName("AC-E11: candidates 는 무시한다 (후보가 있어도 슬롯 수만큼 결과)")
	void candidatesAreIgnored() {
		List<PlaceCandidateDto> candidates = List.of(candidate(101), candidate(102));

		List<ReasonResultDto> results = generation.generate(threeSlotTimeline(), candidates);

		assertThat(results).hasSize(3);
	}

	@Test
	@DisplayName("AC-E12: 슬롯이 0개면 빈 목록이다")
	void emptySlotsReturnEmptyList() {
		assertThat(generation.generate(timeline(List.<TimelineSlotDto>of()), List.of())).isEmpty();
	}

	@Test
	@DisplayName("AC-E12: 슬롯이 0개이고 candidates 가 있어도 빈 목록이다")
	void emptySlotsWithCandidatesReturnEmptyList() {
		assertThat(generation.generate(timeline(List.of()), List.of(candidate(1)))).isEmpty();
	}

	@Test
	@DisplayName("AC-E13: 같은 입력으로 두 번 호출하면 equals 다")
	void sameInputTwiceIsEqual() {
		TimelineDto timeline = threeSlotTimeline();

		assertThat(generation.generate(timeline, List.of())).isEqualTo(generation.generate(timeline, List.of()));
	}
}
