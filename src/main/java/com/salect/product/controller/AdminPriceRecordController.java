package com.salect.product.controller;

import com.salect.product.dto.AdminPriceRecordRequest;
import com.salect.product.dto.AdminPriceRecordResponse;
import com.salect.product.service.AdminPriceRecordService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 운영진이 스크립트로 부르는 내부 API. 앱용이 아니라 Swagger 문서(ApiDocs)를 두지 않는다. */
@RestController
@RequiredArgsConstructor
public class AdminPriceRecordController {

    private final AdminPriceRecordService adminPriceRecordService;

    @PutMapping("/internal/admin/price-records")
    public AdminPriceRecordResponse register(@RequestBody @Valid AdminPriceRecordRequest request) {
        return adminPriceRecordService.register(request);
    }
}
