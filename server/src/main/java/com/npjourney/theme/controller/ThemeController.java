package com.npjourney.theme.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.common.enums.ParkName;
import com.npjourney.theme.dto.ThemeCardResponseDto;
import com.npjourney.theme.service.ThemeCardService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** THM-01·02 테마 카드(D-1·D-1a). 공개 API(PublicEndpoints). */
@RestController
@RequiredArgsConstructor
public class ThemeController {

    private final ThemeCardService themeCardService;

    @GetMapping("/api/v1/themes")
    public ApiResultDto<List<ThemeCardResponseDto>> list(@RequestParam(required = false) ParkName region) {
        return ApiResultDto.ok(themeCardService.findAll(region));
    }

    @GetMapping("/api/v1/themes/{themeId}")
    public ApiResultDto<ThemeCardResponseDto> get(@PathVariable Long themeId) {
        return ApiResultDto.ok(themeCardService.get(themeId));
    }
}
