package com.salect.product.service;

import com.salect.product.domain.Product;
import com.salect.product.repository.ProductRepository;
import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 캡처한 상품과 같은 공용 상품을 읽고, 없는 것을 넣는다. 공백과 _만 다른 이름은 같은 상품이다. */
@Component
@RequiredArgsConstructor
class ProductRegistry {

    private final ProductRepository productRepository;
    private final Clock clock;

    SameProducts findAll(Collection<ProductCandidate> candidates) {
        return new SameProducts(findAllWithIds(List.of(), candidates));
    }

    /** 번호로 찾은 상품도 함께 돌려준다. */
    List<Product> findAllWithIds(Collection<Long> ids, Collection<ProductCandidate> candidates) {
        return productRepository.findAllByIdOrSpacelessName(
                ids.toArray(Long[]::new),
                candidates.stream().map(ProductCandidate::brand).toArray(String[]::new),
                candidates.stream().map(ProductCandidate::name).toArray(String[]::new));
    }

    /** 같은 상품이 여럿이면 preferred에 있으면서 색이 잡히는 표기 중, 없으면 전체에서 먼저 온 것으로 하나만 넣는다. 새로 넣은 수를 돌려준다. */
    int createAbsent(
            Collection<ProductCandidate> candidates,
            Set<ProductCandidate> preferred,
            Function<ProductCandidate, String> priceGroupKey) {
        Map<ProductIdentity, ProductCandidate> first = new LinkedHashMap<>();
        candidates.forEach(
                candidate ->
                        first.merge(
                                candidate.identity(),
                                candidate,
                                (earlier, later) ->
                                        !isColored(earlier, preferred)
                                                        && isColored(later, preferred)
                                                ? later
                                                : earlier));
        List<ProductCandidate> ordered =
                first.values().stream().sorted(ProductCandidate.LOCK_ORDER).toList();
        return productRepository.insertAllIfAbsent(
                ordered.stream().map(ProductCandidate::brand).toArray(String[]::new),
                ordered.stream().map(ProductCandidate::name).toArray(String[]::new),
                ordered.stream().map(priceGroupKey).toArray(String[]::new),
                clock.instant());
    }

    private static boolean isColored(ProductCandidate candidate, Set<ProductCandidate> preferred) {
        return preferred.contains(candidate) && candidate.hasColor();
    }
}
