package com.npjourney.pipeline.orchestration;

import com.npjourney.pipeline.dto.PlanInputDto;
import java.util.Objects;

/** 엔진 입력과 응답·저장용 출발지 이름을 묶은 값. */
public record AssembledPlanInput(PlanInputDto input, String originName) {

    public AssembledPlanInput {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(originName, "originName");
    }
}
