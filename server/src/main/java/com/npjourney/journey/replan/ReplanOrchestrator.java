package com.npjourney.journey.replan;

import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanProposalResponseDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.user.service.UserProfileService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * EDT-05·06 의 흐름을 순서대로 부른다: 형식 검증 → 읽기(트랜잭션) → 세션·프로필 → 자유 텍스트 해석(LLM) →
 * 계산(외부 호출) → (확정만) 쓰기(트랜잭션). 이 클래스에는 트랜잭션이 없다.
 */
@Service
@RequiredArgsConstructor
public class ReplanOrchestrator {

    /** 현재 시각이 일정 날짜와 다를 때. */
    public static final String MSG_OTHER_DATE = "현재 시각이 일정 날짜와 다릅니다.";
    /** 현재 시각이 마지막 완료 항목의 출발 시각보다 이를 때. */
    public static final String MSG_BEFORE_FROZEN = "현재 시각이 완료한 항목의 출발 시각보다 이릅니다.";
    /** 자유 텍스트 해석 결과가 빈 목록일 때. */
    public static final String MSG_NOT_UNDERSTOOD =
            "입력한 내용에서 재계획 사유를 찾지 못했습니다. 사유를 선택하거나 다시 입력해 주세요.";

    private final JourneyEditService journeyEditService;
    private final SessionConditionService sessionConditionService;
    private final UserProfileService userProfileService;
    private final ConditionExtraction conditionExtraction;
    private final CurrentUserProvider currentUserProvider;
    private final ReplanPlanner replanPlanner;

    /** EDT-05: 저장 없이 재계획 결과를 계산한다. */
    public ReplanProposalResponseDto propose(UUID journeyId, ReplanRequestDto request) {
        throw new UnsupportedOperationException("S4");
    }

    /** EDT-06: 제안과 같은 계산을 한 뒤 남은 구간을 교체해 저장한다. */
    public JourneyResponseDto confirm(UUID journeyId, ReplanConfirmRequestDto request) {
        throw new UnsupportedOperationException("S4");
    }
}
