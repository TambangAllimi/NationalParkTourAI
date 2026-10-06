package com.npjourney.pipeline.fake;

import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.session.entity.SessionCondition;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** CandidateSearch 의 Fake 뼈대. 동작은 S5 에서 구현한다. */
@Profile("fake")
@Component
public class FakeCandidateSearch implements CandidateSearch {

    @Override
    public CandidateSetDto search(SessionCondition condition) {
        throw new UnsupportedOperationException("S5");
    }
}
