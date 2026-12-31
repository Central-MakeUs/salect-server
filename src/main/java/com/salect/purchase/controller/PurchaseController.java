package com.salect.purchase.controller;

import com.salect.purchase.dto.PurchaseCreateRequest;
import com.salect.purchase.dto.PurchaseResponse;
import com.salect.purchase.dto.PurchaseUpdateRequest;
import com.salect.purchase.dto.PurchasesResponse;
import com.salect.purchase.service.PurchaseResult;
import com.salect.purchase.service.PurchaseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PurchaseController implements PurchaseApiDocs {

    private final PurchaseService purchaseService;

    @Override
    @PostMapping("/api/v1/purchases")
    public ResponseEntity<PurchaseResponse> createPurchase(
            @AuthenticationPrincipal Long userId,
            @RequestBody @Valid PurchaseCreateRequest request) {
        PurchaseResult result =
                purchaseService.save(userId, request.kind(), request.wishlistItemIds());
        return ResponseEntity.status(result.isCreated() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.purchase());
    }

    @Override
    @GetMapping("/api/v1/purchases")
    public PurchasesResponse getUnansweredPurchases(@AuthenticationPrincipal Long userId) {
        return purchaseService.getUnanswered(userId);
    }

    @Override
    @PatchMapping("/api/v1/purchases/{purchaseId}")
    public PurchaseResponse updatePurchase(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long purchaseId,
            @RequestBody @Valid PurchaseUpdateRequest request) {
        return purchaseService.update(userId, purchaseId, request);
    }
}
