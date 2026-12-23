package com.salect.product.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** 가격 기록이 비교에 쓸 만큼 쌓였는지. */
public enum PriceReliability {
    /** 기록이 1건 이하라 비교하지 않는다. */
    INSUFFICIENT,
    /** 비교는 하지만 기록한 날이나 기간이 짧다. */
    OBSERVED,
    /** 서로 다른 날 3일 이상, 14일 이상에 걸쳐 기록했다. */
    SUFFICIENT;

    private static final int MIN_DAYS = 3;
    private static final int MIN_PERIOD_DAYS = 14;

    /** 기록이 없으면 firstDay와 lastDay는 null이다. */
    public static PriceReliability of(
            long recordCount, long dayCount, LocalDate firstDay, LocalDate lastDay) {
        if (recordCount <= 1) {
            return INSUFFICIENT;
        }
        boolean isLongEnough = ChronoUnit.DAYS.between(firstDay, lastDay) >= MIN_PERIOD_DAYS;
        return dayCount >= MIN_DAYS && isLongEnough ? SUFFICIENT : OBSERVED;
    }
}
