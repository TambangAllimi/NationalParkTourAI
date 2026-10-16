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
 * EDT-06 요청. {@link ReplanRequestDto} 와 같은 6필드·같은 검증이다(CSD 5.2 가 두 DTO 를 따로 둔다).
 * 제안 응답의 reasonCodes 와 같은 currentTime·좌표를 보내면 제안과 같은 결과가 확정된다.
 */
public record ReplanConfirmRequestDto(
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
