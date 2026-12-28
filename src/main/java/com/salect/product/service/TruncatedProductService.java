package com.salect.product.service;

import com.salect.product.domain.Product;
import com.salect.product.domain.TruncatedName;
import com.salect.product.repository.ProductMatch;
import com.salect.product.repository.ProductRepository;
import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 잘린 이름에 맞는 공용 상품을 찾는다.
 *
 * <p>맞는 상품이 여럿이라 이름이 "앞부분..."인 상품을 쓸 때, 그 상품들이 색만 다르면 묶음 키를 빌려 가격 기록을 함께 본다.
 */
@Service
@RequiredArgsConstructor
public class TruncatedProductService {

    private final ProductRepository productRepository;
    private final Clock clock;

    /**
     * 잘린 이름마다 쓸 상품을 찾고, "앞부분..." 상품의 묶음 키를 다시 정한다. 몇 개든 SQL 수는 같다. "앞부분..." 상품은 needCheck가 필요하다고 한
     * 것만 만든다.
     */
    @Transactional
    public Map<ProductCandidate, TruncatedProduct> findOrCreate(
            Collection<ProductCandidate> candidates, NeedCheck needCheck) {
        List<ProductCandidate> ordered =
                candidates.stream().distinct().sorted(ProductCandidate.LOCK_ORDER).toList();
        if (ordered.isEmpty()) {
            return Map.of();
        }
        Map<ProductCandidate, ProductMatch> matches = findMatches(ordered);
        create(
                ordered.stream()
                        .filter(
                                candidate ->
                                        needCheck.isNeeded(
                                                candidate,
                                                matches.get(candidate).getProductId() != null))
                        .toList(),
                matches);

        List<Product> products =
                productRepository.findByIdInOrNameIn(
                        matches.values().stream()
                                .map(ProductMatch::getProductId)
                                .filter(Objects::nonNull)
                                .distinct()
                                .toList(),
                        ordered.stream().map(ProductCandidate::name).distinct().toList());
        Map<Long, Product> byId =
                products.stream().collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<ProductCandidate, Product> byName =
                products.stream()
                        .collect(Collectors.toMap(ProductCandidate::of, Function.identity()));
        changePriceGroupKeys(
                ordered.stream().filter(byName::containsKey).toList(), byName, matches);
        return ordered.stream()
                .collect(
                        Collectors.toMap(
                                Function.identity(),
                                candidate ->
                                        new TruncatedProduct(
                                                byId.get(matches.get(candidate).getProductId()),
                                                byName.get(candidate))));
    }

    /** 상품을 만들거나 바꾸지 않고, 담았을 때와 같은 가격 기록을 찾을 값을 돌려준다. */
    @Transactional(readOnly = true)
    public Map<ProductCandidate, PriceHistoryKey> findPriceHistoryKeys(
            Collection<ProductCandidate> candidates) {
        List<ProductCandidate> distinct = candidates.stream().distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        Map<ProductCandidate, PriceHistoryKey> keys = new HashMap<>();
        findMatches(distinct)
                .forEach(
                        (candidate, match) ->
                                keys.put(
                                        candidate,
                                        new PriceHistoryKey(
                                                match.getProductId(), match.getPriceGroupKey())));
        return keys;
    }

    private Map<ProductCandidate, ProductMatch> findMatches(List<ProductCandidate> candidates) {
        List<ProductMatch> matches =
                productRepository.findMatches(
                        candidates.stream().map(ProductCandidate::brand).toArray(String[]::new),
                        candidates.stream()
                                .map(candidate -> TruncatedName.prefixOf(candidate.name()))
                                .toArray(String[]::new));
        Map<ProductCandidate, ProductMatch> matchesByCandidate = new HashMap<>();
        for (int i = 0; i < candidates.size(); i++) {
            matchesByCandidate.put(candidates.get(i), matches.get(i));
        }
        return matchesByCandidate;
    }

    private void create(
            List<ProductCandidate> needed, Map<ProductCandidate, ProductMatch> matches) {
        if (!needed.isEmpty()) {
            productRepository.insertAllIfAbsent(
                    needed.stream().map(ProductCandidate::brand).toArray(String[]::new),
                    needed.stream().map(ProductCandidate::name).toArray(String[]::new),
                    needed.stream()
                            .map(candidate -> matches.get(candidate).getPriceGroupKey())
                            .toArray(String[]::new),
                    clock.instant());
        }
    }

    private void changePriceGroupKeys(
            List<ProductCandidate> existing,
            Map<ProductCandidate, Product> products,
            Map<ProductCandidate, ProductMatch> matches) {
        Predicate<ProductCandidate> isChanged =
                candidate ->
                        !Objects.equals(
                                products.get(candidate).getPriceGroupKey(),
                                matches.get(candidate).getPriceGroupKey());
        List<ProductCandidate> changed = existing.stream().filter(isChanged).toList();
        if (!changed.isEmpty()) {
            productRepository.changePriceGroupKeys(
                    changed.stream()
                            .map(candidate -> products.get(candidate).getId())
                            .toArray(Long[]::new),
                    changed.stream()
                            .map(candidate -> matches.get(candidate).getPriceGroupKey())
                            .toArray(String[]::new));
        }
    }

    /** "앞부분..." 상품이 필요한지 정한다. isMatched는 맞는 상품이 하나뿐인지다. */
    @FunctionalInterface
    public interface NeedCheck {

        boolean isNeeded(ProductCandidate candidate, boolean isMatched);
    }
}
