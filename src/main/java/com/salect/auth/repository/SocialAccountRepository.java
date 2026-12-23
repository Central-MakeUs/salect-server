package com.salect.auth.repository;

import com.salect.auth.domain.SocialAccount;
import com.salect.auth.domain.SocialProvider;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {

    Optional<SocialAccount> findByProviderAndProviderUserId(
            SocialProvider provider, String providerUserId);

    List<SocialAccount> findByUserId(Long userId);

    @Modifying
    @Query("delete from SocialAccount a where a.userId = :userId")
    void deleteByUser(Long userId);

    boolean existsByProviderAndProviderUserId(SocialProvider provider, String providerUserId);
}
