package com.salect.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** BaseTimeEntity의 생성/수정 시각 자동 기록을 켠다 (컨벤션 8.3). */
@Configuration
@EnableJpaAuditing
public class JpaConfig {
}
