package com.salect.event.repository;

import com.salect.event.domain.CartCoupon;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CartCouponRepository extends JpaRepository<CartCoupon, Long> {

    List<CartCoupon> findAllByEventId(Long eventId);

    @Query(
            "select c from CartCoupon c where c.validFrom <= :now and c.validUntil >= :now"
                    + " order by c.id")
    List<CartCoupon> findAllValidAt(Instant now);
}
