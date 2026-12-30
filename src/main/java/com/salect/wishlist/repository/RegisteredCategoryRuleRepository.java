package com.salect.wishlist.repository;

import com.salect.wishlist.domain.RegisteredCategoryRule;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RegisteredCategoryRuleRepository
        extends JpaRepository<RegisteredCategoryRule, Long> {

    /** 등록할 때 보낸 순서다. */
    List<RegisteredCategoryRule> findAllByOrderById();

    /** 규칙을 등록하는 다른 트랜잭션이 끝날 때까지 기다린다. 잠금은 이 트랜잭션이 끝나면 풀린다. */
    @Query(
            nativeQuery = true,
            value = "select 1 from pg_advisory_xact_lock(hashtextextended('category_rules', 0))")
    int lockAll();
}
