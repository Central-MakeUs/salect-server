package com.salect.wishlist.service;

import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.RegisteredCategoryRules;
import com.salect.wishlist.repository.CapturedCategoryCount;
import com.salect.wishlist.repository.RegisteredCategoryRuleRepository;
import com.salect.wishlist.repository.WishlistItemRepository;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 분류를 채우는 데 필요한, 상품마다 앱이 가장 많이 읽은 분류와 운영진이 등록한 규칙을 한 번에 찾는다. */
@Component
@RequiredArgsConstructor
class CategoryGuessFinder {

    // 수가 같으면 분류 목록에서 앞인 것
    private static final Comparator<CapturedCategoryCount> MOST_CAPTURED_FIRST =
            Comparator.comparingLong(CapturedCategoryCount::count)
                    .reversed()
                    .thenComparing(CapturedCategoryCount::category);

    private final WishlistItemRepository wishlistItemRepository;
    private final RegisteredCategoryRuleRepository ruleRepository;

    CategoryGuesses find(Collection<Long> productIds) {
        Map<Long, ProductCategory> mostCaptured = new HashMap<>();
        wishlistItemRepository.countCapturedCategories(productIds).stream()
                .sorted(MOST_CAPTURED_FIRST)
                .forEach(count -> mostCaptured.putIfAbsent(count.productId(), count.category()));
        return new CategoryGuesses(
                mostCaptured, new RegisteredCategoryRules(ruleRepository.findAllByOrderById()));
    }
}
