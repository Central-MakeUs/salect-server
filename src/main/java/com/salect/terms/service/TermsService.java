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
import com.salect.terms.service.TermsProperties.Item;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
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
                                        item.required(),
                                        item.isAgreementNeeded()))
                .toList();
    }

    @Override
    @Transactional
    public void agree(Long userId, List<TermsAgreementRequest> agreements) {
        Set<TermsAgreementRequest> agreed = new HashSet<>(agreements);
        if (!agreed.containsAll(currentVersions(Item::required))
                || !currentVersions(Item::isAgreementNeeded).containsAll(agreed)) {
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
        agree(userId, List.copyOf(currentVersions(Item::required)));
    }

    /** 혜택 알림의 현재 버전에 동의한 기록을 남긴다. 같은 버전의 기록이 있으면 그대로 둔다. 동시에 불러도 한 번만 남도록 회원 행을 잠근 트랜잭션에서 부른다. */
    @Transactional
    public void agreeToBenefitNotification(Long userId) {
        for (TermsAgreementRequest terms :
                currentVersions(item -> item.type() == TermsType.BENEFIT_NOTIFICATION)) {
            if (!termsAgreementRepository.existsByUserIdAndTypeAndVersion(
                    userId, terms.type(), terms.version())) {
                termsAgreementRepository.save(
                        new TermsAgreement(userId, terms.type(), terms.version(), clock.instant()));
            }
        }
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

    private Set<TermsAgreementRequest> currentVersions(Predicate<Item> condition) {
        return termsProperties.items().stream()
                .filter(condition)
                .map(item -> new TermsAgreementRequest(item.type(), item.version()))
                .collect(Collectors.toSet());
    }
}
