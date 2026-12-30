package com.salect.product.service;

import com.salect.global.util.KoreanDate;
import com.salect.product.domain.LatestPrice;
import com.salect.product.repository.LatestPriceRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 상품마다 가장 최근에 본 판매가를 남기고 찾는다. */
@Service
@RequiredArgsConstructor
public class LatestPriceService {

    private final LatestPriceRepository latestPriceRepository;

    /** 아직 본 가격이 없는 상품은 빠진다. 몇 개든 조회는 한 번이다. */
    @Transactional(readOnly = true)
    public Map<Long, LatestPrice> findAll(Collection<Long> productIds) {
        return productIds.isEmpty()
                ? Map.of()
                : latestPriceRepository.findAllByProducts(productIds).stream()
                        .collect(Collectors.toMap(LatestPrice::getProductId, Function.identity()));
    }

    /**
     * 저장된 가격보다 먼저 본 가격은 건너뛴다. 같은 상품이 여럿이면 가장 나중에 본 것 하나만 쓰고, 시각도 같으면 앞의 것을 쓴다.
     *
     * <p>교착을 막기 위해 가격 기록(price_records)을 모두 넣은 다음에 부른다.
     */
    @Transactional
    void update(List<ObservedPrice> prices) {
        // 여러 요청이 같은 상품들을 동시에 바꿔도 서로 기다리지 않도록 항상 상품 번호 순서로 잠근다
        Map<Long, ObservedPrice> latest = new TreeMap<>();
        for (ObservedPrice price : prices) {
            latest.merge(
                    price.productId(),
                    price,
                    (first, second) ->
                            second.pricedAt().isAfter(first.pricedAt()) ? second : first);
        }
        if (latest.isEmpty()) {
            return;
        }
        latestPriceRepository.upsertAll(
                latest.keySet().toArray(Long[]::new),
                latest.values().stream().map(ObservedPrice::salePrice).toArray(Integer[]::new),
                latest.values().stream().map(ObservedPrice::pricedAt).toArray(Instant[]::new));
    }

    /**
     * 운영진이 새로 등록한 가격(added)과 고친 가격(corrected)을 반영한다. 고치기 전 가격을 이미 따라간 회원도 고친 가격으로 바뀌도록, 그 가격을 본 시각은
     * 그대로 두고 판매가만 바꾼다. 고치기 전 가격이 이미 다른 가격으로 바뀌었으면 관측일 0시(한국)에 본 가격으로 견준다.
     */
    @Transactional
    void updateByAdmin(List<ObservedPrice> added, List<CorrectedPrice> corrected) {
        // 고칠 상품도 여기서 함께 번호 순서로 잠근다. 따로 잠그면 담기와 서로 기다릴 수 있다
        update(
                Stream.concat(
                                added.stream(),
                                corrected.stream()
                                        .map(
                                                price ->
                                                        new ObservedPrice(
                                                                price.productId(),
                                                                price.salePrice(),
                                                                KoreanDate.startOf(
                                                                        price.observedOn()))))
                        .toList());
        if (!corrected.isEmpty()) {
            latestPriceRepository.correctAll(
                    corrected.stream().map(CorrectedPrice::productId).toArray(Long[]::new),
                    corrected.stream()
                            .map(CorrectedPrice::previousSalePrice)
                            .toArray(Integer[]::new),
                    corrected.stream().map(CorrectedPrice::salePrice).toArray(Integer[]::new),
                    corrected.stream().map(CorrectedPrice::observedOn).toArray(LocalDate[]::new));
        }
    }
}
