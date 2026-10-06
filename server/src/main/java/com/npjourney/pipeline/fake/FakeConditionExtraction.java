package com.npjourney.pipeline.fake;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.port.ConditionExtraction;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** ConditionExtraction 의 Fake 뼈대. 동작은 S5 에서 구현한다. */
@Profile("fake")
@Component
public class FakeConditionExtraction implements ConditionExtraction {

    @Override
    public ExtractedConditionDto extract(String userText, ExtractedConditionDto alreadyInput) {
        throw new UnsupportedOperationException("S5");
    }

    @Override
    public List<ReplanReason> interpretReplan(String reasonText) {
        throw new UnsupportedOperationException("S5");
    }
}
