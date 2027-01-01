package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.wishlist.domain.ProductCategory;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 보낸 상품을 합치고 모자란 수를 예시 상품으로 채우는 규칙을 확인한다. */
class SampleProductsTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    @ParameterizedTest
    @CsvSource({"0, 10", "3, 7", "9, 1", "10, 0", "11, 0"})
    @DisplayName("보낸 상품이 10개보다 적으면 예시 상품을 앞에서부터 더해 10개를 채운다")
    void fill_byRequestedCount_addsSamplesUpToTen(int requestedCount, int sampleCount) {
        List<SampleItem> items = samples(12).fill(requested(requestedCount));

        List<SampleItem> expected = new ArrayList<>();
        for (int i = 0; i < requestedCount; i++) {
            expected.add(new SampleItem(i, item("보낸 상품 " + i, 1_000)));
        }
        for (int i = 0; i < sampleCount; i++) {
            expected.add(new SampleItem(null, item("예시 상품 " + i, 2_000)));
        }
        assertThat(items).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("예시 상품이 모자라면 있는 만큼만 채운다")
    void fill_fewSamples_addsAll() {
        assertThat(samples(2).fill(requested(3))).hasSize(5);
        assertThat(samples(0).fill(List.of())).isEmpty();
    }

    @Test
    @DisplayName("보낸 상품과 같은 예시 상품은 건너뛰고 그다음 예시 상품으로 채운다")
    void fill_sampleAlreadyRequested_isSkipped() {
        List<SampleItem> items =
                samples(12).fill(List.of(item("예시  상품 0 ", 9_000), item("예시 상품 2", 9_000)));

        assertThat(items)
                .hasSize(10)
                .extracting(item -> item.product().name())
                .startsWith("예시 상품 0", "예시 상품 2", "예시 상품 1", "예시 상품 3")
                .doesNotHaveDuplicates();
        assertThat(items.getFirst()).isEqualTo(new SampleItem(0, item("예시 상품 0", 9_000)));
    }

    @Test
    @DisplayName("공백과 밑줄만 다른 이름은 같은 상품으로 합치고, 같은 예시 상품은 건너뛴다")
    void fill_spacingDiffers_isSame() {
        List<SampleItem> items =
                samples(2).fill(List.of(item("예시_상품 0", 9_000), item("예시상품0", 8_000)));

        assertThat(items)
                .containsExactly(
                        new SampleItem(1, item("예시상품0", 8_000)),
                        new SampleItem(null, item("예시 상품 1", 2_000)));
    }

    @Test
    @DisplayName("브랜드가 다르거나 색이 다르면 다른 상품이다")
    void fill_differentBrandOrColor_isNotSame() {
        List<SampleItem> items =
                samples(0)
                        .fill(
                                List.of(
                                        item("니트", 1_000),
                                        item("니트 블랙", 1_000),
                                        new SampleCombinationItemRequest(
                                                null, "니트", ProductCategory.TOP, 1_000, null)));

        assertThat(items).hasSize(3);
    }

    @Test
    @DisplayName("같은 상품을 또 보내면 앞의 자리에 뒤의 값을 쓰고, 합친 뒤의 수로 채운다")
    void fill_duplicateRequests_keepLaterValue() {
        List<SampleCombinationItemRequest> requested = new ArrayList<>(requested(10));
        requested.set(9, item("보낸 상품 0", 7_000));

        List<SampleItem> items = samples(12).fill(requested);

        assertThat(items).hasSize(10);
        assertThat(items.getFirst()).isEqualTo(new SampleItem(9, item("보낸 상품 0", 7_000)));
        assertThat(items.getLast()).isEqualTo(new SampleItem(null, item("예시 상품 0", 2_000)));
    }

    @Test
    @DisplayName("같은 상품의 뒤의 분류를 읽지 못했으면(ETC) 앞의 분류를 남긴다")
    void fill_duplicateWithoutCategory_keepsEarlierCategory() {
        List<SampleItem> items =
                samples(0)
                        .fill(
                                List.of(
                                        item("니트", 1_000),
                                        new SampleCombinationItemRequest(
                                                "브랜드", "니트", null, 2_000, 1_500)));

        assertThat(items)
                .containsExactly(
                        new SampleItem(
                                1,
                                new SampleCombinationItemRequest(
                                        "브랜드", "니트", ProductCategory.TOP, 2_000, 1_500)));
    }

    private static List<SampleCombinationItemRequest> requested(int count) {
        return IntStream.range(0, count).mapToObj(i -> item("보낸 상품 " + i, 1_000)).toList();
    }

    private static SampleCombinationItemRequest item(String name, int salePrice) {
        return new SampleCombinationItemRequest("브랜드", name, ProductCategory.TOP, salePrice, null);
    }

    private static SampleProducts samples(int count) {
        String json =
                IntStream.range(0, count)
                        .mapToObj(
                                i ->
                                        ("{\"brand\": \"브랜드\", \"name\": \"예시 상품 %d\","
                                                        + " \"category\": \"TOP\", \"salePrice\": 2000}")
                                                .formatted(i))
                        .collect(Collectors.joining(",", "[", "]"));
        return new SampleProducts(new SampleCombinationProperties(100_000, json), VALIDATOR);
    }
}
