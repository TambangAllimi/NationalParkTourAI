package com.npjourney.journey.edit;

import com.npjourney.journey.dto.JourneyEditPreviewResponseDto;
import com.npjourney.journey.dto.JourneyEditRequestDto;
import com.npjourney.journey.dto.JourneyLiveResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.ReplacementCandidateResponseDto;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.WeatherClient;
import com.npjourney.session.service.SessionConditionService;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 편집 미리보기·적용, 대체 후보, 진행 화면의 흐름을 순서대로 부른다.
 * 읽기(트랜잭션) → 세션 조회 → 계산·외부 호출(트랜잭션 없음) → 쓰기(트랜잭션) 순이며 이 클래스에는 트랜잭션이 없다.
 */
@Service
@RequiredArgsConstructor
public class JourneyEditOrchestrator {

    private final JourneyEditService journeyEditService;
    private final JourneyService journeyService;
    private final EditPlanner editPlanner;
    private final SessionConditionService sessionConditionService;
    private final CandidateSearch candidateSearch;
    private final WeatherClient weatherClient;
    private final Clock clock;

    /** EDT-01: 저장 없이 변경 후 일정·타이밍·마감 초과 여부를 계산한다. */
    public JourneyEditPreviewResponseDto previewEdit(UUID journeyId, JourneyEditRequestDto request) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /** EDT-02: 미리보기와 같은 계산을 한 뒤 변경·편집 이력·이벤트를 한 트랜잭션으로 저장한다. */
    public JourneyResponseDto applyEdit(UUID journeyId, JourneyEditRequestDto request) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /** EDT-03: 같은 카테고리의 대체 후보(0~4곳)를 결정적 순서로 돌려준다. 읽기 전용. */
    public List<ReplacementCandidateResponseDto> findReplacementCandidates(UUID journeyId, Long itemId) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /** JRN-06: 현재·다음 항목과 날씨. 날씨 실패는 오류가 아니라 weather=null 이다. */
    public JourneyLiveResponseDto live(UUID journeyId) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }
}
