package com.npjourney.record.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** EVT-01 요청. userId 는 토큰에서 정하므로 받지 않는다. 화면이 보낼 수 있는 이벤트 4종만 허용한다. */
public record EventLogRequestDto(
        @NotBlank(message = "필수 입력입니다.")
        @Pattern(regexp = "journey_saved|local_poi_viewed|replan_requested|story_rated",
                message = "허용되지 않은 이벤트입니다.")
        String eventType,
        String sessionId,
        UUID journeyId,
        JsonNode payload) {
}
