package com.npjourney.session.policy;

/** 현재 조건과 추출 결과의 값이 달라 반영하지 않은 필드 1건. field 는 ExtractedConditionDto 컴포넌트 이름, 값은 문자열(enum 은 name()). */
public record ConditionConflict(String field, String formValue, String extractedValue) {
}
