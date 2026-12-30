package com.salect.global.util;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** 시각과 한국 날짜를 서로 바꾼다. 가격 기록의 "그날"과 쿠폰 만료일은 모두 한국 날짜다. */
public final class KoreanDate {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private KoreanDate() {}

    public static LocalDate of(Instant instant) {
        return LocalDate.ofInstant(instant, KOREA);
    }

    /** 그날의 0시(한국 시각). */
    public static Instant startOf(LocalDate date) {
        return date.atStartOfDay(KOREA).toInstant();
    }

    /** 그날의 마지막 초(한국 시각 23:59:59). */
    public static Instant endOf(LocalDate date) {
        return date.atTime(23, 59, 59).atZone(KOREA).toInstant();
    }
}
