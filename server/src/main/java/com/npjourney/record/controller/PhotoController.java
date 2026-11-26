package com.npjourney.record.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.record.dto.PhotoMatchRequestDto;
import com.npjourney.record.dto.PhotoMemoRequestDto;
import com.npjourney.record.dto.PhotoResponseDto;
import com.npjourney.record.service.PhotoService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class PhotoController {

    private final PhotoService photoService;

    @PostMapping(path = "/api/v1/journeys/{journeyId}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResultDto<PhotoResponseDto>> upload(
            @PathVariable UUID journeyId,
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(required = false) String memo,
            @RequestParam(required = false) String takenAtOverride) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResultDto.ok(photoService.upload(journeyId, file, memo, takenAtOverride)));
    }

    /** PHO-05 사진 목록 조회. 읽기만 하고 매칭 상태는 바꾸지 않는다(정렬은 PHO-02 와 같다). */
    @GetMapping("/api/v1/journeys/{journeyId}/photos")
    public ApiResultDto<List<PhotoResponseDto>> list(@PathVariable UUID journeyId) {
        return ApiResultDto.ok(photoService.list(journeyId));
    }

    @PostMapping("/api/v1/journeys/{journeyId}/photos/auto-match")
    public ApiResultDto<List<PhotoResponseDto>> autoMatch(@PathVariable UUID journeyId) {
        return ApiResultDto.ok(photoService.autoMatch(journeyId));
    }

    @PutMapping("/api/v1/photos/{photoId}/match")
    public ApiResultDto<PhotoResponseDto> match(
            @PathVariable Long photoId, @Valid @RequestBody PhotoMatchRequestDto request) {
        return ApiResultDto.ok(photoService.match(photoId, request.journeyItemId()));
    }

    @PatchMapping("/api/v1/photos/{photoId}/memo")
    public ApiResultDto<PhotoResponseDto> updateMemo(
            @PathVariable Long photoId, @Valid @RequestBody PhotoMemoRequestDto request) {
        return ApiResultDto.ok(photoService.updateMemo(photoId, request.memo()));
    }
}
