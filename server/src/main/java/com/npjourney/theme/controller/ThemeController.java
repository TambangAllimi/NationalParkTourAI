package com.npjourney.theme.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.common.enums.ParkName;
import com.npjourney.theme.dto.ThemeCardResponseDto;
import com.npjourney.theme.service.ThemeCardService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 공개 API(토큰을 읽지 않는다): 목적지 미정 사용자를 위한 테마 카드. */
@RestController
@RequestMapping("/api/v1/themes")
@RequiredArgsConstructor
public class ThemeController {

    private final ThemeCardService themeCardService;

    /** THM-01 테마 카드 목록(D-1). region 은 NAEJANGSAN/DEOGYUSAN 이며 그 밖의 값은 400. */
    @GetMapping
    public ApiResultDto<List<ThemeCardResponseDto>> list(@RequestParam(required = false) ParkName region) {
        return ApiResultDto.ok(themeCardService.findAll(region));
    }

    /** THM-02 테마 상세(D-1a): 스토리와 미니 일정. 없으면 404 THEME_NOT_FOUND. */
    @GetMapping("/{themeId}")
    public ApiResultDto<ThemeCardResponseDto> get(@PathVariable Long themeId) {
        return ApiResultDto.ok(themeCardService.findById(themeId));
    }
}
