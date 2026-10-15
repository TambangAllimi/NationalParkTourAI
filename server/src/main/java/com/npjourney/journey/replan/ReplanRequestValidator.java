package com.npjourney.journey.replan;

import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanRequestDto;

/**
 * Bean Validation 이 못 잡는 교차 필드를 검사하고 요청 DTO 를 {@link ReplanInput} 으로 바꾼다.
 * 실패는 {@code BusinessException(INVALID_REQUEST, 메시지)} 이다.
 */
public final class ReplanRequestValidator {

    /** reasonCodes 가 null·빈 목록이고 reasonText 가 null·공백뿐일 때. */
    public static final String MSG_NO_REASON = "reasonCodes 또는 reasonText 중 하나 이상이 필요합니다.";
    /** 명시 코드에 UNAVAILABLE 이 포함될 때(해석 결과가 UNAVAILABLE 뿐일 때도 같은 메시지). */
    public static final String MSG_UNAVAILABLE = "UNAVAILABLE 사유는 아직 지원하지 않습니다.";

    private ReplanRequestValidator() {
    }

    public static ReplanInput validateShape(ReplanRequestDto request) {
        throw new UnsupportedOperationException("S4");
    }

    public static ReplanInput validateShape(ReplanConfirmRequestDto request) {
        throw new UnsupportedOperationException("S4");
    }
}
