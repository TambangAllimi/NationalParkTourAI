package com.npjourney.place.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.client.KmaGrid;
import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.pipeline.port.WeatherClient;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/weather")
@RequiredArgsConstructor
public class WeatherController {
    private final WeatherClient weather;

    @GetMapping
    public ApiResultDto<WeatherForecastDto> get(@RequestParam double lat, @RequestParam double lng) {
        try { KmaGrid.from(lat, lng); }
        catch (IllegalArgumentException invalid) { throw new BusinessException(ErrorCode.INVALID_REQUEST); }
        return ApiResultDto.ok(weather.forecast(lat, lng).orElse(null));
    }
}
