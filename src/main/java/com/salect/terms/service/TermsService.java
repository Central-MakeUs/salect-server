package com.salect.terms.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.terms.domain.TermsAgreement;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementRequest;
import com.salect.terms.dto.TermsAgreementResponse;
import com.salect.terms.dto.TermsAgreementsResponse;
import com.salect.terms.dto.TermsResponse;
import com.salect.terms.repository.TermsAgreementRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 현재 약관을 알려 주고, 회원의 동의를 검사해 남기거나 지운다. */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(TermsProperties.class)
public class TermsService implements TermsConsent {

    private final TermsProperties termsProperties;
    private final TermsAgreementRepository termsAgreementRepository;
    private final Clock clock;

    public List<TermsResponse> getCurrentTerms() {
        return termsProperties.items().stream()
                .map(
                        item ->
                                new TermsResponse(
                                        item.type(),
                                        item.version(),
                                        item.title(),
                                        item.url(),
                                        item.required()))
                .toList();
    }

    @Override
    @Transactional
    public void agree(Long userId, List<TermsAgreementRequest> agreements) {
        Set<TermsAgreementRequest> agreed = new HashSet<>(agreements);
        if (!agreed.containsAll(currentVersions(true))
                || !currentVersions(false).containsAll(agreed)) {
            throw new BusinessException(ErrorCode.TERMS_NOT_AGREED);
        }
        Instant now = clock.instant();
        termsAgreementRepository.saveAll(
                agreed.stream()
                        .map(
                                terms ->
                                        new TermsAgreement(
                                                userId, terms.type(), terms.version(), now))
                        .toList());
    }

    @Override
    @Transactional
    public void agreeToRequired(Long userId) {
        agree(userId, List.copyOf(currentVersions(true)));
    }

    /** 회원이 동의한 내역 전부. 현재 약관 설정 순서로, 같은 종류는 최근 동의부터 준다. */
    @Transactional(readOnly = true)
    public TermsAgreementsResponse getAgreements(Long userId) {
        Map<TermsType, List<TermsAgreement>> agreementsByType =
                termsAgreementRepository.findByUserIdOrderByAgreedAtDescIdDesc(userId).stream()
                        .collect(Collectors.groupingBy(TermsAgreement::getType));
        return new TermsAgreementsResponse(
                termsProperties.items().stream()
                        .flatMap(
                                item ->
                                        agreementsByType
                                                .getOrDefault(item.type(), List.of())
                                                .stream()
                                                .map(
                                                        agreement ->
                                                                TermsAgreementResponse.of(
                                                                        agreement, item.title())))
                        .toList());
    }

    /** 탈퇴하는 회원의 동의 내역을 모두 지운다. */
    @Transactional
    public void deleteAgreements(Long userId) {
        termsAgreementRepository.deleteByUser(userId);
    }

    private Set<TermsAgreementRequest> currentVersions(boolean requiredOnly) {
        return termsProperties.items().stream()
                .filter(item -> item.required() || !requiredOnly)
                .map(item -> new TermsAgreementRequest(item.type(), item.version()))
                .collect(Collectors.toSet());
    }
}
