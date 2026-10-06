package com.npjourney.pipeline.fake;

import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.session.entity.SessionCondition;
import java.util.List;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** region 만 보고 권역 샘플 3곳을 돌려주는 Fake. user·theme(LAZY) 연관은 읽지 않는다. */
@Profile("fake")
@Component
public class FakeCandidateSearch implements CandidateSearch {

    @Override
    public CandidateSetDto search(SessionCondition condition) {
        Objects.requireNonNull(condition, "condition");
        ParkName region = condition.getRegion();
        if (region == null) {
            return new CandidateSetDto(List.of(), RelaxationStage.THEME_FALLBACK, List.of());
        }
        return new CandidateSetDto(
                FakePlaceData.candidatesOf(region), RelaxationStage.ALL_CONDITIONS, List.of());
    }
}
