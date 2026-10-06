package com.npjourney.pipeline.fake;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.port.ReasonGeneration;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** ReasonGeneration 의 Fake 뼈대. 동작은 S5 에서 구현한다. */
@Profile("fake")
@Component
public class FakeReasonGeneration implements ReasonGeneration {

    @Override
    public List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates) {
        throw new UnsupportedOperationException("S5");
    }
}
