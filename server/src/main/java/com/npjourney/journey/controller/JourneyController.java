package com.npjourney.journey.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.journey.dto.JourneyCreateRequestDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.service.StubJourneyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/journeys")
@RequiredArgsConstructor
public class JourneyController {

    private final StubJourneyService stubJourneyService;

    /** JRN-01 Journey 생성(2주차 스텁): 본인 소유 세션만. */
    @PostMapping
    public ResponseEntity<ApiResultDto<JourneyResponseDto>> create(
            @Valid @RequestBody JourneyCreateRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResultDto.ok(stubJourneyService.create(request.sessionId())));
    }
}
