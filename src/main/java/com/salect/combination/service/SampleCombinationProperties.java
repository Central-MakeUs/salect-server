package com.salect.combination.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 예시 조합 설정. 예산(원)이 틀리면 서버가 뜨지 않는다. items(JSON)는 {@link SampleProducts}가 읽는다. */
@ConfigurationProperties("salect.sample-combination")
record SampleCombinationProperties(int budget, String items) {

    SampleCombinationProperties {
        items = items == null ? "" : items.strip();
        if (budget < 1) {
            throw new IllegalStateException(
                    "예시 조합의 예산(salect.sample-combination.budget)은 1원 이상이어야 합니다.");
        }
    }
}
