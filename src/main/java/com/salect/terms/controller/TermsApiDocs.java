package com.salect.terms.controller;

import com.salect.terms.dto.TermsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;

/** 약관 API 문서. */
@Tag(name = "Terms", description = "약관")
public interface TermsApiDocs {

    @Operation(
            summary = "현재 약관 목록 조회",
            description =
                    """
                    가입 전 약관 화면에 보여 줄 약관과 현재 버전을 화면 순서대로 준다.

                    - SERVICE(이용약관 및 운영정책), AGE_OVER_14(만 14세 이상 확인): 필수다. 동의해야 가입할 수 있다.
                    - BENEFIT_NOTIFICATION(혜택 알림(광고) 받기): 선택이다. 동의하지 않아도 가입할 수 있다.
                    - PRIVACY(개인정보 처리방침): isAgreementNeeded가 false다. 링크만 보여 주고 동의는 받지 않는다.

                    AGE_OVER_14는 보여 줄 문서가 없어 url이 null이다.""")
    @SecurityRequirements
    List<TermsResponse> getTerms();
}
