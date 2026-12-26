package com.salect.combination.service;

import com.salect.combination.domain.CartPrice;
import com.salect.combination.domain.Combination;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 회원이 고른 상품들의 예상 금액을 계산한다. 계산은 트랜잭션 밖에서 하고 결과를 저장하지 않는다. */
@Service
@RequiredArgsConstructor
public class CombinationPreviewService {

    private final CombinationInputReader inputReader;
    private final Clock clock;

    /** 같은 번호는 한 번으로 본다. 없는 상품과 남의 상품은 구분하지 않는다. */
    public CombinationPreviewResponse preview(Long userId, List<Long> wishlistItemIds) {
        Instant now = clock.instant();
        CombinationInput input = inputReader.read(userId, now);
        List<WishlistItemResponse> selected = select(input.items(), new HashSet<>(wishlistItemIds));
        CartPrice price =
                Combination.of(
                                CombinationInput.toCombinationItems(selected),
                                input.toCartDiscount())
                        .price();
        Integer budget = input.budget();
        return new CombinationPreviewResponse(
                now,
                budget,
                price.paymentAmount(),
                price.savedAmount(),
                budget == null ? null : budget - price.paymentAmount(),
                input.isCartCouponAvailable(),
                AppliedCartCouponResponse.from(price.coupon()),
                selected.stream().map(CombinationItemResponse::from).toList());
    }

    // 없는 상품을 빼고 계산하면 틀린 금액을 맞는 것처럼 보여 주게 된다
    private static List<WishlistItemResponse> select(
            List<WishlistItemResponse> items, Set<Long> ids) {
        List<WishlistItemResponse> selected =
                items.stream().filter(item -> ids.contains(item.id())).toList();
        if (selected.size() != ids.size()) {
            throw new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND);
        }
        return selected;
    }
}
