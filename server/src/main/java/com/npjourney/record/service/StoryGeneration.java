package com.npjourney.record.service;

import com.npjourney.record.dto.VisitLogDto;

/**
 * Step F(AI 여행기 생성) 계약. record 가 소유하고, 실제 구현은 LLM 패키지의 Step F 서비스, fake 프로필 구현은
 * {@link FakeStoryGeneration} 이다(의존성 역전).
 * 트랜잭션 밖에서 호출한다.
 */
public interface StoryGeneration {

    /**
     * 방문 기록으로 여행기 본문을 만든다.
     *
     * @return 검증·정규화를 통과한 비어 있지 않은 본문
     * @throws com.npjourney.common.exception.BusinessException LLM 호출 실패·응답 거절이면 {@code LLM_CALL_FAILED}
     * @throws NullPointerException visitLog 가 null(호출자 버그)
     * @throws IllegalArgumentException visitLog 가 비어 있음(호출자 버그 — 근거 없음은 호출 전에 400 으로 끝난다)
     */
    String generate(VisitLogDto visitLog);
}
