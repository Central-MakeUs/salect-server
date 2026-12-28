package com.salect.wishlist.service;

import java.time.Duration;
import java.time.Instant;

/** 이어서 찍은 캡처인지 가리는 규칙. 그 사이에는 가격이 바뀌지 않았다고 보아, 가격이 다르면 다른 상품이다. */
final class SameVisit {

    private static final Duration MAX_GAP = Duration.ofMinutes(10);

    private SameVisit() {}

    /** 어느 쪽을 먼저 찍었는지는 가리지 않는다. */
    static boolean includes(Instant capturedAt, Instant otherCapturedAt) {
        return Duration.between(capturedAt, otherCapturedAt).abs().compareTo(MAX_GAP) <= 0;
    }
}
