package com.salect.product.repository;

import com.salect.product.domain.LatestPrice;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface LatestPriceRepository extends JpaRepository<LatestPrice, Long> {

    @Query("select p from LatestPrice p where p.productId in :productIds")
    List<LatestPrice> findAllByProducts(Collection<Long> productIds);

    /**
     * 배열의 같은 자리 값들이 가격 하나고, 상품은 서로 달라야 한다. 배열 순서대로 넣고, 이미 있으면 저장된 가격보다 먼저 본 가격이 아닐 때만 바꾼다. 같은 가격이면
     * changed_at은 그대로다.
     */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    insert into product_prices as p (product_id, sale_price, priced_at, changed_at)
                    select product_id, sale_price, priced_at, priced_at
                    from unnest(
                            cast(:productIds as bigint[]),
                            cast(:salePrices as integer[]),
                            cast(:pricedAts as timestamptz[]))
                        with ordinality
                        as price (product_id, sale_price, priced_at, position)
                    order by position
                    on conflict (product_id) do update set
                        sale_price = excluded.sale_price,
                        priced_at = excluded.priced_at,
                        changed_at = case
                            when p.sale_price = excluded.sale_price then p.changed_at
                            else excluded.priced_at
                        end
                    where p.priced_at <= excluded.priced_at
                    """)
    void upsertAll(Long[] productIds, Integer[] salePrices, Instant[] pricedAts);

    /**
     * 배열의 같은 자리 값들이 고친 가격 하나다. 저장된 가격이 고치기 전 가격이고 그 관측일(한국)에 본 것일 때만, 본 시각을 둔 채 판매가를 바꾼다. 이 상품들을
     * {@link #upsertAll}에도 넣어 먼저 잠가야 교착이 없다.
     */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    update product_prices p
                    set sale_price = price.sale_price, changed_at = p.priced_at
                    from unnest(
                            cast(:productIds as bigint[]),
                            cast(:previousSalePrices as integer[]),
                            cast(:salePrices as integer[]),
                            cast(:observedOns as date[]))
                        as price (product_id, previous_sale_price, sale_price, observed_on)
                    where p.product_id = price.product_id
                        and p.sale_price = price.previous_sale_price
                        and p.sale_price <> price.sale_price
                        and cast(p.priced_at at time zone 'Asia/Seoul' as date) = price.observed_on
                    """)
    void correctAll(
            Long[] productIds,
            Integer[] previousSalePrices,
            Integer[] salePrices,
            LocalDate[] observedOns);
}
