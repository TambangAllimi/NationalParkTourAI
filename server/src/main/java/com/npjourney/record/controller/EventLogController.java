package com.npjourney.record.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.record.dto.EventLogRequestDto;
import com.npjourney.record.service.EventLogService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class EventLogController {

    private final EventLogService eventLogService;

    @PostMapping
    public ResponseEntity<ApiResultDto<Void>> record(@Valid @RequestBody EventLogRequestDto request) {
        eventLogService.record(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResultDto.ok(null));
    }
}
