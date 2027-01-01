package com.salect.terms.dto;

import com.salect.terms.domain.TermsType;
import io.swagger.v3.oas.annotations.media.Schema;

/** 앱의 약관 화면에 보여 줄 현재 약관. */
public record TermsResponse(
        TermsType type,
        String version,
        String title,
        @Schema(nullable = true, description = "약관 전문의 주소. 보여 줄 문서가 없으면 null이다.") String url,
        @Schema(description = "true면 동의해야 가입할 수 있다.") boolean required,
        @Schema(description = "가입할 때 동의를 받는 항목인지. false면 링크만 보여 주고 agreements에 넣지 않는다.")
                boolean isAgreementNeeded) {}
