package com.npjourney.session.dto;

import com.npjourney.pipeline.dto.ExtractedConditionDto;

/** 내부 전달용(JSON 으로 나가지 않음). tx1 이 SessionRefineService 에 돌려주는 응답과 칩 반영 후 현재 조건 스냅샷. */
public record RefineInputResult(SessionConditionResponseDto response, ExtractedConditionDto currentCondition) {
}
