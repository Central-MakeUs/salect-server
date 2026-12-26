package com.salect.coupon.controller;

import com.salect.coupon.dto.OwnedCouponRequest;
import com.salect.coupon.dto.OwnedCouponResponse;
import com.salect.coupon.dto.OwnedCouponsResponse;
import com.salect.coupon.service.OwnedCouponService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class OwnedCouponController implements OwnedCouponApiDocs {

    private final OwnedCouponService ownedCouponService;

    @Override
    @PostMapping("/api/v1/owned-coupons")
    @ResponseStatus(HttpStatus.CREATED)
    public OwnedCouponResponse addOwnedCoupon(
            @AuthenticationPrincipal Long userId, @RequestBody @Valid OwnedCouponRequest request) {
        return ownedCouponService.add(userId, request);
    }

    @Override
    @GetMapping("/api/v1/owned-coupons")
    public OwnedCouponsResponse getOwnedCoupons(@AuthenticationPrincipal Long userId) {
        return ownedCouponService.getCoupons(userId);
    }

    @Override
    @PutMapping("/api/v1/owned-coupons/{couponId}")
    public OwnedCouponResponse updateOwnedCoupon(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long couponId,
            @RequestBody @Valid OwnedCouponRequest request) {
        return ownedCouponService.update(userId, couponId, request);
    }

    @Override
    @DeleteMapping("/api/v1/owned-coupons")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOwnedCoupons(
            @AuthenticationPrincipal Long userId, @RequestParam List<Long> ids) {
        ownedCouponService.delete(userId, ids);
    }
}
