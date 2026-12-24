package com.salect.terms.dto;

import com.salect.terms.domain.TermsAgreement;
import com.salect.terms.domain.TermsType;
import java.time.Instant;

/** 회원이 동의한 약관 하나. title은 그 종류의 현재 약관 제목이고, version은 동의한 버전이다. */
public record TermsAgreementResponse(
        TermsType type, String title, String version, Instant agreedAt) {

    public static TermsAgreementResponse of(TermsAgreement agreement, String title) {
        return new TermsAgreementResponse(
                agreement.getType(), title, agreement.getVersion(), agreement.getAgreedAt());
    }
}
