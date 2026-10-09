package com.npjourney.journey.service;

import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Journey 저장 등 짧은 트랜잭션 단위의 유스케이스를 맡는다(외부 호출 없음). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JourneyService {

    private final JourneyRepository journeyRepository;
    private final AppUserRepository appUserRepository;
    private final SessionConditionRepository sessionConditionRepository;

    /** 소유자 참조를 연결해 저장하고 응답 DTO 로 변환한다(한 트랜잭션). */
    @Transactional
    public JourneyResponseDto save(Journey journey, String userId, String sessionId) {
        AppUser owner = appUserRepository.getReferenceById(userId);
        SessionCondition session = sessionConditionRepository.getReferenceById(sessionId);
        journey.assignOwner(owner, session);
        Journey stored = journeyRepository.saveAndFlush(journey);
        return JourneyResponseDto.from(stored);
    }
}
