package com.salect.product.service;

import com.salect.product.domain.PriceGroupKey;
import com.salect.product.domain.Product;
import com.salect.product.repository.ProductRepository;
import java.time.Clock;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 캡처한 상품과 같은 공용 상품을 찾는다. 담을 때는 없으면 만들고, 비교만 할 때는 만들지 않는다. */
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final TruncatedProductService truncatedProductService;
    private final Clock clock;

    /** 상품은 candidates와 같은 순서로 돌려준다. */
    @Transactional
    public FoundProducts findOrCreate(List<ProductCandidate> candidates) {
        if (candidates.isEmpty()) {
            return new FoundProducts(List.of(), 0);
        }
        List<ProductCandidate> ordered =
                candidates.stream().distinct().sorted(ProductCandidate.LOCK_ORDER).toList();
        String[] names = ordered.stream().map(ProductCandidate::name).toArray(String[]::new);
        int createdCount =
                productRepository.insertAllIfAbsent(
                        ordered.stream().map(ProductCandidate::brand).toArray(String[]::new),
                        names,
                        ordered.stream()
                                .map(ProductService::priceGroupKeyOf)
                                .toArray(String[]::new),
                        clock.instant());

        Map<ProductCandidate, Product> products = findExisting(Arrays.asList(names));
        fillPriceGroupKeys(ordered, products);
        return new FoundProducts(candidates.stream().map(products::get).toList(), createdCount);
    }

    /** 상품을 만들거나 바꾸지 않고, 담았을 때와 같은 가격 기록을 찾을 값을 candidates와 같은 순서로 돌려준다. */
    @Transactional(readOnly = true)
    public List<PriceHistoryKey> findPriceHistoryKeys(List<ProductCandidate> candidates) {
        Map<ProductCandidate, PriceHistoryKey> truncatedKeys =
                truncatedProductService.findPriceHistoryKeys(
                        candidates.stream().filter(ProductCandidate::isTruncated).toList());
        List<String> fullNames =
                candidates.stream()
                        .filter(candidate -> !candidate.isTruncated())
                        .map(ProductCandidate::name)
                        .distinct()
                        .toList();
        Map<ProductCandidate, Product> products =
                fullNames.isEmpty() ? Map.of() : findExisting(fullNames);
        return candidates.stream()
                .map(
                        candidate -> {
                            if (candidate.isTruncated()) {
                                return truncatedKeys.get(candidate);
                            }
                            Product product = products.get(candidate);
                            return new PriceHistoryKey(
                                    product == null ? null : product.getId(),
                                    priceGroupKeyOf(candidate));
                        })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Product> findAll(Collection<Long> productIds) {
        return productIds.isEmpty() ? List.of() : productRepository.findAllById(productIds);
    }

    /** 이름이 같고 브랜드가 다른 상품도 들어 있다. */
    private Map<ProductCandidate, Product> findExisting(List<String> names) {
        return productRepository.findByNameIn(names).stream()
                .collect(Collectors.toMap(ProductCandidate::of, Function.identity()));
    }

    // 배포로 버전이 바뀌는 동안 이전 버전 서버가 넣은 상품은 키가 비어 있다. 이미 있는 키는 지금 규칙과 달라도 두어,
    // 다음에 규칙을 바꿔 배포할 때 이 버전이 새 규칙의 키를 되돌리지 않게 한다
    private void fillPriceGroupKeys(
            List<ProductCandidate> ordered, Map<ProductCandidate, Product> products) {
        List<ProductCandidate> empty =
                ordered.stream()
                        .filter(candidate -> products.get(candidate).getPriceGroupKey() == null)
                        .filter(candidate -> priceGroupKeyOf(candidate) != null)
                        .toList();
        if (!empty.isEmpty()) {
            productRepository.fillPriceGroupKeys(
                    empty.stream()
                            .map(candidate -> products.get(candidate).getId())
                            .toArray(Long[]::new),
                    empty.stream().map(ProductService::priceGroupKeyOf).toArray(String[]::new));
        }
    }

    private static String priceGroupKeyOf(ProductCandidate candidate) {
        return PriceGroupKey.of(candidate.brand(), candidate.name());
    }
}
