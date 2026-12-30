package com.salect.wishlist.domain;

import static com.salect.wishlist.domain.CapturePairing.Kind.CHANGED;
import static com.salect.wishlist.domain.CapturePairing.Kind.NEW;
import static com.salect.wishlist.domain.CapturePairing.Kind.SAME;
import static com.salect.wishlist.domain.CapturePairing.Kind.UNKNOWN;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.wishlist.domain.CapturePairing.Pair;
import com.salect.wishlist.domain.CapturePairing.Price;
import com.salect.wishlist.domain.CapturePairing.Saved;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 잘린 이름이 같은 상품들을 가격으로 짝짓는 규칙을 확인한다. */
class CapturePairingTest {

    @Test
    @DisplayName("담긴 상품이 없으면 모두 새 상품이다")
    void pair_withoutExisting_addsAll() {
        assertThat(pair(prices(50_000, 50_000), prices())).containsExactly(added(), added());
    }

    @Test
    @DisplayName("판매가와 쿠폰가가 모두 같으면 순서가 달라도 같은 상품이다")
    void pair_samePrices_matchesRegardlessOfOrder() {
        assertThat(pair(prices(60_000, 50_000), prices(50_000, 60_000)))
                .containsExactly(same(1), same(0));
    }

    @Test
    @DisplayName("쿠폰가까지 같은 것을 먼저 짝짓고, 남은 것은 판매가만 같아도 짝짓는다")
    void pair_sameSalePrice_prefersSameCouponPrice() {
        List<Price> captures = List.of(price(50_000, 40_000), price(50_000, 45_000));
        List<Price> existing = List.of(price(50_000, 45_000), price(50_000, null));

        assertThat(pair(captures, existing)).containsExactly(same(1), same(0));
    }

    @Test
    @DisplayName("같은 가격이 여러 개면 담긴 상품 하나에 캡처 하나씩만 짝짓는다")
    void pair_duplicatePrices_usesEachExistingOnce() {
        assertThat(pair(prices(50_000, 50_000), prices(50_000, 50_000)))
                .containsExactly(same(0), same(1));
        assertThat(pair(prices(50_000, 50_000), prices(50_000))).containsExactly(same(0), added());
    }

    @Test
    @DisplayName("50,000·60,000이 담겨 있고 50,000·55,000을 찍으면 60,000이 55,000으로 바뀐 것이다")
    void pair_oneLeftOnEachSide_changesPrice() {
        assertThat(pair(prices(50_000, 55_000), prices(50_000, 60_000)))
                .containsExactly(same(0), changed(1));
    }

    @Test
    @DisplayName("50,000·60,000이 담겨 있고 45,000·55,000을 찍으면 어느 상품인지 모른다")
    void pair_differentPricesForSeveral_isUnknown() {
        assertThat(pair(prices(45_000, 55_000), prices(50_000, 60_000)))
                .containsExactly(unknown(0), unknown(1));
    }

    @Test
    @DisplayName("50,000·60,000이 담겨 있고 55,000 하나만 찍으면 어느 상품인지 모른다")
    void pair_fewerCapturesThanExisting_isUnknown() {
        assertThat(pair(prices(55_000), prices(50_000, 60_000))).containsExactly(unknown(0));
    }

    @Test
    @DisplayName("50,000·60,000이 담겨 있고 45,000을 두 개 찍으면 둘 다 45,000으로 바뀐 것이다")
    void pair_allSameNewPrice_changesAll() {
        assertThat(pair(prices(45_000, 45_000), prices(50_000, 60_000)))
                .containsExactly(changed(0), changed(1));
    }

    @Test
    @DisplayName("남은 캡처의 판매가가 모두 같고 담긴 상품보다 많으면, 바꾸고 넘친 것은 새 상품이다")
    void pair_sameNewPriceAndMore_changesThenAdds() {
        assertThat(pair(prices(45_000, 45_000, 45_000), prices(50_000, 60_000)))
                .containsExactly(changed(0), changed(1), added());
    }

    @Test
    @DisplayName("남은 캡처가 담긴 상품보다 많고 판매가가 서로 다르면 담긴 상품은 두고 모두 새 상품이다")
    void pair_differentPricesAndMore_addsAll() {
        assertThat(pair(prices(45_000, 55_000), prices(50_000))).containsExactly(added(), added());
    }

    @Test
    @DisplayName("같은 것을 뺀 나머지의 개수로 정한다")
    void pair_countsOnlyRemaining() {
        assertThat(pair(prices(50_000, 45_000, 55_000), prices(50_000, 60_000)))
                .containsExactly(same(0), added(), added());
        assertThat(pair(prices(50_000, 55_000), prices(50_000))).containsExactly(same(0), added());
        assertThat(pair(prices(50_000), prices(50_000, 60_000))).containsExactly(same(0));
    }

    @Test
    @DisplayName("남은 캡처의 쿠폰가가 서로 달라도 판매가가 같으면 바뀐 것이다")
    void pair_onlyCouponPricesDiffer_changesAll() {
        assertThat(
                        pair(
                                List.of(price(45_000, 40_000), price(45_000, null)),
                                prices(50_000, 60_000)))
                .containsExactly(changed(0), changed(1));
    }

    @Test
    @DisplayName("방금 찍은 상품은 가격이 같을 때만 같은 상품이고, 다르면 새 상품이다")
    void pair_justCaptured_isNeverChanged() {
        List<Saved> justCaptured =
                List.of(
                        new Saved(price(50_000, null), true, null),
                        new Saved(price(60_000, null), true, null));

        assertThat(CapturePairing.pair(prices(60_000, 70_000), justCaptured))
                .containsExactly(same(1), added());
        assertThat(CapturePairing.pair(prices(45_000, 55_000), justCaptured))
                .containsExactly(added(), added());
    }

    @Test
    @DisplayName("방금 찍은 상품을 빼고 남은 상품의 가격만 바꾼다")
    void pair_someJustCaptured_changesOnlyOthers() {
        List<Saved> existing =
                List.of(
                        new Saved(price(50_000, null), true, null),
                        new Saved(price(60_000, null), false, null));

        assertThat(CapturePairing.pair(prices(55_000), existing)).containsExactly(changed(1));
    }

    @Test
    @DisplayName("결과를 반영한 뒤 같은 캡처를 다시 짝지으면 늘지도 바뀌지도 않는다")
    void pair_again_addsAndChangesNothing() {
        Random random = new Random(7);
        for (int round = 0; round < 5_000; round++) {
            List<Price> captures = randomPrices(random, 1 + random.nextInt(4));
            List<Price> existing = randomPrices(random, random.nextInt(5));
            List<Price> saved = apply(captures, existing);

            assertThat(apply(captures, saved)).as(captures + " / " + existing).isEqualTo(saved);
        }
    }

    // 짝지은 상품은 값을 그대로 두고, 바뀐 상품은 캡처의 값으로 바꾸고, 새 상품은 뒤에 더한다
    private static List<Price> apply(List<Price> captures, List<Price> existing) {
        Price[] kept = existing.toArray(Price[]::new);
        List<Pair> pairs = pair(captures, existing);
        assertThat(pairs).hasSameSizeAs(captures);
        assertThat(pairs.stream().map(Pair::existingIndex).filter(Objects::nonNull))
                .doesNotHaveDuplicates();
        Stream.Builder<Price> addedPrices = Stream.builder();
        for (int i = 0; i < captures.size(); i++) {
            switch (pairs.get(i).kind()) {
                case CHANGED -> kept[pairs.get(i).existingIndex()] = captures.get(i);
                case NEW -> addedPrices.add(captures.get(i));
                default -> {}
            }
        }
        return Stream.concat(Arrays.stream(kept), addedPrices.build()).toList();
    }

    private static List<Price> randomPrices(Random random, int size) {
        return Stream.generate(
                        () ->
                                price(
                                        1_000 * (1 + random.nextInt(4)),
                                        random.nextBoolean() ? null : 500))
                .limit(size)
                .toList();
    }

    private static List<Pair> pair(List<Price> captures, List<Price> existing) {
        return CapturePairing.pair(
                captures, existing.stream().map(price -> new Saved(price, false, null)).toList());
    }

    private static List<Price> prices(Integer... salePrices) {
        return Stream.of(salePrices).map(salePrice -> price(salePrice, null)).toList();
    }

    private static Price price(int salePrice, Integer couponPrice) {
        return new Price(salePrice, couponPrice);
    }

    private static Pair same(int index) {
        return new Pair(SAME, index);
    }

    private static Pair changed(int index) {
        return new Pair(CHANGED, index);
    }

    private static Pair unknown(int index) {
        return new Pair(UNKNOWN, index);
    }

    private static Pair added() {
        return new Pair(NEW, null);
    }
}
