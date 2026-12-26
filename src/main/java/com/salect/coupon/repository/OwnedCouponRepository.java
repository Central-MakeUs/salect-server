package com.salect.coupon.repository;

import com.salect.coupon.domain.OwnedCoupon;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OwnedCouponRepository extends JpaRepository<OwnedCoupon, Long> {

    /** 만료일이 이른 순. 같으면 나중에 추가한 것이 먼저다. */
    @Query(
            "select c from OwnedCoupon c where c.userId = :userId"
                    + " order by c.validUntil, c.id desc")
    List<OwnedCoupon> findAllByUser(Long userId);

    /** today까지 만료되지 않은 쿠폰. 만료일이 이른 순이고, 같으면 먼저 추가한 것이 먼저다. */
    @Query(
            "select c from OwnedCoupon c where c.userId = :userId and c.validUntil >= :today"
                    + " order by c.validUntil, c.id")
    List<OwnedCoupon> findUsableByUser(Long userId, LocalDate today);

    Optional<OwnedCoupon> findByIdAndUserId(Long id, Long userId);

    int countByUserId(Long userId);

    @Modifying
    @Query("delete from OwnedCoupon c where c.userId = :userId and c.id in :ids")
    void deleteOwned(Long userId, Collection<Long> ids);

    @Modifying
    @Query("delete from OwnedCoupon c where c.userId = :userId")
    void deleteByUser(Long userId);
}
