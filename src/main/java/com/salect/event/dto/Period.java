package com.salect.event.dto;

import java.time.Instant;

/** 행사와 쿠폰이 함께 쓰는 기간 규칙. */
final class Period {

    static final String MESSAGE = "시작이 끝보다 빨라야 하고, 2020년부터 2100년 사이여야 합니다";

    // 연도를 잘못 적은 값과 DB에 저장할 수 없는 시각을 막는다
    private static final Instant MIN = Instant.parse("2020-01-01T00:00:00Z");
    private static final Instant MAX_EXCLUSIVE = Instant.parse("2101-01-01T00:00:00Z");

    private Period() {}

    /** null은 @NotNull이 알리므로 통과시킨다. */
    static boolean isValid(Instant start, Instant end) {
        return start == null
                || end == null
                || (start.isBefore(end) && !start.isBefore(MIN) && end.isBefore(MAX_EXCLUSIVE));
    }
}
