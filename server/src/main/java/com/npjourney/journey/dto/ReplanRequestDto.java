package com.npjourney.journey.dto;

import com.npjourney.common.enums.ReplanReason;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * EDT-05 요청. reasonCodes 와 reasonText 중 하나 이상이 필요하며(교차 검사는 서비스 경계에서 한다) currentTime·좌표는 필수다.
 * 오류 응답은 "{field}: {message}" 형식이므로 메시지에는 필드명을 넣지 않는다.
 */
public record ReplanRequestDto(
        @Size(max = 6, message = "사유는 6개 이하여야 합니다.")
        List<@NotNull(message = "필수 입력입니다.") ReplanReason> reasonCodes,
        @Positive(message = "양수여야 합니다.")
        Long targetItemId,
        @Size(max = 500, message = "500자 이하여야 합니다.")
        String reasonText,
        @NotNull(message = "필수 입력입니다.")
        OffsetDateTime currentTime,
        @NotNull(message = "필수 입력입니다.")
        @DecimalMin(value = "-90.0", message = "위도는 -90 이상 90 이하여야 합니다.")
        @DecimalMax(value = "90.0", message = "위도는 -90 이상 90 이하여야 합니다.")
        Double currentLat,
        @NotNull(message = "필수 입력입니다.")
        @DecimalMin(value = "-180.0", message = "경도는 -180 이상 180 이하여야 합니다.")
        @DecimalMax(value = "180.0", message = "경도는 -180 이상 180 이하여야 합니다.")
        Double currentLng) {
}
