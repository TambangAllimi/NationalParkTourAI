package com.npjourney.pipeline.port;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import java.util.List;

/**
 * Step E: 타임라인 슬롯별 추천 이유를 생성한다.
 *
 * <ul>
 *   <li>입력: {@link TimelineDto}(슬롯 목록) + 후보 목록(슬롯의 난이도·소요시간·출처를
 *       (placeType, placeRefId) 로 찾는 용도. 후보에 없는 슬롯은 슬롯 값만으로 프롬프트를 구성한다).</li>
 *   <li>출력: 슬롯별 {@link ReasonResultDto}(seqNo, reason). 생성에 성공한 슬롯만 담아도 된다
 *       (없는 seqNo 는 호출자가 recommendReason=null 로 둔다).</li>
 *   <li>실패 시 동작: LLM 실패·타임아웃은 {@code BusinessException(ErrorCode.LLM_CALL_FAILED)}.
 *       호출자(비동기 실행기)가 잡아서 reasonStatus=FAILED + event_log 로 처리한다 —
 *       Journey 생성 응답(201)에는 영향이 없다. null 반환 금지.</li>
 *   <li>구현 소유자: ③.</li>
 *   <li>호출자: ② Step E 후속(비동기) 실행기 (JRN-01 후속, EDT-02/06 변경 항목).</li>
 * </ul>
 *
 * <p>구현체는 {@code @Profile("!fake")}, Fake 는 {@code com.npjourney.pipeline.fake} 의
 * {@code @Profile("fake")}.
 */
public interface ReasonGeneration {

    List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates);
}
