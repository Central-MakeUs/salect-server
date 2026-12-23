package com.salect.product.service;

import com.salect.product.domain.Product;
import com.salect.product.repository.ProductRepository;
import java.time.Clock;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 캡처한 상품과 같은 공용 상품을 찾고, 없으면 만든다. */
@Service
@RequiredArgsConstructor
public class ProductService {

    private static final Comparator<ProductCandidate> LOCK_ORDER =
            Comparator.comparing(
                            ProductCandidate::brand,
                            Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(ProductCandidate::name);

    private final ProductRepository productRepository;
    private final Clock clock;

    /** candidates와 같은 순서로 상품을 돌려준다. */
    @Transactional
    public List<Product> findOrCreate(List<ProductCandidate> candidates) {
        // 여러 회원이 같은 상품들을 동시에 담아도 서로 기다리지 않도록 항상 같은 순서로 넣는다
        List<ProductCandidate> ordered = candidates.stream().distinct().sorted(LOCK_ORDER).toList();
        String[] names = ordered.stream().map(ProductCandidate::name).toArray(String[]::new);
        productRepository.insertAllIfAbsent(
                ordered.stream().map(ProductCandidate::brand).toArray(String[]::new),
                names,
                clock.instant());

        Map<ProductCandidate, Product> products =
                productRepository.findByNameIn(Arrays.asList(names)).stream()
                        .collect(
                                Collectors.toMap(
                                        product ->
                                                new ProductCandidate(
                                                        product.getBrand(), product.getName()),
                                        Function.identity()));
        return candidates.stream().map(products::get).toList();
    }
}
