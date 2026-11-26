package com.npjourney.journey.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.journey.dto.JourneyEditPreviewResponseDto;
import com.npjourney.journey.dto.JourneyEditRequestDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyLiveResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.ReplacementCandidateResponseDto;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanProposalResponseDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import com.npjourney.journey.edit.JourneyEditOrchestrator;
import com.npjourney.journey.service.JourneyEditService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * EDT-01~04·07, JRN-06: 일정 편집 미리보기·적용, 대체 후보, 완료·해제, 진행 화면.
 * 호출만 위임하고 소유권·상태 검사는 서비스가 한다. PATCH 는 본문을 읽지 않는다.
 */
@RestController
@RequestMapping("/api/v1/journeys")
@RequiredArgsConstructor
public class JourneyEditController {

    private final JourneyEditOrchestrator orchestrator;
    private final JourneyEditService editService;

    /** EDT-01 편집 미리보기(저장 없음). */
    @PostMapping("/{journeyId}/edit/preview")
    public ApiResultDto<JourneyEditPreviewResponseDto> preview(
            @PathVariable UUID journeyId,
            @Valid @RequestBody JourneyEditRequestDto request) {
        return ApiResultDto.ok(orchestrator.previewEdit(journeyId, request));
    }

    /** EDT-02 편집 적용. */
    @PostMapping("/{journeyId}/edit/apply")
    public ApiResultDto<JourneyResponseDto> apply(
            @PathVariable UUID journeyId,
            @Valid @RequestBody JourneyEditRequestDto request) {
        return ApiResultDto.ok(orchestrator.applyEdit(journeyId, request));
    }

    /** EDT-05 재계획 제안(저장 없음). */
    @PostMapping("/{journeyId}/replan")
    public ApiResultDto<ReplanProposalResponseDto> proposeReplan(
            @PathVariable UUID journeyId,
            @Valid @RequestBody ReplanRequestDto request) {
        return ApiResultDto.ok(orchestrator.proposeReplan(journeyId, request));
    }

    /** EDT-06 재계획 확정(남은 구간 교체). */
    @PostMapping("/{journeyId}/replan/confirm")
    public ApiResultDto<JourneyResponseDto> confirmReplan(
            @PathVariable UUID journeyId,
            @Valid @RequestBody ReplanConfirmRequestDto request) {
        return ApiResultDto.ok(orchestrator.confirmReplan(journeyId, request));
    }

    /** EDT-03 대체 후보(0~4곳). */
    @GetMapping("/{journeyId}/items/{itemId}/candidates")
    public ApiResultDto<List<ReplacementCandidateResponseDto>> candidates(
            @PathVariable UUID journeyId,
            @PathVariable Long itemId) {
        return ApiResultDto.ok(orchestrator.findReplacementCandidates(journeyId, itemId));
    }

    /** EDT-04 항목 완료 처리. */
    @PatchMapping("/{journeyId}/items/{itemId}/complete")
    public ApiResultDto<JourneyItemResponseDto> complete(
            @PathVariable UUID journeyId,
            @PathVariable Long itemId) {
        return ApiResultDto.ok(editService.complete(journeyId, itemId));
    }

    /** EDT-07 항목 완료 해제. */
    @PatchMapping("/{journeyId}/items/{itemId}/uncomplete")
    public ApiResultDto<JourneyItemResponseDto> uncomplete(
            @PathVariable UUID journeyId,
            @PathVariable Long itemId) {
        return ApiResultDto.ok(editService.uncomplete(journeyId, itemId));
    }

    /** JRN-06 진행 화면(현재·다음 항목, 날씨). */
    @GetMapping("/{journeyId}/live")
    public ApiResultDto<JourneyLiveResponseDto> live(@PathVariable UUID journeyId) {
        return ApiResultDto.ok(orchestrator.live(journeyId));
    }
}
