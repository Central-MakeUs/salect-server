package com.salect.combination.domain;

import lombok.RequiredArgsConstructor;

/**
 * 예산에 드는 장바구니 중 가장 좋은 것의 기준. 상품이 많은 쪽, 많이 아낀 쪽(등급 할인 + 주문 쿠폰 할인), 결제 금액이 작은 쪽 순으로 보고, 모두 같으면 먼저 본
 * 것을 남긴다.
 */
@RequiredArgsConstructor
final class BestCart {

    private final CartDiscount discount;
    private final long budget;

    private int itemCount;
    private long saved;
    private long payment;

    /** 지금까지 본 것보다 좋으면 기준을 바꾸고 true를 준다. 빈 장바구니와 예산을 넘는 장바구니는 받지 않는다. */
    boolean offer(CartTotals cart) {
        if (cart.itemCount() == 0 || !canBeat(cart.itemCount())) {
            return false;
        }
        long couponDiscount = discount.discountAmount(cart);
        long newSaved = cart.gradeDiscountAmount() + couponDiscount;
        long newPayment = cart.unitPriceTotal() - couponDiscount;
        boolean isBetter =
                cart.itemCount() > itemCount
                        || newSaved > saved
                        || newSaved == saved && newPayment < payment;
        if (newPayment > budget || !isBetter) {
            return false;
        }
        itemCount = cart.itemCount();
        saved = newSaved;
        payment = newPayment;
        return true;
    }

    /** 이만큼 담아 지금까지 본 것과 같거나 더 좋을 수 있는지. */
    boolean canBeat(int newItemCount) {
        return newItemCount >= itemCount;
    }
}
