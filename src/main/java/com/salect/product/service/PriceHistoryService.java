package com.salect.product.service;

import com.salect.global.util.KoreanDate;
import com.salect.product.domain.ColorRule;
import com.salect.product.domain.PriceLevel;
import com.salect.product.domain.PriceReliability;
import com.salect.product.repository.PriceRecordRepository;
import com.salect.product.repository.PriceSummary;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 색만 다른 상품의 최근 가격 기록을 합쳐 보여 주고, 지금 판매가와 비교한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PriceHistoryService {

    private static final int WINDOW_DAYS = 180;

    private final PriceRecordRepository priceRecordRepository;
    private final Clock clock;

    /** currentPrices와 같은 순서로 비교 결과를 돌려준다. 몇 개든 조회는 한 번이다. */
    public List<PriceComparison> compareAll(List<CurrentPrice> currentPrices) {
        return compareAll(currentPrices, firstDay(clock));
    }

    /** 그 시각에 본 상품 하나의 비교 결과, 보통 가격에 견준 편, 기록을 함께 돌려준다. */
    public PriceHistory getHistory(CurrentPrice currentPrice, Instant now) {
        LocalDate firstDay = firstDay(now);
        PriceComparison comparison = compareAll(List.of(currentPrice), firstDay).getFirst();
        return new PriceHistory(
                comparison,
                findPriceLevel(currentPrice, comparison, firstDay),
                getRecords(currentPrice.productId(), firstDay));
    }

    private List<PriceComparison> compareAll(List<CurrentPrice> currentPrices, LocalDate firstDay) {
        if (currentPrices.isEmpty()) {
            return List.of();
        }
        List<PriceSummary> summaries =
                priceRecordRepository.summarizeAll(
                        currentPrices.stream().map(CurrentPrice::productId).toArray(Long[]::new),
                        currentPrices.stream()
                                .map(CurrentPrice::priceGroupKey)
                                .toArray(String[]::new),
                        currentPrices.stream().map(CurrentPrice::salePrice).toArray(Integer[]::new),
                        currentPrices.stream()
                                .map(price -> KoreanDate.of(price.pricedAt()))
                                .toArray(LocalDate[]::new),
                        firstDay);
        return IntStream.range(0, currentPrices.size())
                .mapToObj(i -> compare(currentPrices.get(i).salePrice(), summaries.get(i)))
                .toList();
    }

    private PriceLevel findPriceLevel(
            CurrentPrice currentPrice, PriceComparison comparison, LocalDate firstDay) {
        if (comparison.reliability() != PriceReliability.SUFFICIENT) {
            return null;
        }
        Integer usualPrice =
                priceRecordRepository
                        .findUsualPrices(new Long[] {currentPrice.productId()}, firstDay)
                        .getFirst();
        return PriceLevel.of(currentPrice.salePrice(), comparison.lowestPrice(), usualPrice);
    }

    private List<RecordedPrice> getRecords(Long productId, LocalDate firstDay) {
        return priceRecordRepository.findAllInGroup(productId, firstDay).stream()
                .map(
                        price ->
                                new RecordedPrice(
                                        price.getRecordedOn(),
                                        price.getSalePrice(),
                                        ColorRule.split(price.getProductName()).colorName()))
                .toList();
    }

    /** 가격 기록을 쓰기 시작하는 한국 날짜. 이보다 이른 기록은 쓰지 않는다. */
    static LocalDate firstDay(Clock clock) {
        return firstDay(clock.instant());
    }

    private static LocalDate firstDay(Instant now) {
        return KoreanDate.of(now).minusDays(WINDOW_DAYS);
    }

    private static PriceComparison compare(int salePrice, PriceSummary summary) {
        int recordCount = Math.toIntExact(summary.getRecordCount());
        PriceReliability reliability =
                PriceReliability.of(
                        recordCount,
                        summary.getDayCount(),
                        summary.getFirstDay(),
                        summary.getLastDay());
        if (reliability == PriceReliability.INSUFFICIENT) {
            return new PriceComparison(reliability, recordCount, null, null, null, null, null);
        }
        return new PriceComparison(
                reliability,
                recordCount,
                summary.getLowestPrice(),
                summary.getLowestRecordedOn(),
                summary.getHighestPrice(),
                summary.getHighestRecordedOn(),
                discountRate(salePrice, summary.getLowestPrice()));
    }

    // 최저가가 몇 원뿐이면 int 범위를 넘을 수 있다. 앱이 목록 전체를 읽지 못하게 되지 않도록 범위 안으로 자른다
    private static int discountRate(int salePrice, int lowestPrice) {
        long rate =
                BigDecimal.valueOf((lowestPrice - salePrice) * 100L)
                        .divide(BigDecimal.valueOf(lowestPrice), 0, RoundingMode.HALF_UP)
                        .longValueExact();
        return Math.clamp(rate, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }
}
