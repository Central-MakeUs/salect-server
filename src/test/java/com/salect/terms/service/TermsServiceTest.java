package com.salect.terms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementRequest;
import com.salect.terms.dto.TermsAgreementResponse;
import com.salect.terms.dto.TermsResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@ServiceDbTest
@Import(TermsService.class)
class TermsServiceTest {

    @Autowired private TermsService termsService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = insertUser();
    }

    @Test
    @DisplayName("현재 약관을 화면 순서대로 주고, 필수인지와 동의를 받는지, 링크가 있는지가 종류마다 다르다")
    void getCurrentTerms_returnsTermsInOrder() {
        assertThat(termsService.getCurrentTerms())
                .extracting(
                        TermsResponse::type,
                        TermsResponse::title,
                        TermsResponse::required,
                        TermsResponse::isAgreementNeeded,
                        terms -> terms.url() != null)
                .containsExactly(
                        tuple(TermsType.SERVICE, "이용약관 및 운영정책", true, true, true),
                        tuple(TermsType.AGE_OVER_14, "만 14세 이상 확인", true, true, false),
                        tuple(TermsType.BENEFIT_NOTIFICATION, "혜택 알림(광고) 받기", false, true, true),
                        tuple(TermsType.PRIVACY, "개인정보 처리방침", false, false, true));
    }

    @Test
    @DisplayName("필수 약관에 모두 동의하면 종류·버전·동의 시각을 남긴다")
    void agree_allRequired_savesAgreements() {
        termsService.agree(userId, requiredAgreed());

        assertThat(agreementsAt(clock.instant()))
                .containsExactlyInAnyOrder("SERVICE:1", "AGE_OVER_14:1");
    }

    @Test
    @DisplayName("선택 항목인 혜택 알림에도 동의하면 함께 남긴다")
    void agree_withBenefitNotification_savesAgreement() {
        List<TermsAgreementRequest> agreements = requiredAgreed();
        agreements.add(new TermsAgreementRequest(TermsType.BENEFIT_NOTIFICATION, "1"));

        termsService.agree(userId, agreements);

        assertThat(agreementsAt(clock.instant()))
                .containsExactlyInAnyOrder("SERVICE:1", "AGE_OVER_14:1", "BENEFIT_NOTIFICATION:1");
    }

    @Test
    @DisplayName("동의를 받지 않는 개인정보 처리방침은 현재 버전으로 보내도 U001이다")
    void agree_notNeeded_fails() {
        List<TermsAgreementRequest> agreements = requiredAgreed();
        agreements.add(new TermsAgreementRequest(TermsType.PRIVACY, "1"));

        assertNotAgreed(agreements);
    }

    @Test
    @DisplayName("데모 회원은 필수 항목에만 동의한 것으로 남긴다")
    void agreeToRequired_savesRequiredOnly() {
        termsService.agreeToRequired(userId);

        assertThat(agreementsAt(clock.instant()))
                .containsExactlyInAnyOrder("SERVICE:1", "AGE_OVER_14:1");
    }

    @Test
    @DisplayName("혜택 알림에 동의하면 현재 버전을 남기고, 같은 버전의 기록이 있으면 처음 시각 그대로 둔다")
    void agreeToBenefitNotification_again_keepsFirstRecord() {
        Instant first = clock.instant();
        insertAgreement(userId, "BENEFIT_NOTIFICATION", "0", first);
        insertAgreement(insertUser(), "BENEFIT_NOTIFICATION", "1", first);

        termsService.agreeToBenefitNotification(userId);
        clock.advance(Duration.ofDays(1));
        termsService.agreeToBenefitNotification(userId);

        assertThat(agreementsAt(first))
                .containsExactlyInAnyOrder("BENEFIT_NOTIFICATION:0", "BENEFIT_NOTIFICATION:1");
        assertThat(agreementsAt(clock.instant())).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(
            value = TermsType.class,
            names = {"SERVICE", "AGE_OVER_14"})
    @DisplayName("필수 약관이 하나라도 빠지면 U001이고 아무것도 남기지 않는다")
    void agree_missingRequired_fails(TermsType missing) {
        List<TermsAgreementRequest> agreements = requiredAgreed();
        agreements.removeIf(agreement -> agreement.type() == missing);

        assertNotAgreed(agreements);
    }

    @Test
    @DisplayName("아무것도 동의하지 않으면 U001이다")
    void agree_empty_fails() {
        assertNotAgreed(List.of());
    }

    @Test
    @DisplayName("현재 버전이 아닌 약관이 섞여 있으면 U001이다")
    void agree_otherVersion_fails() {
        List<TermsAgreementRequest> agreements = requiredAgreed();
        agreements.add(new TermsAgreementRequest(TermsType.BENEFIT_NOTIFICATION, "0"));

        assertNotAgreed(agreements);
    }

    @Test
    @DisplayName("같은 약관을 두 번 보내도 한 번만 남긴다")
    void agree_duplicated_savesOnce() {
        List<TermsAgreementRequest> agreements = requiredAgreed();
        agreements.addAll(requiredAgreed());

        termsService.agree(userId, agreements);

        assertThat(countAgreements()).isEqualTo(2);
    }

    @Test
    @DisplayName("본인의 동의 내역 전부를 약관 설정 순서로, 같은 종류는 최근 동의부터 현재 제목과 함께 준다")
    void getAgreements_ordersByTermsThenRecent() {
        Instant first = Instant.parse("2026-11-01T00:00:00Z");
        Instant second = Instant.parse("2026-12-01T00:00:00Z");
        insertAgreement(userId, "PRIVACY", "1", first);
        insertAgreement(userId, "SERVICE", "0", first);
        insertAgreement(userId, "PRIVACY", "2", second);
        insertAgreement(userId, "SERVICE", "1", second);
        insertAgreement(insertUser(), "SERVICE", "9", second);

        assertThat(termsService.getAgreements(userId).agreements())
                .containsExactly(
                        new TermsAgreementResponse(TermsType.SERVICE, "이용약관 및 운영정책", "1", second),
                        new TermsAgreementResponse(TermsType.SERVICE, "이용약관 및 운영정책", "0", first),
                        new TermsAgreementResponse(TermsType.PRIVACY, "개인정보 처리방침", "2", second),
                        new TermsAgreementResponse(TermsType.PRIVACY, "개인정보 처리방침", "1", first));
    }

    private void assertNotAgreed(List<TermsAgreementRequest> agreements) {
        assertThatThrownBy(() -> termsService.agree(userId, agreements))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TERMS_NOT_AGREED));
        assertThat(countAgreements()).isZero();
    }

    private Long insertUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private void insertAgreement(Long id, String type, String version, Instant agreedAt) {
        jdbc.update(
                "insert into terms_agreements (user_id, type, version, agreed_at)"
                        + " values (?, ?, ?, ?)",
                id,
                type,
                version,
                Timestamp.from(agreedAt));
    }

    /** 이 회원이 그 시각에 동의한 "종류:버전". */
    private List<String> agreementsAt(Instant agreedAt) {
        return jdbc.queryForList(
                "select type || ':' || version from terms_agreements"
                        + " where user_id = ? and agreed_at = ?",
                String.class,
                userId,
                Timestamp.from(agreedAt));
    }

    private Integer countAgreements() {
        return jdbc.queryForObject("select count(*) from terms_agreements", Integer.class);
    }

    private static List<TermsAgreementRequest> requiredAgreed() {
        return new ArrayList<>(
                List.of(
                        new TermsAgreementRequest(TermsType.SERVICE, "1"),
                        new TermsAgreementRequest(TermsType.AGE_OVER_14, "1")));
    }
}
