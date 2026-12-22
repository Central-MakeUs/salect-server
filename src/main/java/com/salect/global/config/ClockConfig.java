package com.salect.global.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 만료·재사용 판단에 쓰는 현재 시각을 주입한다. 테스트에서 시각을 바꿀 수 있게 빈으로 둔다. */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
