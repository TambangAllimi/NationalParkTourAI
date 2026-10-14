package com.npjourney.journey.edit;

import com.npjourney.journey.dto.JourneyEditRequestDto;

/** 연산 type 별 필수·금지 필드의 교차 검증(형상 검증). 위반은 BusinessException(INVALID_REQUEST). */
public final class EditOperationValidator {

    private EditOperationValidator() {
    }

    /** 연산 배열 순서대로 검사하고 첫 위반을 던진다. 저장 상태는 보지 않는다. */
    public static void validateShape(JourneyEditRequestDto request) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }
}
