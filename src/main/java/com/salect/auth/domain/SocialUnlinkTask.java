package com.salect.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 탈퇴했지만 제공자 쪽 연결을 끊지 못해 다시 시도해야 하는 소셜 계정. 재시도에 성공하거나, 같은 계정으로 다시 가입하거나, 보관 기간이 지나면 지운다. */
@Entity
@Table(name = "social_unlink_tasks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SocialUnlinkTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SocialProvider provider;

    @Column(nullable = false)
    private String providerUserId;

    @Column(nullable = false)
    private Instant createdAt;

    public SocialUnlinkTask(SocialProvider provider, String providerUserId, Instant now) {
        this.provider = provider;
        this.providerUserId = providerUserId;
        this.createdAt = now;
    }
}
