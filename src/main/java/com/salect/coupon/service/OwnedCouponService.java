package com.salect.coupon.service;

import com.salect.coupon.domain.OwnedCoupon;
import com.salect.coupon.dto.OwnedCouponRequest;
import com.salect.coupon.dto.OwnedCouponResponse;
import com.salect.coupon.dto.OwnedCouponsResponse;
import com.salect.coupon.repository.OwnedCouponRepository;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.util.KoreanDate;
import com.salect.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원이 가진 쿠폰을 추가하고, 보여 주고, 고치고, 지운다. 쓰기는 모두 회원 행부터 잠가 같은 회원의 추가·수정·삭제·탈퇴를 차례로 처리한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OwnedCouponService {

    private static final int MAX_COUPONS = 100;
    private static final int MAX_DELETE_COUNT = 100;

    private final UserRepository userRepository;
    private final OwnedCouponRepository ownedCouponRepository;
    private final Clock clock;

    @Transactional
    public OwnedCouponResponse add(Long userId, OwnedCouponRequest request) {
        // 탈퇴한 뒤에도 Access Token은 만료될 때까지 통과한다
        if (userRepository.findByIdForUpdate(userId).isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        if (ownedCouponRepository.countByUserId(userId) >= MAX_COUPONS) {
            throw new BusinessException(ErrorCode.OWNED_COUPON_LIMIT_EXCEEDED);
        }
        OwnedCoupon coupon =
                new OwnedCoupon(
                        userId,
                        request.name(),
                        request.discountAmount(),
                        request.discountRate(),
                        request.minAmount(),
                        request.minCount(),
                        request.maxDiscountAmount(),
                        request.validUntil());
        return OwnedCouponResponse.from(ownedCouponRepository.save(coupon));
    }

    // 두 번에 나눠 조회하면 그 사이 만료일을 고친 쿠폰이 양쪽에서 빠지거나 겹칠 수 있어, 한 번에 읽고 나눈다
    public OwnedCouponsResponse getCoupons(Long userId) {
        LocalDate today = today();
        List<OwnedCoupon> coupons = ownedCouponRepository.findAllByUser(userId);
        return new OwnedCouponsResponse(
                coupons.stream()
                        .filter(coupon -> !coupon.isExpired(today))
                        .map(OwnedCouponResponse::from)
                        .toList(),
                coupons.stream()
                        .filter(coupon -> coupon.isExpired(today))
                        .sorted(Comparator.comparing(OwnedCoupon::getValidUntil).reversed())
                        .map(OwnedCouponResponse::from)
                        .toList());
    }

    /** 그 시각의 한국 날짜에 쓸 수 있는 쿠폰. 만료일이 가까운 순이고, 같으면 먼저 추가한 순이다. */
    public List<OwnedCoupon> getUsableAt(Long userId, Instant now) {
        return ownedCouponRepository.findUsableByUser(userId, KoreanDate.of(now));
    }

    /** 보낸 값으로 전체를 바꾼다. 없는 쿠폰과 남의 쿠폰은 구분하지 않는다. */
    @Transactional
    public OwnedCouponResponse update(Long userId, Long couponId, OwnedCouponRequest request) {
        userRepository.findByIdForUpdate(userId);
        OwnedCoupon coupon =
                ownedCouponRepository
                        .findByIdAndUserId(couponId, userId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.OWNED_COUPON_NOT_FOUND));
        coupon.change(
                request.name(),
                request.discountAmount(),
                request.discountRate(),
                request.minAmount(),
                request.minCount(),
                request.maxDiscountAmount(),
                request.validUntil());
        return OwnedCouponResponse.from(coupon);
    }

    /** 없는 쿠폰과 남의 쿠폰은 조용히 건너뛴다. */
    @Transactional
    public void delete(Long userId, List<Long> couponIds) {
        if (couponIds.size() > MAX_DELETE_COUNT) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
        userRepository.findByIdForUpdate(userId);
        ownedCouponRepository.deleteOwned(userId, couponIds);
    }

    /** 탈퇴하는 회원의 쿠폰을 모두 지운다. */
    @Transactional
    public void deleteAll(Long userId) {
        ownedCouponRepository.deleteByUser(userId);
    }

    private LocalDate today() {
        return KoreanDate.of(clock.instant());
    }
}
