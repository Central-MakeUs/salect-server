package com.salect.wishlist.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.domain.Product;
import com.salect.product.service.ProductCandidate;
import com.salect.wishlist.domain.WishlistItem;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** 요청 하나를 담는 동안의 회원 위시리스트. 캡처한 상품이 이미 담긴 어느 상품일 수 있는지 찾는다. */
class WishlistItems {

    private static final int MAX_ITEMS = 500;

    private final List<WishlistItem> items;

    WishlistItems(List<WishlistItem> items) {
        this.items = new ArrayList<>(items);
    }

    /** 전체 이름의 상품은 하나만 담긴다. 잘린 이름으로 담아 이 상품으로 이어진 것도 포함한다. */
    Optional<WishlistItem> findByProduct(Product product) {
        return items.stream()
                .filter(item -> item.getProduct().getId().equals(product.getId()))
                .findFirst();
    }

    /** 이 전체 이름에서 잘린 것일 수 있는, 아직 이어지지 않은 상품들. */
    List<WishlistItem> findUnlinked(Product product) {
        return items.stream()
                .filter(WishlistItem::isUnlinked)
                .filter(item -> truncatedCandidateOf(item).isCutFrom(product))
                .toList();
    }

    /** 이 잘린 이름과 같은 상품에서 잘린 것일 수 있는, 아직 이어지지 않은 상품들. */
    List<WishlistItem> findUnlinkedSimilar(ProductCandidate truncated) {
        return items.stream()
                .filter(WishlistItem::isUnlinked)
                .filter(item -> truncatedCandidateOf(item).isSimilar(truncated))
                .toList();
    }

    /** 이 잘린 이름으로 보일 수 있는 상품들. 다시 담아도 같은 상품끼리 짝짓도록 담은 순서로 돌려준다. */
    List<WishlistItem> findAllShownAs(ProductCandidate truncated) {
        return items.stream()
                .filter(
                        item ->
                                (item.getTruncatedName() != null
                                                && truncated.isSameAs(truncatedCandidateOf(item)))
                                        || truncated.isCutFrom(item.getProduct()))
                .sorted(Comparator.comparing(WishlistItem::getId))
                .toList();
    }

    void checkNotFull() {
        if (items.size() >= MAX_ITEMS) {
            throw new BusinessException(ErrorCode.WISHLIST_LIMIT_EXCEEDED);
        }
    }

    void add(WishlistItem item) {
        items.add(item);
    }

    /** 전체 이름으로 담은 상품이면 이름이 null이다. */
    private static ProductCandidate truncatedCandidateOf(WishlistItem item) {
        return new ProductCandidate(item.getProduct().getBrand(), item.getTruncatedName());
    }
}
