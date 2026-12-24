package com.salect.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 데모 로그인에서 비밀번호를 연속으로 틀린 횟수와 잠금. 마이그레이션이 넣은 한 행만 쓴다. */
@Entity
@Table(name = "demo_login_lock")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DemoLoginLock {

    private static final int MAX_FAILURES = 10;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(10);

    @Id private Short id;

    @Column(nullable = false)
    private int failedCount;

    private Instant lockedUntil;

    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /** 정해진 횟수를 채우면 잠근다. 잠금이 풀린 뒤에는 처음부터 다시 센다. */
    public void recordFailure(Instant now) {
        failedCount++;
        if (failedCount >= MAX_FAILURES) {
            failedCount = 0;
            lockedUntil = now.plus(LOCK_DURATION);
        }
    }

    public void reset() {
        failedCount = 0;
        lockedUntil = null;
    }
}
