package com.salect.combination.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 저장한 조합의 상품을 바꾸거나 다시 저장할 때 무엇이 바뀌는지 확인한다. */
class SavedCombinationTest {

    private static final Instant FIRST = Instant.parse("2026-12-25T03:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-26T03:00:00Z");

    @Test
    @DisplayName("처음 저장하면 종류, 예산, 상품 수, 상품별 예상가, 저장 시각을 남긴다")
    void create_keepsValues() {
        SavedCombination combination = saved(SavedCombinationKind.VARIETY, 300_000);

        assertThat(combination.getUserId()).isEqualTo(42L);
        assertThat(combination.getKind()).isEqualTo(SavedCombinationKind.VARIETY);
        assertThat(combination.getBudget()).isEqualTo(300_000);
        assertThat(combination.getItemCount()).isEqualTo(2);
        assertThat(combination.getSavedAt()).isEqualTo(FIRST);
        assertThat(expectedPrices(combination)).isEqualTo(Map.of(1L, 9_000, 2L, 8_000));
    }

    @Test
    @DisplayName("다른 상품으로 바꾸면 CUSTOM이 되고 나머지 값도 새 값이 된다")
    void changeItems_differentItems_becomesCustom() {
        SavedCombination combination = saved(SavedCombinationKind.VARIETY, 300_000);

        combination.changeItems(null, Map.of(2L, 7_000, 3L, 6_000, 4L, 5_000), LATER);

        assertThat(combination.getKind()).isEqualTo(SavedCombinationKind.CUSTOM);
        assertThat(combination.getBudget()).isNull();
        assertThat(combination.getItemCount()).isEqualTo(3);
        assertThat(combination.getSavedAt()).isEqualTo(LATER);
        assertThat(expectedPrices(combination)).isEqualTo(Map.of(2L, 7_000, 3L, 6_000, 4L, 5_000));
    }

    @Test
    @DisplayName("상품 하나만 빼도 CUSTOM이 된다")
    void changeItems_subset_becomesCustom() {
        SavedCombination combination = saved(SavedCombinationKind.VARIETY, 300_000);

        combination.changeItems(300_000, Map.of(1L, 9_000), LATER);

        assertThat(combination.getKind()).isEqualTo(SavedCombinationKind.CUSTOM);
    }

    @Test
    @DisplayName("같은 상품으로 바꾸면 종류는 그대로고 예산, 예상가, 저장 시각만 새 값이 된다")
    void changeItems_sameItems_keepsKind() {
        SavedCombination combination = saved(SavedCombinationKind.VARIETY, 300_000);

        combination.changeItems(200_000, Map.of(1L, 9_500, 2L, 8_500), LATER);

        assertThat(combination.getKind()).isEqualTo(SavedCombinationKind.VARIETY);
        assertThat(combination.getBudget()).isEqualTo(200_000);
        assertThat(combination.getSavedAt()).isEqualTo(LATER);
        assertThat(expectedPrices(combination)).isEqualTo(Map.of(1L, 9_500, 2L, 8_500));
    }

    @Test
    @DisplayName("더 싼 추천 조합으로 바꾸면 상품이 달라도 종류와 예산은 그대로고 나머지만 새 값이 된다")
    void changeToCheaper_differentItems_keepsKindAndBudget() {
        SavedCombination combination = saved(SavedCombinationKind.VARIETY, 300_000);

        combination.changeToCheaper(Map.of(2L, 7_000, 3L, 6_000, 4L, 5_000), LATER);

        assertThat(combination.getKind()).isEqualTo(SavedCombinationKind.VARIETY);
        assertThat(combination.getBudget()).isEqualTo(300_000);
        assertThat(combination.getItemCount()).isEqualTo(3);
        assertThat(combination.getSavedAt()).isEqualTo(LATER);
        assertThat(expectedPrices(combination)).isEqualTo(Map.of(2L, 7_000, 3L, 6_000, 4L, 5_000));
    }

    @Test
    @DisplayName("종류와 상품이 모두 같아야 같은 조합이다")
    void isSame_needsKindAndItems() {
        SavedCombination combination = saved(SavedCombinationKind.VARIETY, 300_000);

        assertThat(combination.isSame(SavedCombinationKind.VARIETY, Set.of(1L, 2L))).isTrue();
        assertThat(combination.isSame(SavedCombinationKind.CUSTOM, Set.of(1L, 2L))).isFalse();
        assertThat(combination.isSame(SavedCombinationKind.VARIETY, Set.of(1L))).isFalse();
        assertThat(combination.isSame(SavedCombinationKind.VARIETY, Set.of(1L, 3L))).isFalse();
    }

    @Test
    @DisplayName("남아 있는 상품의 예상가가 하나라도 저장할 때와 다르면 바뀐 것이고, 빠진 상품은 보지 않는다")
    void hasChangedPrice_comparesRemainingItems() {
        SavedCombination combination = saved(SavedCombinationKind.VARIETY, 300_000);

        assertThat(combination.hasChangedPrice(Map.of(1L, 9_000, 2L, 8_000))).isFalse();
        assertThat(combination.hasChangedPrice(Map.of(1L, 9_000, 2L, 7_999))).isTrue();
        assertThat(combination.hasChangedPrice(Map.of(1L, 9_000))).isFalse();
        assertThat(combination.hasChangedPrice(Map.of(1L, 9_001))).isTrue();
    }

    private static SavedCombination saved(SavedCombinationKind kind, Integer budget) {
        return new SavedCombination(42L, kind, budget, Map.of(1L, 9_000, 2L, 8_000), FIRST);
    }

    private static Map<Long, Integer> expectedPrices(SavedCombination combination) {
        return combination.getItems().stream()
                .collect(
                        Collectors.toMap(
                                SavedCombinationItem::getWishlistItemId,
                                SavedCombinationItem::getSavedExpectedPrice));
    }
}
