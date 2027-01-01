package com.salect.appversion.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 플랫폼 하나의 앱 버전 안내. 행은 AppVersionRepository#upsert로만 만들고 고친다. */
@Entity
@Table(name = "app_versions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AppVersion extends BaseTimeEntity {

    public static final int MAX_STORE_URL_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true)
    private AppPlatform platform;

    @Column(nullable = false)
    private String minimumVersion;

    @Column(nullable = false)
    private String latestVersion;

    @Column(nullable = false)
    private String storeUrl;
}
