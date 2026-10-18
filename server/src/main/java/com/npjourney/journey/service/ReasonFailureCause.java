package com.npjourney.journey.service;

/** 추천 이유 생성(Step E)을 FAILED 로 바꾼 사유. event_log payload 와 로그에만 남고 응답에는 노출하지 않는다. */
public enum ReasonFailureCause {
    LLM_CALL_FAILED,
    PORT_ERROR,
    TIMEOUT,
    EMPTY_RESULT,
    EXECUTOR_REJECTED,
    INVALID_TIMELINE,
    SAVE_FAILED,
    STALE_PENDING
}
