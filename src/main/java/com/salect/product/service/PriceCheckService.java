package com.salect.product.service;

import com.salect.product.repository.PriceRecordRepository;
import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
        UsualPrices usualPrices =
                findUsualPrices(prices.stream().map(ProductPrice::productId).toList());
        return prices.stream()
                .map(price -> usualPrices.check(price.productId(), price.salePrice()))
                .toList();
    }

    /** 몇 개든 조회는 한 번이다. */
    public UsualPrices findUsualPrices(Collection<Long> productIds) {
        List<Long> ids = productIds.stream().distinct().toList();
        List<Integer> usualPrices =
                priceRecordRepository.findUsualPrices(
                        ids.toArray(Long[]::new), PriceHistoryService.firstDay(clock));
        Map<Long, Integer> usualPriceByProduct = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            usualPriceByProduct.put(ids.get(i), usualPrices.get(i));
        }
        return new UsualPrices(usualPriceByProduct);
    }
}
