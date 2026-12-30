package com.salect.product.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 상품 이름과 브랜드를 받는 모든 요청이, 너무 길어 정리하지 않은 원문을 거절하는지 확인한다. */
class LongProductTextTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();
    // 정리하면 세 글자라 통과할 값이다
    private static final String TOO_LONG = "니트" + " ".repeat(3_000) + "A";

    @ParameterizedTest
    @MethodSource("requests")
    @DisplayName("너무 긴 원문은 정리하면 짧아지더라도 거절한다")
    void validate_tooLongText_isRejected(Object request, List<String> fields) {
        assertThat(VALIDATOR.validate(request))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactlyInAnyOrderElementsOf(fields);
    }

    static List<Arguments> requests() {
        List<String> both = List.of("brand", "name");
        return List.of(
                Arguments.of(
                        new SampleCombinationItemRequest(TOO_LONG, TOO_LONG, null, 1, null), both),
                Arguments.of(
                        new WishlistAddItemRequest(
                                TOO_LONG, TOO_LONG, null, null, 1, null, null, null, null),
                        both),
                Arguments.of(
                        new AdminPriceRecordItemRequest(
                                TOO_LONG, TOO_LONG, 1, null, LocalDate.of(2026, 12, 1)),
                        both),
                Arguments.of(
                        new WishlistUpdateRequest(TOO_LONG, null, null, null, null),
                        List.of("name")));
    }
}
