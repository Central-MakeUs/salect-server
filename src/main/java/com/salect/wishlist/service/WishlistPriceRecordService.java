package com.salect.wishlist.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.util.KoreanDate;
import com.salect.product.domain.ColorRule;
import com.salect.product.service.CurrentPrice;
import com.salect.product.service.PriceComparison;
import com.salect.product.service.PriceHistory;
import com.salect.product.service.PriceHistoryService;
import com.salect.product.service.RecordedPrice;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.WishlistPriceRecordResponse;
import com.salect.wishlist.dto.WishlistPriceRecordsResponse;
import com.salect.wishlist.repository.WishlistItemRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 위시리스트 상품 하나의 가격 기록과 비교 결과를 보여 준다. */
@Service
@RequiredArgsConstructor
public class WishlistPriceRecordService {

    private final WishlistItemRepository wishlistItemRepository;
    private final PriceHistoryService priceHistoryService;

    /**
     * 없는 상품과 남의 상품은 구분하지 않는다.
     *
     * <p>비교와 기록을 따로 조회하므로, 그 사이에 다른 회원이 담아도 개수와 최저가가 기록과 어긋나지 않게 같은 시점의 값을 읽는다.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public WishlistPriceRecordsResponse getPriceRecords(Long userId, Long itemId) {
        WishlistItem item =
                wishlistItemRepository
                        .findOwned(itemId, userId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
        PriceHistory history =
                priceHistoryService.getHistory(
                        new CurrentPrice(
                                item.getProduct().getId(),
                                item.getSalePrice(),
                                item.getPricedAt()));
        PriceComparison comparison = history.comparison();
        List<RecordedPrice> records = history.records();

        RecordedPrice lowest =
                find(records, comparison.lowestRecordedOn(), comparison.lowestPrice());
        RecordedPrice highest =
                find(records, comparison.highestRecordedOn(), comparison.highestPrice());
        RecordedPrice addedDay = findAddedDay(records, item);
        return new WishlistPriceRecordsResponse(
                comparison.reliability(),
                comparison.recordCount(),
                comparison.lowestPrice(),
                comparison.lowestRecordedOn(),
                lowest == null ? null : lowest.colorName(),
                comparison.highestPrice(),
                comparison.highestRecordedOn(),
                highest == null ? null : highest.colorName(),
                comparison.discountRate(),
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
                        .toList());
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

    private static RecordedPrice findAddedDay(List<RecordedPrice> records, WishlistItem item) {
        LocalDate addedOn = KoreanDate.of(item.getAddedAt());
        List<RecordedPrice> sameDay =
                records.stream().filter(record -> record.recordedOn().equals(addedOn)).toList();
        // 처음 담은 가격이 기록에 없으면 그날의 기록은 다른 회원의 것이다. 내가 담은 가격과 같은 기록에만 붙인다
        if (!item.isAddedPriceRecorded()) {
            return item.isPriceUnchangedSinceAdded()
                    ? find(sameDay, addedOn, item.getSalePrice())
                    : null;
        }
        return sameDay.size() == 1
                ? sameDay.getFirst()
                : find(sameDay, addedOn, item.getSalePrice());
    }

    private static boolean isOtherColorIncluded(List<RecordedPrice> records, WishlistItem item) {
        String myColor = ColorRule.split(item.getProduct().getName()).colorName();
        return records.stream()
                .map(RecordedPrice::colorName)
                .anyMatch(
                        color ->
                                myColor == null ? color != null : !myColor.equalsIgnoreCase(color));
    }

    // 최근 기록부터 있으므로 다음 자리가 바로 전 기록이다
    private static Integer changeAmount(List<RecordedPrice> records, int index) {
        return index + 1 == records.size()
                ? null
                : records.get(index).salePrice() - records.get(index + 1).salePrice();
    }
}
