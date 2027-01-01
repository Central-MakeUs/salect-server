package com.salect.product.service;

import com.salect.product.domain.PriceGroupKey;
import com.salect.product.domain.Product;
import com.salect.product.repository.ProductRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 캡처한 상품과 같은 공용 상품을 찾는다. 담을 때는 없으면 만들고 색이 잡히는 이름으로 바꾸며, 비교만 할 때는 아무것도 바꾸지 않는다. */
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductRegistry productRegistry;
    private final ProductRenamer productRenamer;
    private final TruncatedProductService truncatedProductService;

    /** 모든 이름을 상품의 새 이름으로 쓸 수 있을 때. */
    @Transactional
    public FoundProducts findOrCreate(List<ProductCandidate> candidates) {
        return findOrCreate(candidates, Set.copyOf(candidates));
    }

    /**
     * 상품은 candidates와 같은 순서로 돌려준다. renamable에 있는 이름만 상품의 새 이름으로 쓴다. 이름이 바뀔 상품은 새 이름으로 돌려주고, DB에는 커밋
     * 직전에 바꾼다.
     */
    @Transactional
    public FoundProducts findOrCreate(
            List<ProductCandidate> candidates, Set<ProductCandidate> renamable) {
        if (candidates.isEmpty()) {
            return new FoundProducts(List.of(), 0);
        }
        int createdCount =
                productRegistry.createAbsent(
                        candidates, renamable, ProductService::priceGroupKeyOf);
        SameProducts existing = productRegistry.findAll(candidates);
        List<Product> products = candidates.stream().map(existing::find).toList();
        Map<Product, ProductCandidate> newNames = existing.findNewNames(candidates, renamable);
        updatePriceGroupKeys(products, newNames);
        productRenamer.rename(newNames);
        return new FoundProducts(products, createdCount);
    }

    /** 상품을 만들거나 바꾸지 않고, 담았을 때와 같은 가격 기록을 찾을 값을 candidates와 같은 순서로 돌려준다. */
    @Transactional(readOnly = true)
    public List<PriceHistoryKey> findPriceHistoryKeys(
            List<ProductCandidate> candidates, Set<ProductCandidate> renamable) {
        Map<ProductCandidate, PriceHistoryKey> truncatedKeys =
                truncatedProductService.findPriceHistoryKeys(
                        candidates.stream().filter(ProductCandidate::isTruncated).toList());
        List<ProductCandidate> fullNames =
                candidates.stream().filter(candidate -> !candidate.isTruncated()).toList();
        SameProducts existing =
                fullNames.isEmpty()
                        ? new SameProducts(List.of())
                        : productRegistry.findAll(fullNames);
        Map<Product, ProductCandidate> newNames = existing.findNewNames(fullNames, renamable);
        return candidates.stream()
                .map(
                        candidate -> {
                            if (candidate.isTruncated()) {
                                return truncatedKeys.get(candidate);
                            }
                            Product product = existing.find(candidate);
                            return product == null
                                    ? new PriceHistoryKey(null, priceGroupKeyOf(candidate))
                                    : new PriceHistoryKey(
                                            product.getId(), priceGroupKeyToBe(product, newNames));
                        })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Product> findAll(Collection<Long> productIds) {
        return productIds.isEmpty() ? List.of() : productRepository.findAllById(productIds);
    }

    private void updatePriceGroupKeys(
            List<Product> products, Map<Product, ProductCandidate> newNames) {
        Map<Product, String> changed = new LinkedHashMap<>();
        products.stream()
                .distinct()
                .sorted(ProductCandidate.PRODUCT_LOCK_ORDER)
                .forEach(
                        product -> {
                            String key = priceGroupKeyToBe(product, newNames);
                            if (!Objects.equals(key, product.getPriceGroupKey())) {
                                changed.put(product, key);
                            }
                        });
        if (!changed.isEmpty()) {
            Set<Product> targets = changed.keySet();
            productRepository.updatePriceGroupKeys(
                    targets.stream().map(Product::getId).toArray(Long[]::new),
                    targets.stream().map(Product::getName).toArray(String[]::new),
                    targets.stream().map(Product::getPriceGroupKey).toArray(String[]::new),
                    changed.values().toArray(String[]::new));
        }
    }

    // 배포로 버전이 바뀌는 동안 이전 버전 서버가 넣은 상품은 키가 비어 있다. 이미 있는 키는 이름이 바뀔 때가 아니면 지금 규칙과 달라도
    // 두어, 다음에 규칙을 바꿔 배포할 때 이 버전이 새 규칙의 키를 되돌리지 않게 한다
    private static String priceGroupKeyToBe(
            Product product, Map<Product, ProductCandidate> newNames) {
        ProductCandidate newName = newNames.get(product);
        if (newName != null) {
            return priceGroupKeyOf(newName);
        }
        return product.getPriceGroupKey() != null
                ? product.getPriceGroupKey()
                : priceGroupKeyOf(ProductCandidate.of(product));
    }

    static String priceGroupKeyOf(ProductCandidate candidate) {
        return PriceGroupKey.of(candidate.brand(), candidate.name());
    }
}
