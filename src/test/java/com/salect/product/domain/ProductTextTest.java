package com.salect.product.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProductTextTest {

    @Test
    @DisplayName("자모가 풀리고 낱말 사이에 공백이 여러 개인 200자 이름도 정리한다")
    void normalize_longestRealisticName_isNormalized() {
        String name = "흰색니트".repeat(39) + " " + "흰색니트".repeat(10) + " 흰";
        assertThat(name).hasSize(199);
        String raw = Normalizer.normalize(name, Normalizer.Form.NFD).replace(" ", " ".repeat(200));

        assertThat(ProductText.normalize("  " + raw + "\n")).isEqualTo(name);
    }

    @Test
    @DisplayName("원문이 2,000자면 정리하고, 넘으면 정리하지 않고 그대로 돌려준다")
    void normalize_tooLongText_isReturnedAsIs() {
        String longest = "니트" + " ".repeat(1_997) + "A";
        String tooLong = longest + " ";

        assertThat(ProductText.normalize(longest)).isEqualTo("니트 A");
        assertThat(ProductText.normalize(tooLong)).isSameAs(tooLong);
        assertThat(ProductText.normalizeBrand(tooLong)).isSameAs(tooLong);
    }

    @ParameterizedTest
    @CsvSource({
        "울 니트 - 챠콜, 울니트_-챠, true",
        "울니트, 울 니트_, true",
        "_울니트, 울, true",
        "울니트, '', true",
        "울 니트, 울니트 챠, false",
        "울 _, 울니, false",
        "울-니트, 울니트, false",
        "Knit, knit, false"
    })
    @DisplayName("공백과 밑줄을 빼고 앞부분을 견준 결과는 뺀 값끼리 견준 것과 같다")
    void startsWithIgnoringSpacing_sameAsRemoved(String name, String prefix, boolean expected) {
        assertThat(ProductText.startsWithIgnoringSpacing(name, prefix)).isEqualTo(expected);
        assertThat(ProductText.removeSpacing(name).startsWith(ProductText.removeSpacing(prefix)))
                .isEqualTo(expected);
    }
}
