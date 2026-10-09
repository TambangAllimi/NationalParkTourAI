package com.npjourney.session.service;

import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.session.dto.ConditionExtractRequestDto;
import com.npjourney.session.dto.ConditionExtractResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * SES-02 보완 입력 오케스트레이터. 클래스·메서드 모두 @Transactional 금지: LLM 호출을 트랜잭션 밖에 두고,
 * 트랜잭션 메서드(tx1·tx2)는 별도 빈 SessionConditionService 에 둔다(자기 호출로 프록시 우회 방지).
 */
@Service
@RequiredArgsConstructor
public class SessionRefineService {

    private final SessionConditionService sessionConditionService;
    private final ConditionExtraction conditionExtraction;

    /**
     * 칩 코드 파싱(400) → tx1 → userText 없으면 종료 → 트랜잭션 밖 extract 1회(실패·null 이면 extractionFailed=true)
     * → merge → tx2.
     */
    public ConditionExtractResponseDto extractAndSave(ConditionExtractRequestDto request) {
        throw new UnsupportedOperationException("S4");
    }
}
