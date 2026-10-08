package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import org.springframework.stereotype.Component;

/**
 * 후보의 체류시간(분)을 결정한다. 우선순위: stayMin, durationMin, 카테고리 기본값(음수는 무시).
 */
@Component
public final class StayTimePolicy {

    private final StayTimeProperties properties;

    public StayTimePolicy(StayTimeProperties properties) {
        this.properties = properties;
    }

    public int stayMinOf(PlaceCandidateDto candidate) {
        if (isUsable(candidate.stayMin())) {
            return candidate.stayMin();
        }
        if (isUsable(candidate.durationMin())) {
            return candidate.durationMin();
        }
        return properties.defaultMinutes().get(candidate.category());
    }

    /** engine-2 체류 축소의 하한. engine-1 계산에는 쓰지 않는다. */
    public int minimumStayMinOf(PlaceCategory category) {
        return properties.minimumMinutes().get(category);
    }

    /** 음수는 잘못된 외부 데이터로 보고 버린다. 0 은 유효하다. */
    private static boolean isUsable(Integer minutes) {
        return minutes != null && minutes >= 0;
    }
}
