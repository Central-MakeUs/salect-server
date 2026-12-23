package com.salect.wishlist.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.domain.Product;
import com.salect.product.service.CapturedPrice;
import com.salect.product.service.CurrentPrice;
import com.salect.product.service.PriceComparison;
import com.salect.product.service.PriceHistoryService;
import com.salect.product.service.PriceRecordService;
import com.salect.product.service.ProductCandidate;
import com.salect.product.service.ProductService;
import com.salect.user.repository.UserRepository;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import com.salect.wishlist.repository.WishlistItemRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원의 위시리스트를 담고, 보여 주고, 고치고, 지운다.
 *
 * <p>쓰기는 모두 회원 행부터 잠가 같은 회원의 담기·수정·삭제·탈퇴를 차례로 처리한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WishlistService {

    private static final int MAX_ITEMS = 500;
    private static final int MAX_DELETE_COUNT = 500;

    private final UserRepository userRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final ProductService productService;
    private final PriceRecordService priceRecordService;
    private final PriceHistoryService priceHistoryService;
    private final Clock clock;

    /** 하나라도 담을 수 없으면 전부 되돌린다. */
    @Transactional
    public WishlistAddResponse add(Long userId, WishlistAddRequest request) {
        // 탈퇴한 뒤에도 Access Token은 만료될 때까지 통과한다
        userRepository
                .findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        List<Capture> captures = toCaptures(request.items());
        recordPrices(captures);

        Map<Long, WishlistItem> itemsByProduct =
                wishlistItemRepository.findAllByUser(userId).stream()
                        .collect(
                                Collectors.toMap(
                                        item -> item.getProduct().getId(), Function.identity()));
        List<AddedItem> added = new ArrayList<>();
        for (Capture capture : captures) {
            WishlistItem existing = itemsByProduct.get(capture.product().getId());
            if (existing != null) {
                added.add(recapture(existing, capture));
                continue;
            }
            if (itemsByProduct.size() >= MAX_ITEMS) {
                throw new BusinessException(ErrorCode.WISHLIST_LIMIT_EXCEEDED);
            }
            WishlistItem newItem = wishlistItemRepository.save(capture.toItem(userId));
            itemsByProduct.put(capture.product().getId(), newItem);
            added.add(AddedItem.of(WishlistAddStatus.ADDED, null, newItem));
        }
        return new WishlistAddResponse(toResults(added));
    }

    public WishlistResponse getItems(Long userId) {
        return new WishlistResponse(toResponses(wishlistItemRepository.findAllByUser(userId)));
    }

    /** 보낸 값만 바꾼다. 없는 상품과 남의 상품은 구분하지 않는다. */
    @Transactional
    public WishlistItemResponse update(Long userId, Long itemId, WishlistUpdateRequest request) {
        WishlistItem item =
                userRepository
                        .findByIdForUpdate(userId)
                        .flatMap(user -> wishlistItemRepository.findOwned(itemId, userId))
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
        if (request.name() != null) {
            item.rename(request.name());
        }
        if (request.salePrice() != null) {
            item.changeSalePrice(request.salePrice(), clock.instant());
        }
        if (request.optionText() != null) {
            item.changeOptionText(request.optionText());
        }
        if (request.isMustBuy() != null) {
            item.changeMustBuy(request.isMustBuy());
        }
        return toResponses(List.of(item)).getFirst();
    }

    /** 없는 상품과 남의 상품은 조용히 건너뛴다. */
    @Transactional
    public void delete(Long userId, List<Long> itemIds) {
        if (itemIds.size() > MAX_DELETE_COUNT) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
        userRepository.findByIdForUpdate(userId);
        wishlistItemRepository.deleteOwned(userId, itemIds);
    }

    /** 탈퇴하는 회원의 위시리스트를 모두 지운다. */
    @Transactional
    public void deleteAll(Long userId) {
        wishlistItemRepository.deleteByUser(userId);
    }

    private List<Capture> toCaptures(List<WishlistAddItemRequest> requests) {
        Instant now = clock.instant();
        List<Product> products =
                productService
                        .findOrCreate(
                                requests.stream()
                                        .map(
                                                request ->
                                                        new ProductCandidate(
                                                                request.brand(), request.name()))
                                        .toList())
                        .products();
        return IntStream.range(0, requests.size())
                .mapToObj(i -> Capture.of(products.get(i), requests.get(i), now))
                .toList();
    }

    // 회원이 직접 입력한 값은 확인된 가격이 아니라서 모두가 쓰는 기록에 남기지 않는다
    private void recordPrices(List<Capture> captures) {
        priceRecordService.record(
                captures.stream()
                        .filter(capture -> !capture.isManualInput())
                        .map(
                                capture ->
                                        new CapturedPrice(
                                                capture.product().getId(),
                                                capture.salePrice(),
                                                capture.couponPrice(),
                                                capture.capturedAt()))
                        .toList());
    }

    private static AddedItem recapture(WishlistItem item, Capture capture) {
        int before = item.getSalePrice();
        item.recapture(
                capture.category(),
                capture.subCategory(),
                capture.salePrice(),
                capture.couponPrice(),
                capture.capturedAt());
        Integer previousSalePrice = item.getSalePrice() == before ? null : before;
        return AddedItem.of(WishlistAddStatus.ALREADY_IN, previousSalePrice, item);
    }

    private List<WishlistAddResult> toResults(List<AddedItem> added) {
        List<PriceComparison> comparisons =
                priceHistoryService.compareAll(
                        added.stream().map(AddedItem::currentPrice).toList());
        return IntStream.range(0, added.size())
                .mapToObj(i -> added.get(i).toResult(comparisons.get(i)))
                .toList();
    }

    private List<WishlistItemResponse> toResponses(List<WishlistItem> items) {
        List<PriceComparison> comparisons =
                priceHistoryService.compareAll(
                        items.stream().map(WishlistService::currentPriceOf).toList());
        return IntStream.range(0, items.size())
                .mapToObj(
                        i ->
                                WishlistItemResponse.from(items.get(i))
                                        .withPriceComparison(comparisons.get(i)))
                .toList();
    }

    private static CurrentPrice currentPriceOf(WishlistItem item) {
        return new CurrentPrice(item.getProduct().getId(), item.getSalePrice(), item.getPricedAt());
    }

    /** 담은 직후의 상품. 같은 상품이 한 요청에 또 있으면 값이 다시 바뀌므로 그때의 값을 따로 남긴다. */
    private record AddedItem(
            WishlistAddStatus status,
            Integer previousSalePrice,
            CurrentPrice currentPrice,
            WishlistItemResponse item) {

        static AddedItem of(
                WishlistAddStatus status, Integer previousSalePrice, WishlistItem item) {
            return new AddedItem(
                    status,
                    previousSalePrice,
                    currentPriceOf(item),
                    WishlistItemResponse.from(item));
        }

        WishlistAddResult toResult(PriceComparison comparison) {
            return new WishlistAddResult(
                    status, previousSalePrice, item.withPriceComparison(comparison));
        }
    }

    /** 담을 상품과 캡처한 분류·가격. */
    private record Capture(
            Product product,
            ProductCategory category,
            String subCategory,
            int salePrice,
            Integer couponPrice,
            Instant capturedAt,
            boolean isManualInput) {

        // 기기 시계가 빨라 미래 시각이 오면, 그 시각이 될 때까지 새 가격을 반영하지 못하므로 지금으로 본다
        static Capture of(Product product, WishlistAddItemRequest request, Instant now) {
            return new Capture(
                    product,
                    request.category(),
                    request.subCategory(),
                    request.salePrice(),
                    request.couponPrice(),
                    request.capturedAt().isAfter(now) ? now : request.capturedAt(),
                    request.isManualInput());
        }

        WishlistItem toItem(Long userId) {
            return new WishlistItem(
                    userId, product, category, subCategory, salePrice, couponPrice, capturedAt);
        }
    }
}
