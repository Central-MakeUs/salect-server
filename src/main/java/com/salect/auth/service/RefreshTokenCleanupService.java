package com.salect.auth.service;

import com.salect.auth.repository.RefreshTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** 만료된 지 1시간이 지난 Refresh Token을 지운다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenCleanupService {

    // 만료되자마자 지우면, 만료 직전에 시작한 재발급이 쓰고 있는 행을 지워 500이 난다
    private static final Duration GRACE = Duration.ofHours(1);

    private final RefreshTokenRepository refreshTokenRepository;
    private final BatchDeleter batchDeleter;
    private final Clock clock;

    public void deleteExpired() {
        Instant cutoff = clock.instant().minus(GRACE);
        int deleted =
                batchDeleter.deleteAll(
                        limit -> refreshTokenRepository.deleteExpired(cutoff, limit));
        log.info("만료된 Refresh Token 정리: {}건", deleted);
    }
}
