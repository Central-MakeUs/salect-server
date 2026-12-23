package com.salect.product.repository;

import com.salect.product.domain.PriceRecord;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PriceRecordRepository extends JpaRepository<PriceRecord, UUID> {

    /** 배열의 같은 자리 값들이 가격 하나다. 배열 순서대로 넣고, 같은 날 같은 가격이 이미 있으면 건너뛴다. */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    insert into price_records
                        (id, product_id, sale_price, coupon_price, source, captured_on)
                    select gen_random_uuid(), product_id, sale_price, coupon_price, :source,
                        captured_on
                    from unnest(
                            cast(:productIds as bigint[]),
                            cast(:salePrices as integer[]),
                            cast(:couponPrices as integer[]),
                            cast(:capturedOns as date[]))
                        with ordinality
                        as price (product_id, sale_price, coupon_price, captured_on, position)
                    order by position
                    on conflict do nothing
                    """)
    void insertAllIfAbsent(
            Long[] productIds,
            Integer[] salePrices,
            Integer[] couponPrices,
            LocalDate[] capturedOns,
            String source);
}
