package com.npjourney.pipeline.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 구현에 무관한 포트 계약 불변식(Handoff 6.4). Fake 테스트가 호출하고,
 * ③④ 실제 구현체 테스트도 같은 메서드로 계약을 확인한다.
 */
public final class PortContractAssertions {

	private PortContractAssertions() {
	}

	/** 같은 category 후보끼리는 score 내림차순(같으면 허용). 카테고리 간 순서는 계약이 아니다. */
	public static void assertScoreDescendingWithinCategory(CandidateSetDto set) {
		set.candidates().stream()
				.collect(Collectors.groupingBy(PlaceCandidateDto::category))
				.forEach((PlaceCategory category, List<PlaceCandidateDto> group) -> {
					for (int i = 1; i < group.size(); i++) {
						assertThat(group.get(i).score())
								.as("%s 카테고리 score 는 내림차순이어야 한다 (index %d)", category, i)
								.isLessThanOrEqualTo(group.get(i - 1).score());
					}
				});
	}

	/** THEME_FALLBACK 이면 후보 없음, 그 외에는 후보 있음 + fallbackThemeIds 없음. 후보 식별자 중복 없음. */
	public static void assertStageConsistent(CandidateSetDto set) {
		if (set.stage() == RelaxationStage.THEME_FALLBACK) {
			assertThat(set.candidates()).as("THEME_FALLBACK 이면 후보가 없어야 한다").isEmpty();
		} else {
			assertThat(set.candidates()).as("%s 단계면 후보가 있어야 한다", set.stage()).isNotEmpty();
			assertThat(set.fallbackThemeIds()).as("폴백이 아니면 fallbackThemeIds 가 없어야 한다").isEmpty();
		}
		List<String> keys = set.candidates().stream()
				.map(c -> c.placeType() + ":" + c.placeRefId())
				.toList();
		assertThat(keys).as("(placeType, placeRefId) 중복 없음").doesNotHaveDuplicates();
	}

	/** origin→c, c→origin, ci→cj(i≠j) 구간이 모두 있고 모든 구간의 시간·거리가 0 이상. */
	public static void assertMatrixComplete(
			GeoPointDto origin, List<PlaceCandidateDto> candidates, TravelTimeMatrix matrix) {
		for (int i = 0; i < candidates.size(); i++) {
			GeoPointDto from = candidates.get(i).point();
			assertThat(matrix.get(origin, from)).as("origin→후보%d 구간", i).isPresent();
			assertThat(matrix.get(from, origin)).as("후보%d→origin 구간", i).isPresent();
			for (int j = 0; j < candidates.size(); j++) {
				if (i != j) {
					assertThat(matrix.get(from, candidates.get(j).point()))
							.as("후보%d→후보%d 구간", i, j).isPresent();
				}
			}
		}
		matrix.legs().values().forEach(route -> {
			assertThat(route.durationMin()).as("durationMin >= 0").isGreaterThanOrEqualTo(0);
			assertThat(route.distanceM()).as("distanceM >= 0").isGreaterThanOrEqualTo(0);
		});
	}

	/** 결과 seqNo 는 중복이 없고, 모두 타임라인 슬라이스 seqNo 의 부분집합. */
	public static void assertReasonsMatchSlots(TimelineDto timeline, List<ReasonResultDto> results) {
		List<Integer> resultSeqNos = results.stream().map(ReasonResultDto::seqNo).toList();
		assertThat(resultSeqNos).as("결과 seqNo 중복 없음").doesNotHaveDuplicates();
		Set<Integer> slotSeqNos = timeline.slots().stream()
				.map(TimelineSlotDto::seqNo)
				.collect(Collectors.toCollection(HashSet::new));
		assertThat(slotSeqNos).as("결과 seqNo 는 슬롯 seqNo 의 부분집합").containsAll(resultSeqNos);
	}

	/** 가중치는 NaN 이 아니고 0 이상. */
	public static void assertWeightNonNegative(double weight) {
		assertThat(weight).as("가중치는 0 이상").isNotNaN().isGreaterThanOrEqualTo(0.0);
	}
}
