package com.salect.combination.repository;

import com.salect.combination.domain.SavedCombination;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SavedCombinationRepository extends JpaRepository<SavedCombination, Long> {

    /** 최근에 저장한 순. 상품이 모두 지워진 조합도 준다. */
    @Query(
            "select c from SavedCombination c left join fetch c.items where c.userId = :userId"
                    + " order by c.savedAt desc, c.id desc")
    List<SavedCombination> findAllByUser(Long userId);

    /** 상품이 모두 지워진 조합은 없는 것으로 본다. */
    @Query(
            "select c from SavedCombination c join fetch c.items"
                    + " where c.id = :id and c.userId = :userId")
    Optional<SavedCombination> findOwned(Long id, Long userId);

    @Modifying
    @Query("delete from SavedCombination c where c.userId = :userId and c.id = :id")
    void deleteOwned(Long userId, Long id);

    @Modifying
    @Query("delete from SavedCombination c where c.userId = :userId")
    void deleteByUser(Long userId);
}
