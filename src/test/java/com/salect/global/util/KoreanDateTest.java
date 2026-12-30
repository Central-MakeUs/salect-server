package com.salect.global.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class KoreanDateTest {

    @Test
    @DisplayName("하루의 마지막 시각은 한국 시각 23시 59분 59초다")
    void endOf_isLastSecondInKorea() {
        Instant end = KoreanDate.endOf(LocalDate.of(2026, 12, 31));

        assertThat(end).isEqualTo(Instant.parse("2026-12-31T14:59:59Z"));
        assertThat(KoreanDate.of(end)).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(KoreanDate.of(end.plusSeconds(1))).isEqualTo(LocalDate.of(2027, 1, 1));
    }

    @Test
    @DisplayName("하루의 첫 시각은 한국 시각 0시다")
    void startOf_isMidnightInKorea() {
        Instant start = KoreanDate.startOf(LocalDate.of(2026, 12, 31));

        assertThat(start).isEqualTo(Instant.parse("2026-12-30T15:00:00Z"));
        assertThat(KoreanDate.of(start)).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(KoreanDate.of(start.minusSeconds(1))).isEqualTo(LocalDate.of(2026, 12, 30));
    }
}
