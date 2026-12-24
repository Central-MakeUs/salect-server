package com.salect.auth.service;

import com.salect.auth.domain.SocialAccount;
import com.salect.auth.domain.SocialProvider;
import com.salect.auth.repository.SocialAccountRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원에게 연결된 소셜 계정을 알려 준다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SocialAccountService {

    private final SocialAccountRepository socialAccountRepository;

    /** 데모 회원처럼 소셜 계정이 없으면 빈 값이다. */
    public Optional<SocialProvider> findProvider(Long userId) {
        return socialAccountRepository.findByUserId(userId).stream()
                .map(SocialAccount::getProvider)
                .findFirst();
    }
}
