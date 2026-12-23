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
     * 같은 자리의 brands와 names가 상품 하나다. 배열 순서대로 넣고 이미 있는 상품은 건너뛴다. 같은 상품을 다른 요청이 넣는 중이면 그 요청이 끝날 때까지
     * 기다린다.
     */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    insert into products (brand, name, created_at, updated_at)
                    select brand, name, :now, :now
                    from unnest(cast(:brands as varchar[]), cast(:names as varchar[]))
                        with ordinality as candidate (brand, name, position)
                    order by position
                    on conflict do nothing
                    """)
    void insertAllIfAbsent(String[] brands, String[] names, Instant now);
}
