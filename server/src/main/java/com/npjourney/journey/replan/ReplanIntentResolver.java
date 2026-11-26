package com.npjourney.journey.replan;

import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.orchestration.PlanInputAssembler;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 사유 코드를 계획 입력의 조정값(walkLevel·restMin·transport·candidates)으로 바꾼다. 순수 Java 이며
 * 입력을 바꾸지 않고 새 {@link PlanInputDto} 를 돌려준다.
 */
public final class ReplanIntentResolver {

    /** 실내 우선(WEATHER) 규칙에서 제외하는 야외 카테고리. 실내 여부 필드가 생기기 전의 임시 근사다. */
    private static final Set<PlaceCategory> OUTDOOR_CATEGORIES =
            EnumSet.of(PlaceCategory.TRAIL, PlaceCategory.SIGHTSEEING);
    private static final int NO_REST_MIN = 0;

    private ReplanIntentResolver() {
    }

    /** 코드는 정규화된 집합으로 다루며 입력 순서·중복과 무관하다. UNAVAILABLE 은 조정 없이 무시한다. */
    public static PlanInputDto resolve(List<ReplanReason> codes, PlanInputDto base) {
        Set<ReplanReason> applied = EnumSet.noneOf(ReplanReason.class);
        codes.stream().filter(Objects::nonNull).forEach(applied::add);

        WalkLevel walkLevel = base.walkLevel();
        List<PlaceCandidateDto> candidates = base.candidates();
        if (applied.contains(ReplanReason.REDUCE_WALK)) {
            walkLevel = lowered(walkLevel);
            candidates = withinDifficulty(candidates, walkLevel);
        }
        if (applied.contains(ReplanReason.WEATHER)) {
            candidates = preferIndoor(candidates);
        }
        Integer restMin = base.restMin();
        if (applied.contains(ReplanReason.ADD_REST)) {
            restMin = raisedRestMin(restMin);
        }
        TransportType transport =
                applied.contains(ReplanReason.PREFER_TRANSIT) ? TransportType.PUBLIC_TRANSPORT : base.transport();
        return new PlanInputDto(candidates, base.origin(), base.startTime(), base.endTime(), base.returnPoint(),
                restMin, transport, walkLevel, base.staminaLevel(), base.companion(), base.lockedItems());
    }

    private static WalkLevel lowered(WalkLevel level) {
        return switch (level) {
            case HARD -> WalkLevel.NORMAL;
            case NORMAL, EASY -> WalkLevel.EASY;
        };
    }

    /** 난이도가 없는 후보(POI)는 통과한다. 결과가 비어도 되돌리지 않는다. */
    private static List<PlaceCandidateDto> withinDifficulty(List<PlaceCandidateDto> candidates, WalkLevel level) {
        List<Difficulty> allowed = level.allowedDifficulties();
        return candidates.stream()
                .filter(candidate -> candidate.difficulty() == null || allowed.contains(candidate.difficulty()))
                .toList();
    }

    /** 야외 후보를 빼고, 남는 것이 없으면 빼기 전 목록을 그대로 쓴다. */
    private static List<PlaceCandidateDto> preferIndoor(List<PlaceCandidateDto> candidates) {
        List<PlaceCandidateDto> indoor = candidates.stream()
                .filter(candidate -> !OUTDOOR_CATEGORIES.contains(candidate.category()))
                .toList();
        return indoor.isEmpty() ? candidates : indoor;
    }

    private static Integer raisedRestMin(Integer current) {
        int currentMin = current == null ? NO_REST_MIN : current;
        return Math.max(currentMin, PlanInputAssembler.OFTEN_REST_MIN);
    }
}
