package com.npjourney.journey.replan;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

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
        return shapeOf(request.reasonCodes(), request.reasonText(), request.currentTime(), request.currentLat(),
                request.currentLng());
    }

    public static ReplanInput validateShape(ReplanConfirmRequestDto request) {
        return shapeOf(request.reasonCodes(), request.reasonText(), request.currentTime(), request.currentLat(),
                request.currentLng());
    }

    /** null 원소와 중복을 제거하고 {@link ReplanReason} 선언 순서로 정렬한다(UNAVAILABLE 은 그대로 둔다). */
    static List<ReplanReason> normalized(Collection<ReplanReason> codes) {
        List<ReplanReason> nonNull = codes.stream().filter(Objects::nonNull).toList();
        return Arrays.stream(ReplanReason.values()).filter(nonNull::contains).toList();
    }

    private static ReplanInput shapeOf(List<ReplanReason> codes, String reasonText, OffsetDateTime currentTime,
            Double currentLat, Double currentLng) {
        List<ReplanReason> explicitCodes = codes == null ? List.of() : normalized(codes);
        String text = reasonText == null || reasonText.isBlank() ? null : reasonText.strip();
        if (explicitCodes.isEmpty() && text == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, MSG_NO_REASON);
        }
        if (explicitCodes.contains(ReplanReason.UNAVAILABLE)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, MSG_UNAVAILABLE);
        }
        return new ReplanInput(explicitCodes, text, currentTime, new GeoPointDto(currentLat, currentLng));
    }
}
