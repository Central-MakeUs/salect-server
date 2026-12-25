package com.salect.event.repository;

import com.salect.event.domain.CartCoupon;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartCouponRepository extends JpaRepository<CartCoupon, Long> {

    List<CartCoupon> findAllByEventId(Long eventId);
}
