package com.npjourney.session.service;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.session.dto.ConditionExtractRequestDto;
import com.npjourney.session.dto.ConditionExtractResponseDto;
import com.npjourney.session.dto.RefineInputResult;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.policy.ConditionMergePolicy;
import com.npjourney.session.policy.ConditionMergeResult;
import com.npjourney.session.policy.QuickAnswer;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * SES-02 보완 입력 오케스트레이터. 클래스·메서드 모두 @Transactional 금지: LLM 호출을 트랜잭션 밖에 두고,
 * 트랜잭션 메서드(tx1·tx2)는 별도 빈 SessionConditionService 에 둔다(자기 호출로 프록시 우회 방지).
 */
@Slf4j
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
        String sessionId = request.sessionId();
        String userText = request.userText();
        List<QuickAnswer> quickAnswers = parseQuickAnswers(request.quickAnswers());

        RefineInputResult input = sessionConditionService.applyRefineInput(sessionId, quickAnswers, userText);
        if (userText == null || userText.isBlank()) {
            return new ConditionExtractResponseDto(input.response(), false);
        }

        ExtractedConditionDto extracted = extractOrNull(sessionId, userText, input.currentCondition());
        if (extracted == null) {
            return new ConditionExtractResponseDto(input.response(), true);
        }

        ConditionMergeResult merge = ConditionMergePolicy.merge(input.currentCondition(), extracted);
        SessionConditionResponseDto merged = sessionConditionService.applyExtractionResult(sessionId, merge);
        return new ConditionExtractResponseDto(merged, false);
    }

    private List<QuickAnswer> parseQuickAnswers(List<String> codes) {
        return codes.stream()
                .map(code -> QuickAnswer.fromCode(code)
                        .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REQUEST)))
                .toList();
    }

    /** Step A 실패는 보완 입력을 막지 않는다. 로그에는 sessionId 와 예외 클래스 이름만 남긴다(userText·예외 메시지 금지). */
    private ExtractedConditionDto extractOrNull(String sessionId, String userText, ExtractedConditionDto current) {
        try {
            ExtractedConditionDto extracted = conditionExtraction.extract(userText, current);
            if (extracted == null) {
                log.warn("Step A 추출 결과가 없습니다. sessionId={}", sessionId);
            }
            return extracted;
        } catch (RuntimeException e) {
            log.warn("Step A 추출에 실패했습니다. sessionId={}, exception={}", sessionId, e.getClass().getSimpleName());
            return null;
        }
    }
}
