package com.npjourney.journey.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyMemoUpdateRequestDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyStatusUpdateRequestDto;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.service.JourneyService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** JRN-02~05: 본인 Journey 의 상세 조회·목록·상태 변경·메모. 서비스 호출만 하고 소유권 검사는 서비스가 한다. */
@RestController
@RequestMapping("/api/v1/journeys")
@RequiredArgsConstructor
public class JourneyManageController {

    private final JourneyService journeyService;

    /** JRN-02 Journey 상세. */
    @GetMapping("/{journeyId}")
    public ApiResultDto<JourneyResponseDto> get(@PathVariable UUID journeyId) {
        return ApiResultDto.ok(journeyService.get(journeyId));
    }

    /**
     * JRN-03 Journey 목록(최근 수정순). userId 를 생략하면 토큰 사용자다.
     * status 는 문자열로 받아 직접 변환한다(enum 으로 받으면 빈 문자열이 null 이 되어 필터 없음으로 처리된다).
     */
    @GetMapping
    public ApiResultDto<List<JourneySummaryResponseDto>> list(
            @RequestParam(required = false) String userId,
            @RequestParam(required = false) String status) {
        return ApiResultDto.ok(journeyService.listByUser(userId, parseStatus(status)));
    }

    /** JRN-04 상태 변경. */
    @PatchMapping("/{journeyId}/status")
    public ApiResultDto<JourneySummaryResponseDto> changeStatus(
            @PathVariable UUID journeyId,
            @Valid @RequestBody JourneyStatusUpdateRequestDto request) {
        return ApiResultDto.ok(journeyService.changeStatus(journeyId, request.status()));
    }

    /** JRN-05 메모 저장(전체 교체). */
    @PutMapping("/{journeyId}/memo")
    public ApiResultDto<JourneyResponseDto> updateMemo(
            @PathVariable UUID journeyId,
            @Valid @RequestBody JourneyMemoUpdateRequestDto request) {
        return ApiResultDto.ok(journeyService.updateMemo(journeyId, request.memo()));
    }

    private static JourneyStatus parseStatus(String status) {
        if (status == null) {
            return null;
        }
        try {
            return JourneyStatus.valueOf(status);
        }
        catch (IllegalArgumentException unknownStatus) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }
}
