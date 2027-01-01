package com.salect.terms.service;

import com.salect.terms.dto.TermsAgreementRequest;
import java.util.List;

/** 다른 도메인이 회원의 약관 동의를 남길 때 쓰는 창구. */
public interface TermsConsent {

    /** 현재 필수 약관에 모두 동의했는지 확인하고 동의 내역을 저장한다. 하나라도 빠지거나, 버전이 다르거나, 동의를 받지 않는 항목이 있으면 저장하지 않고 실패한다. */
    void agree(Long userId, List<TermsAgreementRequest> agreements);

    /** 약관 화면을 거치지 않는 데모 회원에게 현재 필수 약관의 동의 내역을 남긴다. */
    void agreeToRequired(Long userId);
}
