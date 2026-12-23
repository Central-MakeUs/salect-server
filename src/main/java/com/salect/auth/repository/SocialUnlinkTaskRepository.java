package com.salect.auth.repository;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.domain.SocialUnlinkTask;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SocialUnlinkTaskRepository extends JpaRepository<SocialUnlinkTask, Long> {

    @Modifying
    @Query(
            "delete from SocialUnlinkTask t"
                    + " where t.provider = :provider and t.providerUserId = :providerUserId")
    void deleteAccount(SocialProvider provider, String providerUserId);

    @Query("select t.providerUserId from SocialUnlinkTask t where t.provider = :provider")
    List<String> findProviderUserIds(SocialProvider provider);

    /** cutoff까지 만들어진 대상을 최대 limit개 지운다. 다른 요청이 잠근 행은 기다리지 않고 건너뛴다. */
    // array()로 감싸야 하위 쿼리가 한 번만 실행돼 limit보다 많이 잠그거나 지우지 않는다
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    delete from social_unlink_tasks
                    where id = any (array(
                        select id from social_unlink_tasks
                        where created_at <= :cutoff
                        order by id
                        limit :limit
                        for update skip locked))
                    """)
    int deleteCreatedUntil(Instant cutoff, int limit);
}
