package com.salect.auth.controller;

import com.salect.auth.service.CleanupService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Cloud Scheduler가 부르는 내부 API. 앱용이 아니라 Swagger 문서(ApiDocs)를 두지 않는다. */
@RestController
@RequiredArgsConstructor
public class CleanupController {

    private final CleanupService cleanupService;

    @PostMapping("/internal/jobs/cleanup")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cleanup() {
        cleanupService.run();
    }
}
