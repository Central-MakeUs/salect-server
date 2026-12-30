package com.salect.wishlist.controller;

import com.salect.wishlist.dto.AdminCategoryRuleRequest;
import com.salect.wishlist.dto.AdminCategoryRuleResponse;
import com.salect.wishlist.service.AdminCategoryRuleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 운영진이 부르는 내부 API. 앱용이 아니라 Swagger 문서(ApiDocs)를 두지 않는다. */
@RestController
@RequiredArgsConstructor
public class AdminCategoryRuleController {

    private final AdminCategoryRuleService adminCategoryRuleService;

    @PutMapping("/internal/admin/category-rules")
    public AdminCategoryRuleResponse replaceAll(
            @RequestBody @Valid AdminCategoryRuleRequest request) {
        return adminCategoryRuleService.replaceAll(request);
    }
}
