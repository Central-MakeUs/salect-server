package com.salect.product.repository;

import com.salect.product.domain.Product;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, Long> {

    List<Product> findByNameIn(Collection<String> names);

    /**
     * 배열의 같은 자리 값들이 상품 하나다. 배열 순서대로 넣고 이미 있는 상품은 건너뛴다. 같은 상품을 다른 요청이 넣는 중이면 그 요청이 끝날 때까지 기다린다. 새로
     * 넣은 수를 돌려준다.
     */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    insert into products (brand, name, price_group_key, created_at, updated_at)
                    select brand, name, price_group_key, :now, :now
                    from unnest(
                            cast(:brands as varchar[]),
                            cast(:names as varchar[]),
                            cast(:priceGroupKeys as varchar[]))
                        with ordinality
                        as candidate (brand, name, price_group_key, position)
                    order by position
                    on conflict do nothing
                    """)
    int insertAllIfAbsent(String[] brands, String[] names, String[] priceGroupKeys, Instant now);

    /** 배열의 같은 자리 값들이 상품 하나다. 배열 순서대로 잠근 뒤 키가 빈 상품만 채운다. 기다리는 동안 다른 요청이 채운 키는 그대로 둔다. */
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
                        where p.price_group_key is null
                        order by t.position
                        for no key update of p
                    )
                    update products p
                    set price_group_key = target.price_group_key
                    from target
                    where p.id = target.id
                    """)
    void fillPriceGroupKeys(Long[] ids, String[] priceGroupKeys);
}
