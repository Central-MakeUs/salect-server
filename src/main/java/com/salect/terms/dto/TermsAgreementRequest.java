package com.salect.terms.dto;

import com.salect.terms.domain.TermsType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 사용자가 동의한 약관 하나. */
public record TermsAgreementRequest(@NotNull TermsType type, @NotBlank String version) {}
