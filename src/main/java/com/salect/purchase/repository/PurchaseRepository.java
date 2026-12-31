package com.salect.purchase.repository;

import com.salect.combination.domain.SavedCombinationKind;
import com.salect.purchase.domain.AnsweredTime;
import com.salect.purchase.domain.Purchase;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PurchaseRepository extends JpaRepository<Purchase, Long> {

    /** 답하지 않은 기록을 최근에 간 순으로, 상품은 기록한 순서로 준다. */
    @Query(
            "select p from Purchase p left join fetch p.items i"
                    + " where p.userId = :userId and p.answer is null"
                    + " order by p.wentAt desc, p.id desc, i.id")
    List<Purchase> findUnanswered(Long userId);

    @Query(
            "select p from Purchase p left join fetch p.items i"
                    + " where p.id = :id and p.userId = :userId order by i.id")
    Optional<Purchase> findOwned(Long id, Long userId);

    /**
     * 종류와 상품이 모두 같은, 답하지 않은 기록의 번호. 위시리스트에서 지워진 상품이 있는 기록은 같은 것으로 보지 않는다.
     *
     * @param itemCount wishlistItemIds의 개수
     */
    @Query(
            "select p.id from Purchase p join p.items i"
                    + " where p.userId = :userId and p.kind = :kind and p.answer is null"
                    + " group by p.id having count(i.id) = :itemCount"
                    + " and sum(case when i.planned.wishlistItemId in :wishlistItemIds then 1 else 0 end)"
                    + " = :itemCount")
    Optional<Long> findSameUnansweredId(
            Long userId, SavedCombinationKind kind, Set<Long> wishlistItemIds, long itemCount);

    /** 답한 기록의 시각을 처음 답한 순으로 준다. */
    @Query(
            "select new com.salect.purchase.domain.AnsweredTime(p.wentAt, p.answeredAt)"
                    + " from Purchase p where p.userId = :userId and p.answer is not null"
                    + " order by p.answeredAt, p.id")
    List<AnsweredTime> findAnsweredTimes(Long userId);

    /** 이 기록을 뺀, 답하지 않은 기록의 팝업을 모두 숨긴다. */
    @Modifying
    @Query(
            "update Purchase p set p.isPromptHidden = true, p.updatedAt = :now"
                    + " where p.userId = :userId and p.answer is null and p.isPromptHidden = false"
                    + " and p.id <> :exceptId")
    void hideUnansweredPrompts(Long userId, Long exceptId, Instant now);

    /** 답하지 않은 기록을 최근에 간 순으로 keepCount개만 남긴다. */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    "delete from purchases where id in (select id from purchases"
                            + " where user_id = :userId and answer is null"
                            + " order by went_at desc, id desc offset :keepCount)")
    void deleteOldUnanswered(Long userId, int keepCount);

    @Modifying
    @Query("delete from Purchase p where p.userId = :userId")
    void deleteByUser(Long userId);
}
