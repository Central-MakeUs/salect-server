package com.salect.product.repository;

import com.salect.product.domain.PriceRecord;
import java.time.LocalDate;
import java.util.List;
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

    /** 운영진 가격을 쓰는 다른 트랜잭션이 끝날 때까지 기다린다. 잠금은 이 트랜잭션이 끝나면 풀린다. */
    @Query(
            nativeQuery = true,
            value =
                    """
                    select 1
                    from pg_advisory_xact_lock(hashtextextended('price_records.ADMIN', 0))
                    """)
    int lockAdminPrices();

    /** 회원이 확인한 가격을 쓰는 다른 트랜잭션이 끝날 때까지 기다린다. 잠금은 이 트랜잭션이 끝나면 풀린다. */
    @Query(
            nativeQuery = true,
            value =
                    """
                    select 1
                    from pg_advisory_xact_lock(hashtextextended('price_records.USER_CONFIRMED', 0))
                    """)
    int lockConfirmedPrices();

    /**
     * 회원이 확인한 이 가격과 다른 날 확인한 10% 이내의 가격이 또 있는지. 색만 다른 상품의 확인도 센다. {@link #findUsualPrices}가 확인한 가격을
     * 넣는 규칙과 같아야 한다.
     */
    @Query(
            nativeQuery = true,
            value =
                    """
                    select exists (
                        select 1
                        from products mine
                        join products p
                            on p.id = mine.id or p.price_group_key = mine.price_group_key
                        join price_records r on r.product_id = p.id
                        where mine.id = :productId
                            and r.source = 'USER_CONFIRMED'
                            and cast(:capturedOn as date) >= :firstDay
                            and r.captured_on >= :firstDay
                            and r.captured_on <> :capturedOn
                            and least(r.sale_price, :salePrice) * bigint '10'
                                >= greatest(r.sale_price, :salePrice) * bigint '9'
                    )
                    """)
    boolean existsSimilarConfirmedOnOtherDay(
            Long productId, int salePrice, LocalDate capturedOn, LocalDate firstDay);

    /**
     * 배열의 같은 자리 값들이 가격 하나다. 상품·날짜마다 하나인 운영진 가격을 넣고, 이미 있으면 값이 다를 때만 바꾼다. 넣거나 바꾼 것만 돌려준다. {@link
     * #lockAdminPrices()}를 먼저 불러야 한다.
     */
    @Query(
            nativeQuery = true,
            value =
                    """
                    with price as materialized (
                        select *
                        from unnest(
                                cast(:productIds as bigint[]),
                                cast(:salePrices as integer[]),
                                cast(:couponPrices as integer[]),
                                cast(:capturedOns as date[]))
                            as t (product_id, sale_price, coupon_price, captured_on)
                    ),
                    previous as materialized (
                        select r.product_id, r.captured_on, r.sale_price
                        from price p
                        join price_records r
                            on r.product_id = p.product_id and r.captured_on = p.captured_on
                        where r.source = 'ADMIN'
                    ),
                    written as (
                        insert into price_records as r
                            (id, product_id, sale_price, coupon_price, source, captured_on)
                        select gen_random_uuid(), product_id, sale_price, coupon_price, 'ADMIN',
                            captured_on
                        from price
                        on conflict (product_id, captured_on) where source = 'ADMIN'
                        do update set
                            sale_price = excluded.sale_price,
                            coupon_price = excluded.coupon_price
                        where (r.sale_price, r.coupon_price)
                            is distinct from (excluded.sale_price, excluded.coupon_price)
                        returning r.product_id, r.sale_price, r.captured_on
                    )
                    select w.product_id, w.sale_price, w.captured_on as observed_on,
                        previous.sale_price as previous_sale_price
                    from written w
                    left join previous
                        on previous.product_id = w.product_id
                            and previous.captured_on = w.captured_on
                    """)
    List<WrittenAdminPrice> upsertAdminPrices(
            Long[] productIds,
            Integer[] salePrices,
            Integer[] couponPrices,
            LocalDate[] capturedOns);

    /**
     * 배열의 같은 자리 값들이 상품과 지금 가격 하나다. 배열 순서대로 하나씩 돌려준다. 묶인 상품의 기록 중 날짜와 판매가가 같은 것은 한 건으로 센다.
     *
     * <p>아직 없는 상품이면 productId가 null이다. priceGroupKeys의 값은 상품이 없거나 저장된 키가 비어 있을 때만 쓴다.
     */
    @Query(
            nativeQuery = true,
            value =
                    """
                    with target as (
                        select t.position, t.product_id, t.sale_price, t.priced_on,
                            coalesce(p.price_group_key, t.price_group_key) as price_group_key
                        from unnest(
                                cast(:productIds as bigint[]),
                                cast(:priceGroupKeys as varchar[]),
                                cast(:salePrices as integer[]),
                                cast(:pricedOns as date[]))
                            with ordinality
                            as t (product_id, price_group_key, sale_price, priced_on, position)
                        left join products p on p.id = t.product_id
                    ),
                    member as (
                        select position, product_id from target
                        union
                        select t.position, p.id
                        from target t
                        join products p on p.price_group_key = t.price_group_key
                    ),
                    record as (
                        select distinct m.position, r.captured_on, r.sale_price
                        from member m
                        join price_records r on r.product_id = m.product_id
                        where r.captured_on >= :firstDay
                    )
                    select
                        count(r.position) as record_count,
                        count(distinct r.captured_on) as day_count,
                        min(r.captured_on) as first_day,
                        max(r.captured_on) as last_day,
                        (array_agg(r.sale_price order by r.sale_price, r.captured_on desc)
                            filter (where p.is_past))[1] as lowest_price,
                        (array_agg(r.captured_on order by r.sale_price, r.captured_on desc)
                            filter (where p.is_past))[1] as lowest_recorded_on,
                        (array_agg(r.sale_price order by r.sale_price desc, r.captured_on desc)
                            filter (where p.is_past))[1] as highest_price,
                        (array_agg(r.captured_on order by r.sale_price desc, r.captured_on desc)
                            filter (where p.is_past))[1] as highest_recorded_on
                    from target t
                    left join record r on r.position = t.position
                    cross join lateral (
                        select r.position is not null
                            and (r.captured_on, r.sale_price) <> (t.priced_on, t.sale_price)
                            as is_past
                    ) p
                    group by t.position
                    order by t.position
                    """)
    List<PriceSummary> summarizeAll(
            Long[] productIds,
            String[] priceGroupKeys,
            Integer[] salePrices,
            LocalDate[] pricedOns,
            LocalDate firstDay);

    /**
     * 보통 가격(최근 기록의 중간값)을 배열 순서대로 하나씩 돌려준다. 기록이 없으면 null이다. 짝수 건이면 가운데 두 값의 평균을 1원 단위로 반올림한다. 묶고 세는
     * 규칙은 {@link #summarizeAll}과 같지만, 회원이 확인한 가격(USER_CONFIRMED)은 다른 날 확인한 10% 이내의 가격이 또 있을 때만 넣는다.
     * 한 번 잘못 확인한 가격이 보통 가격을 움직이지 않으면서, 실제로 바뀐 가격은 따라가게 한다.
     *
     * <p>확인한 기록끼리 모두 견주면 건수의 제곱으로 느려진다. 그래서 가격순으로 세워 날짜가 다른 바로 아래(lower_price)와 바로 위(higher_price)
     * 가격만 본다. 가장 가까운 가격이 10%를 넘으면 나머지도 모두 넘는다.
     */
    @Query(
            nativeQuery = true,
            value =
                    """
                    with target as (
                        select t.position, t.product_id, p.price_group_key
                        from unnest(cast(:productIds as bigint[]))
                            with ordinality
                            as t (product_id, position)
                        join products p on p.id = t.product_id
                    ),
                    member as (
                        select position, product_id from target
                        union
                        select t.position, p.id
                        from target t
                        join products p on p.price_group_key = t.price_group_key
                    ),
                    record as (
                        select distinct m.position, r.captured_on, r.sale_price,
                            r.source = 'USER_CONFIRMED' as is_confirmed
                        from member m
                        join price_records r on r.product_id = m.product_id
                        where r.captured_on >= :firstDay
                    ),
                    adjacent as (
                        select position, captured_on, sale_price,
                            lag(captured_on) over by_price as lower_day,
                            lag(sale_price) over by_price as lower_price,
                            lead(captured_on) over by_price as higher_day,
                            lead(sale_price) over by_price as higher_price
                        from record
                        where is_confirmed
                        window by_price as (
                            partition by position order by sale_price, captured_on)
                    ),
                    nearest as (
                        select position, captured_on, sale_price,
                            max(lower_price) filter (where lower_day <> captured_on) over (
                                partition by position order by sale_price, captured_on
                            ) as lower_price,
                            min(higher_price) filter (where higher_day <> captured_on) over (
                                partition by position order by sale_price desc, captured_on desc
                            ) as higher_price
                        from adjacent
                    ),
                    counted as (
                        select position, captured_on, sale_price from record where not is_confirmed
                        union
                        select position, captured_on, sale_price
                        from nearest
                        where lower_price * bigint '10' >= sale_price * bigint '9'
                            or sale_price * bigint '10' >= higher_price * bigint '9'
                    ),
                    ranked as (
                        select position, sale_price,
                            row_number() over (partition by position order by sale_price) as rank,
                            count(*) over (partition by position) as record_count
                        from counted
                    )
                    select
                        cast(round(avg(r.sale_price) filter (
                            where r.rank in ((r.record_count + 1) / 2, (r.record_count + 2) / 2)
                        )) as integer) as usual_price
                    from target t
                    left join ranked r on r.position = t.position
                    group by t.position
                    order by t.position
                    """)
    List<Integer> findUsualPrices(Long[] productIds, LocalDate firstDay);

    /** 최근 날짜부터, 같은 날은 낮은 가격부터. 날짜와 판매가가 같은 기록은 이 상품의 것을 우선해 하나만 돌려준다. */
    @Query(
            nativeQuery = true,
            value =
                    """
                    select distinct on (r.captured_on, r.sale_price)
                        r.captured_on as recorded_on, r.sale_price, p.name as product_name
                    from products mine
                    join products p
                        on p.id = mine.id or p.price_group_key = mine.price_group_key
                    join price_records r on r.product_id = p.id
                    where mine.id = :productId and r.captured_on >= :firstDay
                    order by r.captured_on desc, r.sale_price, (p.id = mine.id) desc, p.id
                    """)
    List<GroupedPrice> findAllInGroup(Long productId, LocalDate firstDay);
}
