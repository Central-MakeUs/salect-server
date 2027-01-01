package com.salect.appversion.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VersionNumberTest {

    @ParameterizedTest
    @CsvSource({
        "1.9.0, 1.10.0",
        "1.0.9, 1.0.10",
        "9.0.0, 10.0.0",
        "1.99.99, 2.0.0",
        "1.2.99, 1.3.0",
        "0.0.0, 0.0.1",
        "999999998.0.0, 999999999.0.0",
        "0.999999999.999999999, 999999999.0.0"
    })
    @DisplayName("앞자리부터 숫자로 비교한다")
    void compareTo_differentVersions_comparesAsNumbers(String lower, String higher) {
        VersionNumber low = VersionNumber.parse(lower);
        VersionNumber high = VersionNumber.parse(higher);

        assertThat(low).isLessThan(high);
        assertThat(high).isGreaterThan(low);
    }

    @Test
    @DisplayName("세 숫자가 모두 같으면 같은 버전이다")
    void compareTo_sameVersion_isEqual() {
        assertThat(VersionNumber.parse("1.10.0"))
                .isEqualByComparingTo(VersionNumber.parse("1.10.0"));
    }
}
