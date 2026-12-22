package com.salect.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 소셜 인증은 끝났지만 약관에 아직 동의하지 않은 사람의 가입 대기표. signupToken은 해시로만 가진다. */
@Entity
@Table(name = "signup_tickets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SignupTicket {

    private static final Duration TIME_TO_LIVE = Duration.ofMinutes(30);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SocialProvider provider;

    @Column(nullable = false)
    private String providerUserId;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private Instant createdAt;

    public SignupTicket(
            String tokenHash, SocialProvider provider, String providerUserId, Instant now) {
        this.tokenHash = tokenHash;
        this.provider = provider;
        this.providerUserId = providerUserId;
        this.expiresAt = now.plus(TIME_TO_LIVE);
        this.createdAt = now;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
