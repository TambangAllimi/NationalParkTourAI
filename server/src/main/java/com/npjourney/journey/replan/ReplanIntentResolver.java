package com.npjourney.journey.replan;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.pipeline.dto.PlanInputDto;
import java.util.List;

/**
 * 사유 코드를 계획 입력의 조정값(walkLevel·restMin·transport·candidates)으로 바꾼다. 순수 Java 이며
 * 입력을 바꾸지 않고 새 {@link PlanInputDto} 를 돌려준다.
 */
public final class ReplanIntentResolver {

    private ReplanIntentResolver() {
    }

    /** 코드는 정규화된 집합으로 다루며 입력 순서·중복과 무관하다. */
    public static PlanInputDto resolve(List<ReplanReason> codes, PlanInputDto base) {
        throw new UnsupportedOperationException("S4");
    }
}
