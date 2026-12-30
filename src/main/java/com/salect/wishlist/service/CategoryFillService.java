package com.salect.wishlist.service;

import com.salect.product.domain.Product;
import com.salect.product.service.ProductCandidate;
import com.salect.product.service.ProductService;
import com.salect.wishlist.domain.ProductCategory;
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
        Map<Long, Product> matchedProducts = findMatchedProducts(targets);
        CategoryGuesses guesses =
                categoryGuessFinder.find(
                        targets.stream()
                                .map(CategoryTarget::productId)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet()));
        return targets.stream()
                .map(
                        target ->
                                target.isCategoryMissing()
                                        ? guess(target, matchedProducts, guesses)
                                        : target.category())
                .toList();
    }

    private static ProductCategory guess(
            CategoryTarget target, Map<Long, Product> matchedProducts, CategoryGuesses guesses) {
        Product matched = matchedProducts.get(target.productId());
        return matched != null
                ? guesses.guess(matched)
                : guesses.guess(target.productId(), target.candidate());
    }

    /**
     * 잘린 이름에 맞는 상품. 전체 이름의 상품을 함께 담으면 잘린 이름은 그 상품이 아닌 다른 상품으로 담기므로(WishlistAddition#addScreen) 그런
     * 이름은 뺀다. 한 상품이 서로 다른 길이로 잘린 이름 여럿으로 오면, 담을 때는 하나만 그 상품이 되지만 여기서는 모두 그 상품의 분류를 쓴다.
     */
    private Map<Long, Product> findMatchedProducts(List<CategoryTarget> targets) {
        Set<Long> matchedIds =
                targets.stream()
                        .filter(target -> target.productId() != null)
                        .filter(target -> target.candidate().isTruncated())
                        .filter(target -> !isFullNameIncluded(target.candidate(), targets))
                        .map(CategoryTarget::productId)
                        .collect(Collectors.toSet());
        return productService.findAll(matchedIds).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
    }

    private static boolean isFullNameIncluded(
            ProductCandidate truncated, List<CategoryTarget> targets) {
        return targets.stream().anyMatch(target -> truncated.isCutFrom(target.candidate()));
    }
}
