package com.salect.auth.repository;

import com.salect.auth.domain.SocialAccount;
import com.salect.auth.domain.SocialProvider;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {

    Optional<SocialAccount> findByProviderAndProviderUserId(
            SocialProvider provider, String providerUserId);
}
