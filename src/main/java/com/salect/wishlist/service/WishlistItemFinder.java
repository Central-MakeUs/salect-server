package com.salect.wishlist.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.domain.LatestPrice;
import com.salect.product.service.LatestPriceService;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.repository.WishlistItemRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 회원의 위시리스트 상품을 읽고, 다른 회원이나 운영진이 더 나중에 본 가격이 있으면 그 가격으로 맞춘다. 화면마다 가격이 다르지 않도록 위시리스트는 항상 이 클래스로 읽는다.
 *
 * <p>상품 엔티티를 바꾸지만 조회(readOnly) 트랜잭션에서는 DB에 저장되지 않고 계산에만 쓰인다. 쓰기 트랜잭션에서는 저장되므로, 같은 회원의 다른 변경을 덮지 않게
 * 회원 행을 잠근 뒤에 불러야 한다.
 */
@Component
@RequiredArgsConstructor
class WishlistItemFinder {

    private final WishlistItemRepository wishlistItemRepository;
    private final LatestPriceService latestPriceService;

    /** 고정 상품 먼저, 그다음 최근에 담은 순. */
    List<WishlistItem> findAll(Long userId) {
        return follow(wishlistItemRepository.findAllByUser(userId));
    }

    /** 없는 상품과 남의 상품은 구분하지 않는다. */
    WishlistItem findOwned(Long userId, Long itemId) {
        return wishlistItemRepository
                .findOwned(itemId, userId)
                .map(item -> follow(List.of(item)).getFirst())
                .orElseThrow(() -> new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
    }

    private List<WishlistItem> follow(List<WishlistItem> items) {
        Map<Long, LatestPrice> latestPrices =
                latestPriceService.findAll(
                        items.stream()
                                .map(item -> item.getProduct().getId())
                                .collect(Collectors.toSet()));
        for (WishlistItem item : items) {
            item.follow(latestPrices.get(item.getProduct().getId()));
        }
        return items;
    }
}
