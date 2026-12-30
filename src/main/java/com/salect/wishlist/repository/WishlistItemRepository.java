package com.salect.wishlist.repository;

import com.salect.wishlist.domain.WishlistItem;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface WishlistItemRepository extends JpaRepository<WishlistItem, Long> {

    /** 고정 상품 먼저, 그다음 최근에 담은 순. */
    @Query(
            "select i from WishlistItem i join fetch i.product where i.userId = :userId"
                    + " order by i.isMustBuy desc, i.addedAt desc, i.id desc")
    List<WishlistItem> findAllByUser(Long userId);

    @Query(
            "select i from WishlistItem i join fetch i.product"
                    + " where i.id = :id and i.userId = :userId")
    Optional<WishlistItem> findOwned(Long id, Long userId);

    /** 앱이 읽은 분류만 센다. 서버가 채웠거나 회원이 바꾼 분류와 ETC는 넣지 않는다. */
    @Query(
            "select new com.salect.wishlist.repository.CapturedCategoryCount("
                    + "i.product.id, i.category, count(i)) from WishlistItem i"
                    + " where i.product.id in :productIds"
                    + " and i.categorySource = com.salect.wishlist.domain.CategorySource.CAPTURED"
                    + " and i.category <> com.salect.wishlist.domain.ProductCategory.ETC"
                    + " group by i.product.id, i.category")
    List<CapturedCategoryCount> countCapturedCategories(Collection<Long> productIds);

    boolean existsByUserId(Long userId);

    @Modifying
    @Query("delete from WishlistItem i where i.userId = :userId and i.id in :ids")
    void deleteOwned(Long userId, Collection<Long> ids);

    @Modifying
    @Query("delete from WishlistItem i where i.userId = :userId")
    void deleteByUser(Long userId);
}
