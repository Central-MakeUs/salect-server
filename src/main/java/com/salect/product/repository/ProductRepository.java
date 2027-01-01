package com.salect.product.repository;

import com.salect.product.domain.Product;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /**
     * 번호가 ids에 있는 상품과, 공백과 _를 뺀 이름이 같은 상품을 모두 찾는다. brands와 names의 같은 자리 값들이 상품 하나다. 잘린 이름과 전체 이름을
     * 구분하지 않으므로 같은 상품인지는 {@code ProductCandidate.identity()}로 다시 본다.
     *
     * <p>브랜드가 같은 경우와 둘 다 없는 경우를 or로 묶으면 인덱스를 쓰지 않고 상품을 모두 읽으므로 나눠서 찾는다.
     */
    @Query(
            nativeQuery = true,
            value =
                    """
                    select *
                    from products
                    where id in (
                        select id from unnest(cast(:ids as bigint[])) as target (id)
                        union all
                        select p.id
                        from unnest(cast(:brands as varchar[]), cast(:names as varchar[]))
                            as t (brand, name)
                        join products p
                            on p.brand = t.brand
                            and translate(p.name, ' _', '') = translate(t.name, ' _', '')
                        union all
                        select p.id
                        from unnest(cast(:brands as varchar[]), cast(:names as varchar[]))
                            as t (brand, name)
                        join products p
                            on p.brand is null
                            and t.brand is null
                            and translate(p.name, ' _', '') = translate(t.name, ' _', '')
                    )
                    """)
    List<Product> findAllByIdOrSpacelessName(Long[] ids, String[] brands, String[] names);

    /**
     * 배열의 같은 자리 값들이 잘린 이름의 브랜드와 앞부분이다. 브랜드가 같고 이름이 앞부분으로 시작하는 상품을 세어 배열 순서대로 하나씩 돌려준다. 공백과 _는 빼고
     * 보며, 그것만 다른 상품들은 하나로 세어 가장 작은 번호를 준다. 브랜드가 null이면 맞는 상품이 없다.
     *
     * <p>이름이 잘린 상품은 세지 않는다. 끝이 점 두 개이거나, 끝의 점을 뗀 자리가 말줄임표면 잘린 이름이다({@link
     * com.salect.product.domain.TruncatedName}).
     */
    @Query(
            nativeQuery = true,
            value =
                    """
                    select
                        case
                            when count(distinct translate(p.name, ' _', '')) = 1 then min(p.id)
                        end as product_id,
                        case
                            when count(distinct translate(p.name, ' _', '')) > 1
                                and count(p.price_group_key) = count(p.id)
                                and min(p.price_group_key) = max(p.price_group_key)
                            then min(p.price_group_key)
                        end as price_group_key
                    from unnest(cast(:brands as varchar[]), cast(:prefixes as varchar[]))
                        with ordinality
                        as t (brand, prefix, position)
                    left join products p
                        on p.brand = t.brand
                        and starts_with(translate(p.name, ' _', ''), translate(t.prefix, ' _', ''))
                        and right(p.name, 2) <> '..'
                        and right(rtrim(p.name, '.'), 1) not in ('…', '⋯')
                    group by t.position
                    order by t.position
                    """)
    List<ProductMatch> findMatches(String[] brands, String[] prefixes);

    /**
     * 배열의 같은 자리 값들이 상품 하나다. 배열 순서대로 넣고, 공백과 _만 다른 것까지 이미 있는 상품은 건너뛴다. 이름이 똑같은 상품을 다른 요청이 넣는 중이면 그
     * 요청이 끝날 때까지 기다린다. 새로 넣은 수를 돌려준다.
     *
     * <p>넣을 상품이 있을 때만, 커밋할 때까지 다른 요청이 {@link #tryLockRenaming}을 얻지 못하게 잠근다. 넣는 요청끼리는 서로 막지 않는다. 없는
     * 상품을 먼저 골라 두지 않으면(materialized) 넣을 상품이 없어도 잠글 수 있다.
     *
     * <p>배열 안의 상품끼리는 비교하지 않으므로 같은 상품은 하나만 넘긴다. 잘린 이름과 전체 이름은 공백과 _를 뺀 이름이 같아도 다른 상품이다.
     */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    with absent as materialized (
                        select brand, name, price_group_key, position
                        from unnest(
                                cast(:brands as varchar[]),
                                cast(:names as varchar[]),
                                cast(:priceGroupKeys as varchar[]))
                            with ordinality
                            as candidate (brand, name, price_group_key, position)
                        where not exists (
                            select 1
                            from (
                                select name from products where brand = candidate.brand
                                union all
                                select name from products
                                where brand is null and candidate.brand is null
                            ) p
                            where translate(p.name, ' _', '') = translate(candidate.name, ' _', '')
                                and translate(candidate.name, ' _', '') <> ''
                                and (right(p.name, 2) = '..'
                                        or right(rtrim(p.name, '.'), 1) in ('…', '⋯'))
                                    = (right(candidate.name, 2) = '..'
                                        or right(rtrim(candidate.name, '.'), 1) in ('…', '⋯'))
                        )
                    )
                    insert into products (brand, name, price_group_key, created_at, updated_at)
                    select brand, name, price_group_key, :now, :now
                    from absent
                    where pg_advisory_xact_lock_shared(hashtextextended('products.name', 0))
                        is not null
                    order by position
                    on conflict do nothing
                    """)
    int insertAllIfAbsent(String[] brands, String[] names, String[] priceGroupKeys, Instant now);

    /** 배열의 같은 자리 값들이 상품 하나다. 배열 순서대로 잠근 뒤 키를 바꾼다. 이름이나 키가 읽은 값과 다르면 그 사이 다른 요청이 바꾼 것이므로 그대로 둔다. */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    with target as (
                        select p.id, t.new_key
                        from unnest(
                                cast(:ids as bigint[]),
                                cast(:names as varchar[]),
                                cast(:oldKeys as varchar[]),
                                cast(:newKeys as varchar[]))
                            with ordinality
                            as t (id, name, old_key, new_key, position)
                        join products p on p.id = t.id
                        where p.name = t.name
                            and p.price_group_key is not distinct from t.old_key
                        order by t.position
                        for no key update of p
                    )
                    update products p
                    set price_group_key = target.new_key
                    from target
                    where p.id = target.id
                    """)
    void updatePriceGroupKeys(Long[] ids, String[] names, String[] oldKeys, String[] newKeys);

    /**
     * 커밋할 때까지 새 상품을 넣는 요청을 막고, 다른 요청이 새 상품을 넣거나 이름을 바꾸는 중이면 기다리지 않고 false를 돌려준다. 이 트랜잭션이 넣은 것은 막지
     * 않는다.
     */
    @Query(
            nativeQuery = true,
            value = "select pg_try_advisory_xact_lock(hashtextextended('products.name', 0))")
    boolean tryLockRenaming();

    /**
     * 배열의 같은 자리 값들이 상품 하나다. {@link #tryLockRenaming}으로 잠근 뒤에 부른다. 다른 요청이 쓰는 중이거나, 읽은 뒤 이름이 바뀌었거나, 새
     * 이름의 상품이 따로 있으면 건너뛴다.
     */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    with target as (
                        select p.id, t.new_name, t.price_group_key
                        from unnest(
                                cast(:ids as bigint[]),
                                cast(:oldNames as varchar[]),
                                cast(:newNames as varchar[]),
                                cast(:priceGroupKeys as varchar[]))
                            as t (id, old_name, new_name, price_group_key)
                        join products p on p.id = t.id
                        where p.name = t.old_name
                            and not exists (
                                select 1
                                from products other
                                where other.name = t.new_name
                                    and other.brand is not distinct from p.brand
                            )
                        for update of p skip locked
                    )
                    update products p
                    set name = target.new_name,
                        price_group_key = target.price_group_key,
                        updated_at = :now
                    from target
                    where p.id = target.id
                    """)
    void renameAll(
            Long[] ids, String[] oldNames, String[] newNames, String[] priceGroupKeys, Instant now);

    /** 배열의 같은 자리 값들이 상품 하나다. 배열 순서대로 잠근 뒤 키가 달라지는 상품만 바꾼다. */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    with target as (
                        select p.id, t.price_group_key
                        from unnest(
                                cast(:ids as bigint[]),
                                cast(:priceGroupKeys as varchar[]))
                            with ordinality
                            as t (id, price_group_key, position)
                        join products p on p.id = t.id
                        where p.price_group_key is distinct from t.price_group_key
                        order by t.position
                        for no key update of p
                    )
                    update products p
                    set price_group_key = target.price_group_key
                    from target
                    where p.id = target.id
                    """)
    void changePriceGroupKeys(Long[] ids, String[] priceGroupKeys);
}
