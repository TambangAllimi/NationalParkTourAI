package com.npjourney.record.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.record.dto.StoryContentRequestDto;
import com.npjourney.record.dto.StoryDiaryRequestDto;
import com.npjourney.record.dto.StoryRatingRequestDto;
import com.npjourney.record.dto.TravelStoryResponseDto;
import com.npjourney.record.service.TravelStoryCreateService;
import com.npjourney.record.service.TravelStoryService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 여행기 API STY-01~05. */
@RestController
@RequestMapping("/api/v1/journeys/{journeyId}/story")
@RequiredArgsConstructor
public class TravelStoryController {

    private final TravelStoryService stories;
    private final TravelStoryCreateService createService;

    @PostMapping
    public ResponseEntity<ApiResultDto<TravelStoryResponseDto>> create(@PathVariable UUID journeyId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResultDto.ok(createService.create(journeyId)));
    }

    @GetMapping
    public ApiResultDto<TravelStoryResponseDto> get(@PathVariable UUID journeyId) {
        return ApiResultDto.ok(stories.get(journeyId));
    }

    @PutMapping
    public ApiResultDto<TravelStoryResponseDto> updateContent(
            @PathVariable UUID journeyId, @Valid @RequestBody StoryContentRequestDto body) {
        return ApiResultDto.ok(stories.updateContent(journeyId, body.content()));
    }

    @PutMapping("/rating")
    public ApiResultDto<TravelStoryResponseDto> rate(
            @PathVariable UUID journeyId, @Valid @RequestBody StoryRatingRequestDto body) {
        return ApiResultDto.ok(stories.rate(journeyId, body.rating(), body.reuseIntent()));
    }

    @PutMapping("/diary")
    public ApiResultDto<TravelStoryResponseDto> saveDiary(
            @PathVariable UUID journeyId, @Valid @RequestBody StoryDiaryRequestDto body) {
        return ApiResultDto.ok(stories.saveDiary(journeyId, body.diaryContent()));
    }
}
