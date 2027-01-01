package com.salect.wishlist.service;

import com.salect.pricing.domain.UnitPricing;
import com.salect.product.domain.LatestPrice;
import com.salect.product.domain.Product;
import com.salect.product.service.PriceCheck;
import com.salect.product.service.TruncatedProduct;
import com.salect.user.domain.User;
import com.salect.wishlist.domain.CapturePairing;
import com.salect.wishlist.domain.CapturePairing.Pair;
import com.salect.wishlist.domain.CapturePairing.Price;
import com.salect.wishlist.domain.CapturePairing.Saved;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.repository.WishlistItemRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * 요청 하나의 캡처를 회원의 위시리스트에 반영한다.
 *
 * <p>잘린 이름이 어느 상품인지 더 잘 알 수 있도록, 전체 이름을 먼저 담고 잘린 이름은 먼저 찍은 화면부터 담는다.
 */
@RequiredArgsConstructor
class WishlistAddition {

    private final User user;
    private final WishlistItems items;
    private final CapturedProducts products;
    private final UnitPricing unitPricing;
    private final WishlistItemRepository wishlistItemRepository;
    private final Instant now;
    private final Set<WishlistItem> newItems = new HashSet<>();

    /** captures와 같은 순서로 돌려준다. */
    List<AddedItem> addAll(List<Capture> captures, List<Screen> screens) {
        AddedItem[] added = new AddedItem[captures.size()];
        for (int i = 0; i < added.length; i++) {
            if (!captures.get(i).isTruncated()) {
                added[i] = addFullName(captures.get(i));
            }
        }
        for (Screen screen : addKnownScreens(screens, captures, added)) {
            addScreen(screen, captures, pair(screen, captures), added);
        }
        return followLatest(Arrays.asList(added));
    }

    /**
     * 담은 상품을 다음에 조회할 때와 같은 가격으로 맞춘다. 잘린 이름은 캡처한 가격으로 짝지어야 하므로 모두 담은 뒤에 한다. 같은 상품이 한 요청에 또 있어 이미 가격이
     * 바뀐 앞의 결과는 그대로 둔다.
     */
    private List<AddedItem> followLatest(List<AddedItem> added) {
        Set<AddedItem> kept =
                added.stream().filter(AddedItem::isPriceKept).collect(Collectors.toSet());
        Set<WishlistItem> followed =
                added.stream()
                        .map(AddedItem::savedItem)
                        .distinct()
                        .filter(item -> item.follow(products.latestPrice(item.getProduct())))
                        .collect(Collectors.toSet());
        return added.stream()
                .map(
                        item ->
                                kept.contains(item) && followed.contains(item.savedItem())
                                        ? toAdded(
                                                item.status(),
                                                item.salePriceBefore(),
                                                item.savedItem(),
                                                item.capture())
                                        : item)
                .toList();
    }

    /**
     * 어느 상품인지 알 수 있는 화면부터 담고, 끝까지 모르는 화면을 돌려준다. 다른 화면을 담으면 남은 상품이 줄어 알게 될 수 있다. 모르는 채로 먼저 끝내면 같은
     * 요청을 다시 보냈을 때 결과가 달라지므로, 더 바뀌는 것이 없을 때까지 다시 짝짓는다.
     */
    private List<Screen> addKnownScreens(
            List<Screen> screens, List<Capture> captures, AddedItem[] added) {
        List<Screen> unknown = screens;
        boolean isChanged = true;
        while (isChanged) {
            isChanged = false;
            List<Screen> stillUnknown = new ArrayList<>();
            for (Screen screen : unknown) {
                List<Pair> pairs = pair(screen, captures);
                if (pairs.stream().anyMatch(pair -> pair.kind() == CapturePairing.Kind.UNKNOWN)) {
                    stillUnknown.add(screen);
                    isChanged |= refreshSame(screen, captures, pairs);
                } else {
                    addScreen(screen, captures, pairs, added);
                    isChanged = true;
                }
            }
            unknown = stillUnknown;
        }
        return unknown;
    }

    /** 모르는 화면에서도 가격이 같은 상품은 분명하므로 먼저 반영한다. 새로 반영한 것이 있으면 true다. */
    private boolean refreshSame(Screen screen, List<Capture> captures, List<Pair> pairs) {
        List<WishlistItem> saved = items.findAllShownAs(screen.name());
        boolean isRefreshed = false;
        for (int i = 0; i < pairs.size(); i++) {
            if (pairs.get(i).kind() == CapturePairing.Kind.SAME) {
                WishlistItem item = saved.get(pairs.get(i).existingIndex());
                Instant before = item.getSeenAt();
                reflect(
                        CapturePairing.Kind.SAME,
                        item,
                        captures.get(screen.captureIndexes().get(i)));
                isRefreshed |= !item.getSeenAt().equals(before);
            }
        }
        return isRefreshed;
    }

    private AddedItem addFullName(Capture capture) {
        Product product = products.fullName(capture);
        Optional<WishlistItem> saved = items.findByProduct(product);
        if (saved.isPresent()) {
            return recapture(saved.get(), capture);
        }
        List<WishlistItem> unlinked =
                items.findUnlinked(product).stream()
                        .filter(item -> !isOtherItem(item, capture))
                        .toList();
        if (unlinked.size() == 1) {
            unlinked.getFirst().linkTo(product, products.guessCategory(product));
            return recapture(unlinked.getFirst(), capture);
        }
        return addNew(capture, product);
    }

    /** 이어서 찍었는데 판매가가 다르면 다른 상품이다. */
    private static boolean isOtherItem(WishlistItem item, Capture capture) {
        return item.getSeenPrice() != capture.salePrice()
                && SameVisit.includes(item.getSeenAt(), capture.capturedAt());
    }

    private List<Pair> pair(Screen screen, List<Capture> captures) {
        return CapturePairing.pair(
                screen.captureIndexes().stream().map(i -> captures.get(i).price()).toList(),
                items.findAllShownAs(screen.name()).stream()
                        .map(item -> toSaved(item, screen.capturedAt()))
                        .toList());
    }

    // 다른 회원의 가격 때문에 짝이 달라지지 않도록 내가 본 가격으로 견준다. 쿠폰가는 따라갈 때 비워져 없다
    private static Saved toSaved(WishlistItem item, Instant capturedAt) {
        boolean isFollowedShown = item.isFollowing() && capturedAt.isAfter(item.getPricedAt());
        return new Saved(
                new Price(item.getSeenPrice(), item.getCouponPrice()),
                SameVisit.includes(item.getSeenAt(), capturedAt),
                isFollowedShown ? item.getSalePrice() : null);
    }

    private void addScreen(
            Screen screen, List<Capture> captures, List<Pair> pairs, AddedItem[] added) {
        TruncatedProduct product = products.truncatedName(screen.name());
        List<WishlistItem> saved = items.findAllShownAs(screen.name());
        boolean isLinkable = screen.size() == 1 && product.matched() != null;
        boolean isSameItem = pairs.getFirst().kind() != CapturePairing.Kind.NEW;
        if (isLinkable && isSameItem && saved.size() == 1 && saved.getFirst().isUnlinked()) {
            saved.getFirst().linkTo(product.matched(), products.guessCategory(product.matched()));
        }
        Product newProduct =
                isLinkable && saved.isEmpty() ? product.matched() : product.truncated();
        for (int i = 0; i < pairs.size(); i++) {
            int captureIndex = screen.captureIndexes().get(i);
            Capture capture = captures.get(captureIndex);
            Integer savedIndex = pairs.get(i).existingIndex();
            added[captureIndex] =
                    savedIndex == null
                            ? addNew(capture, newProduct)
                            : reflect(pairs.get(i).kind(), saved.get(savedIndex), capture);
        }
    }

    private AddedItem reflect(CapturePairing.Kind kind, WishlistItem item, Capture capture) {
        return switch (kind) {
            // 목록 화면처럼 쿠폰가가 보이지 않는 캡처가 이미 읽은 쿠폰가를 지우지 않게 한다
            case SAME ->
                    recapture(
                            item,
                            capture.couponPrice() == null
                                    ? capture.withCouponPrice(item.getCouponPrice())
                                    : capture);
            case CHANGED -> recapture(item, capture);
            default -> toAdded(WishlistAddStatus.ALREADY_IN, null, item, capture);
        };
    }

    private AddedItem addNew(Capture capture, Product product) {
        items.checkNotFull();
        PriceCheck check = products.check(capture, product);
        boolean isPriceCheckNeeded = capture.isPriceCheckNeeded(check);
        WishlistItem item =
                wishlistItemRepository.save(
                        new WishlistItem(
                                user.getId(),
                                product,
                                capture.isTruncated() ? capture.candidate().name() : null,
                                capture.misreadName(),
                                products.category(capture, product),
                                capture.subCategory(),
                                capture.salePrice(),
                                capture.couponPrice(),
                                capture.capturedAt(),
                                capture.isManualInput(),
                                findAddedPrice(capture, product, isPriceCheckNeeded),
                                isPriceCheckNeeded,
                                capture.isTrusted(),
                                capture.isRecordable(check) && !user.isDemo()));
        items.add(item);
        newItems.add(item);
        return toAdded(WishlistAddStatus.ADDED, null, item, capture);
    }

    /** 직접 입력한 가격은 쓰지 않는다. 확인이 필요한 가격은 잘못 읽었을 수 있어, 그때 알고 있는 최근 가격을 쓴다. 모르면 null이다. */
    private Integer findAddedPrice(Capture capture, Product product, boolean isPriceCheckNeeded) {
        if (capture.isManualInput()) {
            return null;
        }
        if (!isPriceCheckNeeded) {
            return capture.salePrice();
        }
        LatestPrice latest = products.latestPrice(product);
        return latest == null ? null : latest.getSalePrice();
    }

    private AddedItem recapture(WishlistItem item, Capture capture) {
        Integer before = newItems.contains(item) ? null : item.getSalePrice();
        item.recapture(
                products.category(capture, item.getProduct()),
                capture.subCategory(),
                capture.salePrice(),
                capture.couponPrice(),
                capture.capturedAt(),
                capture.isManualInput(),
                capture.isPriceCheckNeeded(products.check(capture, item.getProduct())),
                capture.isTrusted());
        return toAdded(WishlistAddStatus.ALREADY_IN, before, item, capture);
    }

    private AddedItem toAdded(
            WishlistAddStatus status, Integer salePriceBefore, WishlistItem item, Capture capture) {
        return AddedItem.of(
                status,
                salePriceBefore,
                item,
                capture,
                products.check(capture, item.getProduct()).usualPrice(),
                unitPricing,
                now);
    }
}
