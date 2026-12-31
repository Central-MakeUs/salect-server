package com.salect.user.service;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import com.salect.auth.service.CredentialService;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** DB의 연쇄 삭제가 대신 지워 결과만으로는 알 수 없는 삭제 순서를 확인한다. */
class UserDeletionServiceTest {

    @Test
    @DisplayName("저장한 조합과 구매 기록을 위시리스트보다 먼저 지우고 회원을 마지막에 지운다")
    void delete_dataWithWishlistItems_beforeWishlist() {
        UserRepository userRepository = mock(UserRepository.class);
        WishlistService wishlistService = mock(WishlistService.class);
        SavedCombinationService savedCombinationService = mock(SavedCombinationService.class);
        PurchaseService purchaseService = mock(PurchaseService.class);
        User user = User.named(null);
        given(userRepository.findByIdForUpdate(42L)).willReturn(Optional.of(user));

        new UserDeletionService(
                        userRepository,
                        mock(CredentialService.class),
                        mock(TermsService.class),
                        savedCombinationService,
                        purchaseService,
                        wishlistService,
                        mock(UserDeviceService.class),
                        mock(OwnedCouponService.class))
                .delete(42L, List.of());

        InOrder order =
                inOrder(savedCombinationService, purchaseService, wishlistService, userRepository);
        order.verify(savedCombinationService).deleteAll(42L);
        order.verify(purchaseService).deleteAll(42L);
        order.verify(wishlistService).deleteAll(42L);
        order.verify(userRepository).delete(user);
    }
}
