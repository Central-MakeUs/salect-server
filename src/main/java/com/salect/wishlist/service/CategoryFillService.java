package com.salect.wishlist.service;

import com.salect.product.domain.Product;
import com.salect.product.service.ProductCandidate;
import com.salect.product.service.ProductService;
import com.salect.wishlist.domain.ProductCategory;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 상품을 담거나 바꾸지 않고, 새 회원이 한꺼번에 담았을 때와 같은 분류를 찾는다. 상품이 몇 개든 SQL 수는 같다. */
@Service
@RequiredArgsConstructor
public class CategoryFillService {

    private final ProductService productService;
    private final CategoryGuessFinder categoryGuessFinder;

    /** 앱이 읽은 분류는 그대로 두고 없는(ETC) 것만 채워 targets와 같은 순서로 돌려준다. */
    @Transactional(readOnly = true)
    public List<ProductCategory> fill(List<CategoryTarget> targets) {
        if (targets.stream().noneMatch(CategoryTarget::isCategoryMissing)) {
            return targets.stream().map(CategoryTarget::category).toList();
        }
        Set<Long> productIds =
                targets.stream()
                        .map(CategoryTarget::productId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        Map<Long, ProductCandidate> names = findNames(targets, productIds);
        CategoryGuesses guesses = categoryGuessFinder.find(productIds);
        return targets.stream()
                .map(
                        target ->
                                target.isCategoryMissing()
                                        ? guess(target, targets, names, guesses)
                                        : target.category())
                .toList();
    }

    /** 상품마다 담은 뒤의 이름. 담으면 이름이 바뀔 상품은 바뀐 이름이다. */
    private Map<Long, ProductCandidate> findNames(
            List<CategoryTarget> targets, Set<Long> productIds) {
        Map<Long, Product> products =
                productService.findAll(productIds).stream()
                        .collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, ProductCandidate> names = new HashMap<>();
        for (CategoryTarget target : targets) {
            Product product = products.get(target.productId());
            if (product != null && target.canRename() && target.candidate().renames(product)) {
                names.putIfAbsent(target.productId(), target.candidate());
            }
        }
        products.forEach((id, product) -> names.putIfAbsent(id, ProductCandidate.of(product)));
        return names;
    }

    /**
     * 이미 있는 상품이면 보낸 이름과 표기가 다를 수 있으므로 그 상품의 이름으로 찾는다. 전체 이름의 상품을 함께 담으면 잘린 이름은 그 상품이 아닌 다른 상품으로
     * 담기므로(WishlistAddition#addScreen) 보낸 이름으로 찾는다. 한 상품이 서로 다른 길이로 잘린 이름 여럿으로 오면, 담을 때는 하나만 그 상품이
     * 되지만 여기서는 모두 그 상품의 분류를 쓴다.
     */
    private static ProductCategory guess(
            CategoryTarget target,
            List<CategoryTarget> targets,
            Map<Long, ProductCandidate> names,
            CategoryGuesses guesses) {
        ProductCandidate name = names.get(target.productId());
        boolean isOtherProduct =
                target.candidate().isTruncated() && isFullNameIncluded(target.candidate(), targets);
        return guesses.guess(
                target.productId(), name == null || isOtherProduct ? target.candidate() : name);
    }

    private static boolean isFullNameIncluded(
            ProductCandidate truncated, List<CategoryTarget> targets) {
        return targets.stream().anyMatch(target -> truncated.isCutFrom(target.candidate()));
    }
}
