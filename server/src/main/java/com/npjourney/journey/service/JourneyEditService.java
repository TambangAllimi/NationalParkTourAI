package com.npjourney.journey.service;

import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.repository.JourneyEditLogRepository;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.repository.EventLogRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 편집·완료 처리의 DB 단계만 맡는다(외부 호출 없음). 읽기 단계(loadEditable·loadReadable)는 읽기 전용이고
 * commit·complete·uncomplete 만 쓰기 트랜잭션이다. 계산과 포트 호출은 journey.edit 가 트랜잭션 밖에서 한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JourneyEditService {

    private final JourneyRepository journeyRepository;
    private final JourneyEditLogRepository journeyEditLogRepository;
    private final EventLogRepository eventLogRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final CurrentUserProvider currentUserProvider;

    /** 편집용 읽기: 존재(404) → 소유권(403) → 종료된 Journey(409) 순서로 확인한다. */
    public JourneyEditBase loadEditable(UUID journeyId) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /** 읽기 전용 조회(EDT-03): 존재(404) → 소유권(403)만 확인하고 종료된 Journey 도 허용한다. */
    public JourneyEditBase loadReadable(UUID journeyId) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /**
     * 편집 적용: 행 잠금 → 소유권 재확인 → 지문 검증(409) → 변경 → 편집 이력 1행 → REMOVE 이벤트 로그
     * → 편집 후 Step E 이벤트 발행(대상이 있을 때만)을 한 트랜잭션에서 처리한다.
     */
    @Transactional
    public JourneyResponseDto commit(UUID journeyId, EditCommit commit) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /** EDT-04: 존재(404) → 소유권(403) → 종료(409) → 항목(404) 순서로 확인하고 완료 처리한다(멱등). */
    @Transactional
    public JourneyItemResponseDto complete(UUID journeyId, Long itemId) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /** EDT-07: {@link #complete} 와 같은 검사 순서로 완료를 해제한다(멱등). */
    @Transactional
    public JourneyItemResponseDto uncomplete(UUID journeyId, Long itemId) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }
}
