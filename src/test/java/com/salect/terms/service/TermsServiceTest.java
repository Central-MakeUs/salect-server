package com.salect.terms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementRequest;
import com.salect.terms.dto.TermsAgreementResponse;
import com.salect.terms.dto.TermsResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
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
    @DisplayName("현재 약관은 필수 두 종류다")
    void getCurrentTerms_returnsTwoRequiredTerms() {
        List<TermsResponse> terms = termsService.getCurrentTerms();

        assertThat(terms)
                .extracting(TermsResponse::type)
                .containsExactly(TermsType.SERVICE, TermsType.PRIVACY);
        assertThat(terms).allMatch(TermsResponse::required);
        assertThat(terms.getFirst().version()).isEqualTo("1");
        assertThat(terms.getFirst().title()).isEqualTo("이용약관");
        assertThat(terms.getFirst().url()).startsWith("https://");
    }

    @Test
    @DisplayName("필수 약관에 모두 동의하면 종류·버전·동의 시각을 남긴다")
    void agree_allRequired_savesAgreements() {
        termsService.agree(userId, allAgreed());

        assertThat(
                        jdbc.queryForList(
                                "select type || ':' || version from terms_agreements"
                                        + " where user_id = ? and agreed_at = ?",
                                String.class,
                                userId,
                                Timestamp.from(clock.instant())))
                .containsExactlyInAnyOrder("SERVICE:1", "PRIVACY:1");
    }

    @ParameterizedTest
    @EnumSource(TermsType.class)
    @DisplayName("필수 약관이 하나라도 빠지면 U001이고 아무것도 남기지 않는다")
    void agree_missingRequired_fails(TermsType missing) {
        List<TermsAgreementRequest> agreements = allAgreed();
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
        List<TermsAgreementRequest> agreements = allAgreed();
        agreements.add(new TermsAgreementRequest(TermsType.SERVICE, "0"));

        assertNotAgreed(agreements);
    }

    @Test
    @DisplayName("같은 약관을 두 번 보내도 한 번만 남긴다")
    void agree_duplicated_savesOnce() {
        List<TermsAgreementRequest> agreements = allAgreed();
        agreements.addAll(allAgreed());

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
                        new TermsAgreementResponse(TermsType.SERVICE, "이용약관", "1", second),
                        new TermsAgreementResponse(TermsType.SERVICE, "이용약관", "0", first),
                        new TermsAgreementResponse(TermsType.PRIVACY, "개인정보", "2", second),
                        new TermsAgreementResponse(TermsType.PRIVACY, "개인정보", "1", first));
    }

    @Test
    @DisplayName("약관 설정이 비어 있으면 동의 없이 가입되지 않도록 시작에 실패한다")
    void context_withoutTerms_failsToStart() {
        new ApplicationContextRunner()
                .withUserConfiguration(TermsPropertiesConfig.class)
                .run(context -> assertThat(context).hasFailed());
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

    private Integer countAgreements() {
        return jdbc.queryForObject("select count(*) from terms_agreements", Integer.class);
    }

    private static List<TermsAgreementRequest> allAgreed() {
        return new ArrayList<>(
                List.of(
                        new TermsAgreementRequest(TermsType.SERVICE, "1"),
                        new TermsAgreementRequest(TermsType.PRIVACY, "1")));
    }

    @EnableConfigurationProperties(TermsProperties.class)
    static class TermsPropertiesConfig {}
}
