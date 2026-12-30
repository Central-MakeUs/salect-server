package com.salect.product.service;

import com.salect.global.util.KoreanDate;
import com.salect.product.domain.PriceSource;
import com.salect.product.repository.PriceRecordRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 캡처한 가격을 누구의 것인지 알 수 없는 공용 가격 기록으로 남기고, 상품의 최근 가격에 반영한다. */
@Service
@RequiredArgsConstructor
public class PriceRecordService {

    private static final Comparator<DailyPrice> LOCK_ORDER =
            Comparator.comparing(DailyPrice::productId)
                    .thenComparing(DailyPrice::capturedOn)
                    .thenComparing(DailyPrice::salePrice)
                    .thenComparing(
                            DailyPrice::couponPrice,
                            Comparator.nullsFirst(Comparator.naturalOrder()));

    private final PriceRecordRepository priceRecordRepository;
    private final LatestPriceService latestPriceService;
    private final Clock clock;

    /** 한국 날짜로 같은 날 같은 가격은 한 건만 남긴다. 최근 가격에는 {@link #updateLatestPrices}로 따로 반영한다. */
    @Transactional
    public void record(List<CapturedPrice> prices) {
        insert(prices, PriceSource.USER_CAPTURE);
    }

    /**
     * {@link #record}로 남긴 가격을 최근 가격에 반영한다. 같은 상품을 담는 다른 회원이 이 트랜잭션이 끝날 때까지 기다리므로, 다른 일을 모두 마치고 맨
     * 마지막에 부른다.
     */
    @Transactional
    public void updateLatestPrices(List<CapturedPrice> prices) {
        latestPriceService.update(prices.stream().map(PriceRecordService::toObserved).toList());
    }

    /**
     * 회원이 맞다고 확인한 가격을 남긴다. 바로 남긴 캡처와는 출처로만 구분한다. 한 번 잘못 확인한 가격이 모두의 가격을 바꾸지 않도록, 최근 가격에는 다른 날 확인한
     * 비슷한 가격이 또 있을 때만 반영한다.
     */
    @Transactional
    public void recordConfirmed(CapturedPrice price) {
        // 두 회원이 동시에 확인하면 서로의 기록을 보지 못해 둘 다 반영되지 않을 수 있어, 확인끼리는 차례로 처리한다
        priceRecordRepository.lockConfirmedPrices();
        insert(List.of(price), PriceSource.USER_CONFIRMED);
        boolean isConfirmedOnOtherDay =
                priceRecordRepository.existsSimilarConfirmedOnOtherDay(
                        price.productId(),
                        price.salePrice(),
                        KoreanDate.of(price.capturedAt()),
                        PriceHistoryService.firstDay(clock));
        if (isConfirmedOnOtherDay) {
            latestPriceService.update(List.of(toObserved(price)));
        }
    }

    private static ObservedPrice toObserved(CapturedPrice price) {
        return new ObservedPrice(price.productId(), price.salePrice(), price.capturedAt());
    }

    private void insert(List<CapturedPrice> prices, PriceSource source) {
        // 여러 회원이 같은 가격들을 동시에 남겨도 서로 기다리지 않도록 항상 같은 순서로 넣는다
        List<DailyPrice> ordered =
                prices.stream().map(DailyPrice::from).distinct().sorted(LOCK_ORDER).toList();
        priceRecordRepository.insertAllIfAbsent(
                ordered.stream().map(DailyPrice::productId).toArray(Long[]::new),
                ordered.stream().map(DailyPrice::salePrice).toArray(Integer[]::new),
                ordered.stream().map(DailyPrice::couponPrice).toArray(Integer[]::new),
                ordered.stream().map(DailyPrice::capturedOn).toArray(LocalDate[]::new),
                source.name());
    }

    private record DailyPrice(
            Long productId, int salePrice, Integer couponPrice, LocalDate capturedOn) {

        static DailyPrice from(CapturedPrice price) {
            return new DailyPrice(
                    price.productId(),
                    price.salePrice(),
                    price.couponPrice(),
                    KoreanDate.of(price.capturedAt()));
        }
    }
}
