package com.salect.product.service;

import com.salect.product.domain.Product;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** DB에서 읽은 상품들 중 어느 것이 캡처한 상품과 같은지 정한다. */
final class SameProducts {

    private final Map<ProductIdentity, List<Product>> products;

    SameProducts(Collection<Product> products) {
        this.products =
                products.stream()
                        .collect(
                                Collectors.groupingBy(
                                        product -> ProductCandidate.of(product).identity()));
    }

    /** 같은 상품이 이미 여럿이면 이름이 똑같은 것, 없으면 먼저 만들어진 것이다. 하나도 없으면 null이다. */
    Product find(ProductCandidate candidate) {
        List<Product> same = products.getOrDefault(candidate.identity(), List.of());
        return same.stream()
                .filter(product -> product.getName().equals(candidate.name()))
                .findFirst()
                .orElseGet(
                        () -> same.stream().min(Comparator.comparing(Product::getId)).orElse(null));
    }

    /** 이 상품들을 담으면 이름이 바뀌는 상품과 새 이름. renamable에 있는 이름만 쓰고, 쓸 수 있는 이름이 여럿이면 먼저 온 것이다. */
    Map<Product, ProductCandidate> findNewNames(
            Collection<ProductCandidate> candidates, Set<ProductCandidate> renamable) {
        Map<Product, ProductCandidate> newNames = new LinkedHashMap<>();
        for (ProductCandidate candidate : candidates) {
            Product product = find(candidate);
            if (product != null && renamable.contains(candidate) && candidate.renames(product)) {
                newNames.putIfAbsent(product, candidate);
            }
        }
        return newNames;
    }
}
