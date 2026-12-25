package com.salect.event.controller;

import com.salect.event.dto.AdminEventRequest;
import com.salect.event.dto.AdminEventResponse;
import com.salect.event.service.AdminEventService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 운영진이 부르는 내부 API. 앱용이 아니라 Swagger 문서(ApiDocs)를 두지 않는다. */
@RestController
@RequiredArgsConstructor
public class AdminEventController {

    private final AdminEventService adminEventService;

    @PutMapping("/internal/admin/events/{eventCode}")
    public AdminEventResponse registerEvent(
            @PathVariable String eventCode, @RequestBody @Valid AdminEventRequest request) {
        return adminEventService.register(eventCode, request);
    }
}
