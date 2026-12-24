package com.salect.product.service;

import com.salect.global.util.KoreanDate;
import com.salect.product.domain.PriceSource;
import com.salect.product.repository.PriceRecordRepository;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 캡처한 가격을 누구의 것인지 알 수 없는 공용 가격 기록으로 남긴다. */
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

    /** 한국 날짜로 같은 날 같은 가격은 한 건만 남긴다. */
    @Transactional
    public void record(List<CapturedPrice> prices) {
        insert(prices, PriceSource.USER_CAPTURE);
    }

    /** 회원이 맞다고 확인한 가격을 남긴다. 바로 남긴 캡처와는 출처로만 구분한다. */
    @Transactional
    public void recordConfirmed(CapturedPrice price) {
        insert(List.of(price), PriceSource.USER_CONFIRMED);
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
