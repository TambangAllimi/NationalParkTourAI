package com.npjourney.record.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.record.dto.StoryContextDto;
import com.npjourney.record.dto.TravelStoryDto;
import com.npjourney.record.service.TravelStoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/journeys/{journeyId}")
@RequiredArgsConstructor
public class TravelStoryController {
    private final TravelStoryService stories;
    public record DiaryRequest(@Size(max = 10000) String diaryContent) { }

    @GetMapping("/story")
    public ApiResultDto<TravelStoryDto> get(@PathVariable UUID journeyId) {
        return ApiResultDto.ok(stories.get(journeyId));
    }

    @PutMapping("/story/diary")
    public ApiResultDto<TravelStoryDto> diary(@PathVariable UUID journeyId, @Valid @RequestBody DiaryRequest body) {
        return ApiResultDto.ok(stories.saveDiary(journeyId, body.diaryContent()));
    }

    @GetMapping("/story/context")
    public ApiResultDto<StoryContextDto> context(@PathVariable UUID journeyId) {
        return ApiResultDto.ok(stories.context(journeyId));
    }

}
