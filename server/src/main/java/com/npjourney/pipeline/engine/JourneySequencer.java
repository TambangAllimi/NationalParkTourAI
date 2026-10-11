package com.npjourney.pipeline.engine;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 카테고리 순서로 순위를 만들고, 카테고리마다 상위 후보 풀 안에서 직전 위치 최근접 1곳을 고른다.
 */
final class JourneySequencer {

    /** PlaceCategory 선언 순서와 다르므로 ordinal 대신 이 목록을 쓴다. */
    static final List<PlaceCategory> CATEGORY_ORDER = List.of(
            PlaceCategory.TRAIL,
            PlaceCategory.FOOD,
            PlaceCategory.SIGHTSEEING,
            PlaceCategory.EXPERIENCE,
            PlaceCategory.COMMERCIAL,
            PlaceCategory.LODGING);

    static final int NEAREST_POOL_SIZE = 3;

    private static final Comparator<ScoredCandidate> BY_WEIGHTED_SCORE_DESC =
            Comparator.comparingDouble(ScoredCandidate::weightedScore).reversed();

    /** 후보가 있는 카테고리만 CATEGORY_ORDER 순서로, 각 카테고리 안은 가중 점수 내림차순 안정 정렬(동점은 입력 순서). */
    List<CategoryRanking> rank(List<ScoredCandidate> scored) {
        List<CategoryRanking> rankings = new ArrayList<>();
        for (PlaceCategory category : CATEGORY_ORDER) {
            List<PlaceCandidateDto> ranked = scored.stream()
                    .filter(candidate -> candidate.candidate().category() == category)
                    .sorted(BY_WEIGHTED_SCORE_DESC)
                    .map(ScoredCandidate::candidate)
                    .toList();
            if (!ranked.isEmpty()) {
                rankings.add(new CategoryRanking(category, ranked));
            }
        }
        return List.copyOf(rankings);
    }

    /** 카테고리마다 1곳: 상위 NEAREST_POOL_SIZE 곳 중 직전 위치에서 이동시간이 가장 짧은 곳(동률은 순위 앞). */
    List<PlaceCandidateDto> select(GeoPointDto origin, List<CategoryRanking> rankings, TravelTimeMatrix matrix) {
        List<PlaceCandidateDto> visits = new ArrayList<>();
        GeoPointDto current = origin;
        String currentLabel = LegLookup.ORIGIN_LABEL;
        for (CategoryRanking ranking : rankings) {
            PlaceCandidateDto nearest = nearestInPool(current, currentLabel, ranking.ranked(), matrix);
            visits.add(nearest);
            current = nearest.point();
            currentLabel = LegLookup.labelOf(nearest);
        }
        return List.copyOf(visits);
    }

    /** select 와 같되 방문↔순위 짝을 돌려주고, 직전 방문과의 구간이 maxLegTravelMin 이하인 후보만 풀에 넣는다. */
    List<RankedVisit> selectRanked(
            GeoPointDto origin, List<CategoryRanking> rankings, TravelTimeMatrix matrix, int maxLegTravelMin) {
        throw new UnsupportedOperationException("S4");
    }

    /** 상한 이하 후보로 풀(상위 NEAREST_POOL_SIZE)을 만들어 최근접 1곳을 고른다. 풀이 비면 빈 값. */
    Optional<PlaceCandidateDto> nearestWithinCap(GeoPointDto from, String fromLabel, List<PlaceCandidateDto> ranked,
            TravelTimeMatrix matrix, int maxLegTravelMin) {
        throw new UnsupportedOperationException("S4");
    }

    private static PlaceCandidateDto nearestInPool(
            GeoPointDto from, String fromLabel, List<PlaceCandidateDto> ranked, TravelTimeMatrix matrix) {
        List<PlaceCandidateDto> pool = ranked.subList(0, Math.min(NEAREST_POOL_SIZE, ranked.size()));
        PlaceCandidateDto nearest = pool.get(0);
        int nearestMin = travelMin(matrix, from, fromLabel, nearest);
        for (PlaceCandidateDto candidate : pool.subList(1, pool.size())) {
            int candidateMin = travelMin(matrix, from, fromLabel, candidate);
            if (candidateMin < nearestMin) {
                nearest = candidate;
                nearestMin = candidateMin;
            }
        }
        return nearest;
    }

    private static int travelMin(
            TravelTimeMatrix matrix, GeoPointDto from, String fromLabel, PlaceCandidateDto to) {
        return LegLookup.require(matrix, from, to.point(), fromLabel, LegLookup.labelOf(to)).durationMin();
    }
}
