package com.salect.wishlist.controller;

import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistPriceConfirmRequest;
import com.salect.wishlist.dto.WishlistPriceRecordsResponse;
import com.salect.wishlist.dto.WishlistResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import com.salect.wishlist.service.WishlistPriceRecordService;
import com.salect.wishlist.service.WishlistService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class WishlistController implements WishlistApiDocs {

    private final WishlistService wishlistService;
    private final WishlistPriceRecordService priceRecordService;

    @Override
    @PostMapping("/api/v1/wishlist-items")
    public WishlistAddResponse add(
            @AuthenticationPrincipal Long userId, @RequestBody @Valid WishlistAddRequest request) {
        return wishlistService.add(userId, request);
    }

    @Override
    @GetMapping("/api/v1/wishlist-items")
    public WishlistResponse getItems(@AuthenticationPrincipal Long userId) {
        return wishlistService.getItems(userId);
    }

    @Override
    @GetMapping("/api/v1/wishlist-items/{itemId}/price-records")
    public WishlistPriceRecordsResponse getPriceRecords(
            @AuthenticationPrincipal Long userId, @PathVariable Long itemId) {
        return priceRecordService.getPriceRecords(userId, itemId);
    }

    @Override
    @PatchMapping("/api/v1/wishlist-items/{itemId}")
    public WishlistItemResponse update(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long itemId,
            @RequestBody @Valid WishlistUpdateRequest request) {
        return wishlistService.update(userId, itemId, request);
    }

    @Override
    @PostMapping("/api/v1/wishlist-items/{itemId}/price-confirmation")
    public WishlistItemResponse confirmPrice(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long itemId,
            @RequestBody @Valid WishlistPriceConfirmRequest request) {
        return wishlistService.confirmPrice(userId, itemId, request.salePrice());
    }

    @Override
    @DeleteMapping("/api/v1/wishlist-items")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long userId, @RequestParam List<Long> ids) {
        wishlistService.delete(userId, ids);
    }
}
