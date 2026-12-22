package com.salect.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 재발급 토큰 한 개. 원문 대신 해시만 가지며, 같은 기기 로그인에서 이어진 토큰은 familyId가 같다. */
@Entity
@Table(name = "refresh_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {

    private static final Duration TIME_TO_LIVE = Duration.ofDays(60);
    private static final Duration REUSE_GRACE = Duration.ofSeconds(60);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private UUID familyId;

    @Column(nullable = false, unique = true)
    private String tokenHash;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant usedAt;

    @Column(nullable = false)
    private Instant createdAt;

    public RefreshToken(Long userId, UUID familyId, String tokenHash, Instant now) {
        this.userId = userId;
        this.familyId = familyId;
        this.tokenHash = tokenHash;
        this.expiresAt = now.plus(TIME_TO_LIVE);
        this.createdAt = now;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    /** 이미 쓴 토큰이 유예 시간이 지나 다시 왔는지. 유예 안이면 앱이 응답을 못 받아 다시 보낸 것으로 본다. */
    public boolean isStolen(Instant now) {
        return usedAt != null && now.isAfter(usedAt.plus(REUSE_GRACE));
    }

    /** 처음 쓴 시각만 남긴다. 다시 쓸 때마다 갱신하면 유예 시간이 계속 늘어난다. */
    public void markUsed(Instant now) {
        if (usedAt == null) {
            usedAt = now;
        }
    }
}
