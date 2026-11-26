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

    private static final int NO_LEG_LIMIT = Integer.MAX_VALUE;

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
        return selectRanked(origin, rankings, matrix, NO_LEG_LIMIT).stream()
                .map(RankedVisit::candidate)
                .toList();
    }

    /**
     * select 와 같되 방문↔순위 짝을 돌려주고, 직전 방문과의 구간이 maxLegTravelMin 이하인 후보만 풀에 넣는다.
     * 풀이 빈 카테고리는 제외한다. 첫 방문은 출발 구간이라 상한을 적용하지 않는다.
     */
    List<RankedVisit> selectRanked(
            GeoPointDto origin, List<CategoryRanking> rankings, TravelTimeMatrix matrix, int maxLegTravelMin) {
        List<RankedVisit> visits = new ArrayList<>();
        GeoPointDto current = origin;
        String currentLabel = LegLookup.ORIGIN_LABEL;
        for (CategoryRanking ranking : rankings) {
            int legLimit = visits.isEmpty() ? NO_LEG_LIMIT : maxLegTravelMin;
            Optional<PlaceCandidateDto> nearest =
                    nearestWithinCap(current, currentLabel, ranking.ranked(), matrix, legLimit);
            if (nearest.isEmpty()) {
                continue;
            }
            visits.add(new RankedVisit(ranking, nearest.get()));
            current = nearest.get().point();
            currentLabel = LegLookup.labelOf(nearest.get());
        }
        return List.copyOf(visits);
    }

    /**
     * 순위 순으로 from 에서의 구간이 maxLegTravelMin 이하인 후보를 NEAREST_POOL_SIZE 곳까지 풀에 넣고,
     * 그 풀에서 이동시간이 가장 짧은 1곳을 고른다(동률은 순위 앞). 풀이 비면 빈 값.
     */
    Optional<PlaceCandidateDto> nearestWithinCap(GeoPointDto from, String fromLabel, List<PlaceCandidateDto> ranked,
            TravelTimeMatrix matrix, int maxLegTravelMin) {
        PlaceCandidateDto nearest = null;
        int nearestMin = 0;
        int poolSize = 0;
        for (PlaceCandidateDto candidate : ranked) {
            if (poolSize == NEAREST_POOL_SIZE) {
                break;
            }
            int candidateMin = travelMin(matrix, from, fromLabel, candidate);
            if (candidateMin > maxLegTravelMin) {
                continue;
            }
            poolSize++;
            if (nearest == null || candidateMin < nearestMin) {
                nearest = candidate;
                nearestMin = candidateMin;
            }
        }
        return Optional.ofNullable(nearest);
    }

    private static int travelMin(
            TravelTimeMatrix matrix, GeoPointDto from, String fromLabel, PlaceCandidateDto to) {
        return LegLookup.require(matrix, from, to.point(), fromLabel, LegLookup.labelOf(to)).durationMin();
    }
}
