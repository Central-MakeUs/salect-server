package com.salect.terms.dto;

import com.salect.terms.domain.TermsType;

/** 앱의 약관 화면에 보여 줄 현재 약관. */
public record TermsResponse(
        TermsType type, String version, String title, String url, boolean required) {}
