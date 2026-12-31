package com.salect.user.service;

import com.salect.auth.service.CredentialService;
import com.salect.auth.service.SocialIdentity;
import com.salect.combination.service.SavedCombinationService;
import com.salect.coupon.service.OwnedCouponService;
import com.salect.notification.service.UserDeviceService;
import com.salect.purchase.service.PurchaseService;
import com.salect.terms.service.TermsService;
import com.salect.user.domain.User;
import com.salect.user.repository.UserRepository;
import com.salect.wishlist.service.WishlistService;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원과 연결된 데이터를 한 트랜잭션에서 모두 지운다. 각 도메인의 데이터는 그 도메인의 서비스가 지운다. */
@Service
@RequiredArgsConstructor
public class UserDeletionService {

    private final UserRepository userRepository;
    private final CredentialService credentialService;
    private final TermsService termsService;
    private final SavedCombinationService savedCombinationService;
    private final PurchaseService purchaseService;
    private final WishlistService wishlistService;
    private final UserDeviceService userDeviceService;
    private final OwnedCouponService ownedCouponService;

    /** 이미 없는 회원이면 아무 일도 하지 않는다. */
    @Transactional
    public void delete(Long userId, List<SocialIdentity> unlinkFailures) {
        Optional<User> user = userRepository.findByIdForUpdate(userId);
        if (user.isEmpty()) {
            return;
        }
        credentialService.deleteAll(userId, unlinkFailures);
        termsService.deleteAgreements(userId);
        savedCombinationService.deleteAll(userId);
        purchaseService.deleteAll(userId);
        wishlistService.deleteAll(userId);
        userDeviceService.deleteAll(userId);
        ownedCouponService.deleteAll(userId);
        userRepository.delete(user.get());
    }
}
