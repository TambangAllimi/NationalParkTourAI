package com.npjourney.pipeline.port;

import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.session.entity.SessionCondition;

/**
 * Step B: 세션 조건으로 후보를 검색하고 점수화한다.
 *
 * <ul>
 *   <li>입력: {@link SessionCondition} (region, maxWalkLevel, companion, foodPref, travelStyle 등
 *       스칼라 필드·임베디드만 읽는다. user·theme 연관은 LAZY 이므로 접근 금지 —
 *       트랜잭션 밖 호출이라 LazyInitializationException 이 난다).</li>
 *   <li>출력: {@link CandidateSetDto}. 평탄한 후보 목록(같은 카테고리 안에서 score 내림차순),
 *       후보가 나온 stage, 폴백 시 fallbackThemeIds.</li>
 *   <li>실패 시 동작: 1차 0건이면 RelaxationStage 순서로 완화하고 결과가 나온 단계를 stage 에 담는다.
 *       4차까지 0건이거나 region==null 이면 candidates 빈 목록 + stage=THEME_FALLBACK +
 *       fallbackThemeIds(테마 카드 ID). 예외로 전달하지 않는다(후보 0건은 정상 결과).
 *       DB 오류는 일반 예외로 전파한다.</li>
 *   <li>구현 소유자: ③.</li>
 *   <li>호출자: ② JourneyOrchestrator(create·replan), JourneyEditService(EDT-01/02 재계산).</li>
 * </ul>
 *
 * <p>구현체는 {@code @Profile("!fake")}, Fake 는 {@code com.npjourney.pipeline.fake} 의
 * {@code @Profile("fake")}.
 */
public interface CandidateSearch {

    CandidateSetDto search(SessionCondition condition);
}
