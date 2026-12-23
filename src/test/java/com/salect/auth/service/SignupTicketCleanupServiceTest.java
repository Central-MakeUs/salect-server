package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.auth.domain.SignupTicket;
import com.salect.auth.domain.SocialProvider;
import com.salect.auth.repository.SignupTicketRepository;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@ServiceDbTest
@Import({SignupTicketCleanupService.class, BatchDeleter.class})
class SignupTicketCleanupServiceTest {

    @Autowired private SignupTicketCleanupService cleanupService;
    @Autowired private SignupTicketRepository signupTicketRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;
    @Autowired private TransactionTemplate transactionTemplate;

    @Test
    @DisplayName("만료 시각이 된 대기표만 지우고, 1초라도 남은 대기표는 남긴다")
    void deleteExpired_mixedTickets_keepsValidOnly() {
        saveTicket("expired");
        clock.advance(Duration.ofSeconds(1));
        saveTicket("valid");
        clock.advance(Duration.ofMinutes(30).minusSeconds(1));

        cleanupService.deleteExpired();

        assertThat(tokenHashes()).containsExactly("valid");
    }

    @Test
    @DisplayName("한 번에 지우는 양보다 많이 쌓여 있어도 모두 지운다")
    void deleteExpired_moreThanOneBatch_deletesAll() {
        insertExpired(1_201);

        cleanupService.deleteExpired();

        assertThat(tokenHashes()).isEmpty();
    }

    @Test
    @DisplayName("다른 요청이 잠근 대기표는 기다리지 않고 건너뛰며, 나머지는 지운다")
    void deleteExpired_lockedTicket_isSkippedWithoutWaiting() {
        insertExpired(3);

        transactionTemplate.executeWithoutResult(
                status -> {
                    jdbc.queryForList(
                            "select id from signup_tickets where token_hash = 'expired-2'"
                                    + " for update");
                    assertThat(CompletableFuture.runAsync(cleanupService::deleteExpired))
                            .succeedsWithin(5, TimeUnit.SECONDS);
                });

        assertThat(tokenHashes()).containsExactly("expired-2");
    }

    private void saveTicket(String tokenHash) {
        signupTicketRepository.save(
                new SignupTicket(tokenHash, SocialProvider.KAKAO, "1001", clock.instant()));
    }

    private void insertExpired(int count) {
        jdbc.update(
                "insert into signup_tickets"
                        + " (token_hash, provider, provider_user_id, expires_at, created_at)"
                        + " select 'expired-' || n, 'KAKAO', '1001', timestamptz '2020-01-01',"
                        + " timestamptz '2020-01-01' from generate_series(1, ?) n",
                count);
    }

    private List<String> tokenHashes() {
        return jdbc.queryForList("select token_hash from signup_tickets", String.class);
    }
}
