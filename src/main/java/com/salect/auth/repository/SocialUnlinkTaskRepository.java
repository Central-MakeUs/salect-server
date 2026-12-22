package com.salect.auth.repository;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.domain.SocialUnlinkTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SocialUnlinkTaskRepository extends JpaRepository<SocialUnlinkTask, Long> {

    @Modifying
    @Query(
            "delete from SocialUnlinkTask t"
                    + " where t.provider = :provider and t.providerUserId = :providerUserId")
    void deleteAccount(SocialProvider provider, String providerUserId);
}
