package com.salect.terms.controller;

import com.salect.terms.dto.TermsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;

/** 약관 API 문서. */
@Tag(name = "Terms", description = "약관")
public interface TermsApiDocs {

    @Operation(summary = "현재 약관 목록 조회", description = "가입 전 약관 화면에 보여 줄 약관과 현재 버전을 준다.")
    @SecurityRequirements
    List<TermsResponse> getTerms();
}
