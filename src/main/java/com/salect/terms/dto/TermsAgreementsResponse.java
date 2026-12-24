package com.salect.terms.dto;

import java.util.List;

/** 회원의 약관 동의 내역. */
public record TermsAgreementsResponse(List<TermsAgreementResponse> agreements) {}
