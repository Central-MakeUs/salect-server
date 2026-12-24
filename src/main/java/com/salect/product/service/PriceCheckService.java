package com.salect.product.service;

import com.salect.product.domain.PriceOutlier;
import com.salect.product.repository.PriceRecordRepository;
import java.time.Clock;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 공용 가격 기록에 넣기 전에, 판매가가 보통 가격과 크게 다른지 확인한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PriceCheckService {

    private final PriceRecordRepository priceRecordRepository;
    private final Clock clock;

    /** prices와 같은 순서로 돌려준다. 몇 개든 조회는 한 번이다. */
    public List<PriceCheck> checkAll(List<ProductPrice> prices) {
        List<Integer> usualPrices =
                priceRecordRepository.findUsualPrices(
                        prices.stream().map(ProductPrice::productId).toArray(Long[]::new),
                        PriceHistoryService.firstDay(clock));
        return IntStream.range(0, prices.size())
                .mapToObj(i -> check(prices.get(i).salePrice(), usualPrices.get(i)))
                .toList();
    }

    private static PriceCheck check(int salePrice, Integer usualPrice) {
        boolean isOutlier = usualPrice != null && PriceOutlier.isOutlier(salePrice, usualPrice);
        return new PriceCheck(usualPrice, isOutlier);
    }
}
