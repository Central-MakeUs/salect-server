package com.salect.wishlist.service;

import com.salect.product.domain.MisreadWords;
import com.salect.product.service.PriceCheck;
import com.salect.product.service.ProductCandidate;
import com.salect.wishlist.domain.CapturePairing;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * 담으려고 캡처한 상품과 그 분류·가격. candidate의 이름은 잘못 읽힌 단어를 고친 것이고, misreadName은 고치기 전 이름이다(고치지 않았으면 null).
 * isTrusted는 캡처한 가격을 찍은 날의 가격으로 믿고 공용 기록에 넣어도 되는지고, isColorGuessed면 candidate로 상품의 이름을 바꾸지 않는다.
 */
record Capture(
        ProductCandidate candidate,
        String misreadName,
        ProductCategory category,
        String subCategory,
        int salePrice,
        Integer couponPrice,
        Instant capturedAt,
        boolean isManualInput,
        boolean isTrusted,
        boolean isColorGuessed) {

    /** 찍은 지 이보다 오래된 캡처의 가격은 지금 가격으로 보지 않아 공용 기록에 넣지 않는다. */
    private static final Duration MAX_RECORDABLE_AGE = Duration.ofDays(7);

    // 찍은 날짜를 모르면 지금 찍은 것으로 본다. 기기 시계가 빨라 미래 시각이 와도, 그 시각이 될 때까지 새 가격을 반영하지 못하므로 지금으로 본다.
    // 다시 보낸 캡처를 저장된 시각과 비교해 알아보도록 DB가 저장하는 마이크로초까지만 쓴다.
    // 잘린 이름은 어느 상품의 가격인지 확실하지 않아 상품을 찾았어도 기록하지 않는다
    static Capture of(WishlistAddItemRequest request, Instant now) {
        String name = MisreadWords.correct(request.name());
        ProductCandidate candidate = new ProductCandidate(request.brand(), name);
        boolean isDateUnknown = request.capturedAt() == null;
        Instant capturedAt =
                isDateUnknown || request.capturedAt().isAfter(now) ? now : request.capturedAt();
        boolean isTooOld = capturedAt.isBefore(now.minus(MAX_RECORDABLE_AGE));
        return new Capture(
                candidate,
                name.equals(request.name()) ? null : request.name(),
                request.category(),
                request.subCategory(),
                request.salePrice(),
                request.couponPrice(),
                capturedAt.truncatedTo(ChronoUnit.MICROS),
                request.isManualInput(),
                !isDateUnknown && !isTooOld && !request.isEdited() && !candidate.isTruncated(),
                request.isColorGuessed());
    }

    boolean isTruncated() {
        return candidate.isTruncated();
    }

    boolean isPriceOf(WishlistItem item) {
        return item.isPricedBy(salePrice, couponPrice, capturedAt);
    }

    /** 이 회원이 이미 보낸 캡처인지. 그 뒤에 다른 회원의 가격을 따라갔어도 알아본다. */
    boolean isResentFor(WishlistItem item) {
        return item.isSeenBy(salePrice, couponPrice, capturedAt);
    }

    boolean isPriceCheckNeeded(PriceCheck check) {
        return check.isOutlier() && !isManualInput;
    }

    /** 회원의 확인 없이 바로 기록하는 가격인지. */
    boolean isRecordable(PriceCheck check) {
        return isTrusted && !isManualInput && !isPriceCheckNeeded(check);
    }

    CapturePairing.Price price() {
        return new CapturePairing.Price(salePrice, couponPrice);
    }

    Capture withCouponPrice(Integer couponPrice) {
        return new Capture(
                candidate,
                misreadName,
                category,
                subCategory,
                salePrice,
                couponPrice,
                capturedAt,
                isManualInput,
                isTrusted,
                isColorGuessed);
    }
}
