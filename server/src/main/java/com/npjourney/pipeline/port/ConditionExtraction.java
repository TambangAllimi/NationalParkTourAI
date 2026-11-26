package com.npjourney.pipeline.port;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.util.List;

/**
 * Step A: 자유 텍스트에서 조건을 추출한다. Step A-prime: 재계획 사유 텍스트를 {@link ReplanReason} 목록으로 해석한다.
 *
 * <ul>
 *   <li>입력: extract 는 자유 텍스트(non-null, 공백 가능) + 기입력 필드(alreadyInput, null 허용 = 기입력 없음.
 *       non-null 필드는 이미 입력된 것이므로 다시 추출하지 않는다). interpretReplan 은 재계획 자유 텍스트.</li>
 *   <li>출력: extract 는 ExtractedConditionDto 8필드(전부 nullable, 허용값 밖은 null).
 *       interpretReplan 은 ReplanReason 허용값만 담은 목록(해석 불가면 빈 목록).</li>
 *   <li>실패 시 동작: LLM 호출 실패·타임아웃은 {@code BusinessException(ErrorCode.LLM_CALL_FAILED)}.
 *       호출자(SES-02·EDT-05)는 세션·재계획 저장 자체는 성공시키고 경고만 노출한다. null 반환 금지.</li>
 *   <li>구현 소유자: ③.</li>
 *   <li>호출자: ② SessionService(SES-02, 자유 텍스트가 있을 때만 호출), JourneyEditService(EDT-05).</li>
 * </ul>
 *
 * <p>구현체는 {@code @Profile("!fake")}, Fake 는 {@code com.npjourney.pipeline.fake} 의
 * {@code @Profile("fake")}.
 */
public interface ConditionExtraction {

    ExtractedConditionDto extract(String userText, ExtractedConditionDto alreadyInput);

    List<ReplanReason> interpretReplan(String reasonText);
}
