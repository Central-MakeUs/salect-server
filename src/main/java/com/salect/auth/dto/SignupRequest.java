package com.salect.auth.dto;

import com.salect.terms.dto.TermsAgreementRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** 소셜 로그인에서 받은 signupToken과 사용자가 동의한 약관. */
public record SignupRequest(
        @NotBlank String signupToken,
        @NotNull List<@NotNull @Valid TermsAgreementRequest> agreements) {}
