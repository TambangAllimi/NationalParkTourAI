package com.npjourney.pipeline.fake;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.port.ConditionExtraction;
import java.util.List;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 아무것도 추출하지 않는 Fake. 인자 내용은 보지 않는다. */
@Profile("fake")
@Component
public class FakeConditionExtraction implements ConditionExtraction {

    @Override
    public ExtractedConditionDto extract(String userText, ExtractedConditionDto alreadyInput) {
        Objects.requireNonNull(userText, "userText");
        return ExtractedConditionDto.empty();
    }

    @Override
    public List<ReplanReason> interpretReplan(String reasonText) {
        Objects.requireNonNull(reasonText, "reasonText");
        return List.of();
    }
}
