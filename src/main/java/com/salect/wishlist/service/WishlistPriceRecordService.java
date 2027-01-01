package com.salect.wishlist.service;

import com.salect.global.util.KoreanDate;
import com.salect.pricing.dto.AppliedCartCouponResponse;
import com.salect.product.domain.ColorRule;
import com.salect.product.domain.PriceReliability;
import com.salect.product.service.CurrentPrice;
import com.salect.product.service.PriceComparison;
import com.salect.product.service.PriceHistory;
import com.salect.product.service.PriceHistoryService;
import com.salect.product.service.RecordedPrice;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.WishlistPriceRangeResponse;
import com.salect.wishlist.dto.WishlistPriceRecordResponse;
import com.salect.wishlist.dto.WishlistPriceRecordsResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 위시리스트 상품 하나의 가격 기록과 비교 결과, 안내할 주문 쿠폰을 보여 준다. */
@Service
@RequiredArgsConstructor
public class WishlistPriceRecordService {

    private final WishlistItemFinder wishlistItemFinder;
    private final PriceHistoryService priceHistoryService;
    private final CartCouponFinder cartCouponFinder;
    private final Clock clock;

    /**
     * 없는 상품과 남의 상품은 구분하지 않는다.
     *
     * <p>비교와 기록을 따로 조회하므로, 그 사이에 다른 회원이 담아도 개수와 최저가가 기록과 어긋나지 않게 같은 시점의 값을 읽는다. 등급과 쿠폰도 같은 시점의 값이라,
     * 읽는 사이 탈퇴해도 일부만 빠진 값으로 고르지 않는다.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WishlistPriceRecordsResponse getPriceRecords(Long userId, Long itemId) {
        WishlistItem item = wishlistItemFinder.findOwned(userId, itemId);
        // 조회 사이에 한국 자정이 지나도 기록과 쿠폰을 같은 날짜로 보도록 시각을 한 번만 읽는다
        Instant now = clock.instant();
        PriceHistory history =
                priceHistoryService.getHistory(
                        new CurrentPrice(
                                item.getProduct().getId(), item.getSalePrice(), item.getPricedAt()),
                        now);
        PriceComparison comparison = history.comparison();
        List<RecordedPrice> records = history.records();

        RecordedPrice comparedLowest =
                find(records, comparison.lowestRecordedOn(), comparison.lowestPrice());
        RecordedPrice comparedHighest =
                find(records, comparison.highestRecordedOn(), comparison.highestPrice());
        boolean isComparable = comparison.reliability() != PriceReliability.INSUFFICIENT;
        RecordedPrice lowest = isComparable ? findLowest(records) : null;
        RecordedPrice highest = isComparable ? findHighest(records) : null;
        RecordedPrice addedDay = findAddedDay(records, item);
        return new WishlistPriceRecordsResponse(
                comparison.reliability(),
                comparison.recordCount(),
                comparison.lowestPrice(),
                comparison.lowestRecordedOn(),
                comparedLowest == null ? null : comparedLowest.colorName(),
                comparison.highestPrice(),
                comparison.highestRecordedOn(),
                comparedHighest == null ? null : comparedHighest.colorName(),
                comparison.discountRate(),
                history.priceLevel(),
                isComparable ? toPriceRange(item, lowest, highest) : null,
                isOtherColorIncluded(records, item),
                IntStream.range(0, records.size())
                        .mapToObj(
                                i -> {
                                    RecordedPrice record = records.get(i);
                                    return new WishlistPriceRecordResponse(
                                            record.recordedOn(),
                                            record.salePrice(),
                                            record.colorName(),
                                            changeAmount(records, i),
                                            record.equals(addedDay),
                                            record.equals(lowest),
                                            record.equals(highest));
                                })
                        .toList(),
                AppliedCartCouponResponse.from(cartCouponFinder.findBest(userId, item, now)));
    }

    // 날짜와 판매가가 같은 기록은 하나뿐이다
    private static RecordedPrice find(
            List<RecordedPrice> records, LocalDate recordedOn, Integer salePrice) {
        return records.stream()
                .filter(record -> record.recordedOn().equals(recordedOn))
                .filter(record -> Integer.valueOf(record.salePrice()).equals(salePrice))
                .findFirst()
                .orElse(null);
    }

    // 최근 기록부터 있고 min, max는 같은 값이면 앞의 것을 고르므로, 같은 가격이면 가장 최근 기록이다
    private static RecordedPrice findLowest(List<RecordedPrice> records) {
        return records.stream()
                .min(Comparator.comparingInt(RecordedPrice::salePrice))
                .orElseThrow();
    }

    private static RecordedPrice findHighest(List<RecordedPrice> records) {
        return records.stream()
                .max(Comparator.comparingInt(RecordedPrice::salePrice))
                .orElseThrow();
    }

    // 직접 입력했거나 확인을 기다리는 지금 가격은 기록에 없으므로 따로 견준다
    private static WishlistPriceRangeResponse toPriceRange(
            WishlistItem item, RecordedPrice lowest, RecordedPrice highest) {
        int salePrice = item.getSalePrice();
        return new WishlistPriceRangeResponse(
                Math.min(salePrice, lowest.salePrice()),
                salePrice < lowest.salePrice() ? myColor(item) : lowest.colorName(),
                Math.max(salePrice, highest.salePrice()),
                salePrice > highest.salePrice() ? myColor(item) : highest.colorName());
    }

    private static RecordedPrice findAddedDay(List<RecordedPrice> records, WishlistItem item) {
        LocalDate addedOn = KoreanDate.of(item.getAddedAt());
        List<RecordedPrice> sameDay =
                records.stream().filter(record -> record.recordedOn().equals(addedOn)).toList();
        // 다른 사람의 가격을 따라갔으면 지금 가격은 내가 담은 날과 상관없으므로 담았을 때 가격으로 찾는다
        boolean isFollowed = item.isFollowing();
        int salePrice = isFollowed ? item.getAddedPrice() : item.getSalePrice();
        // 처음 담은 가격이 기록에 없으면 그날의 기록은 다른 회원의 것이다. 내가 담은 가격과 같은 기록에만 붙인다
        if (!item.isAddedPriceRecorded()) {
            return isFollowed || item.isPriceUnchangedSinceAdded()
                    ? find(sameDay, addedOn, salePrice)
                    : null;
        }
        return sameDay.size() == 1 ? sameDay.getFirst() : find(sameDay, addedOn, salePrice);
    }

    private static boolean isOtherColorIncluded(List<RecordedPrice> records, WishlistItem item) {
        String myColor = myColor(item);
        return records.stream()
                .map(RecordedPrice::colorName)
                .anyMatch(
                        color ->
                                myColor == null ? color != null : !myColor.equalsIgnoreCase(color));
    }

    private static String myColor(WishlistItem item) {
        return ColorRule.split(item.getProduct().getName()).colorName();
    }

    // 최근 기록부터 있으므로 다음 자리가 바로 전 기록이다
    private static Integer changeAmount(List<RecordedPrice> records, int index) {
        return index + 1 == records.size()
                ? null
                : records.get(index).salePrice() - records.get(index + 1).salePrice();
    }
}
