package com.salect.auth.repository;

import com.salect.auth.domain.SignupTicket;
import com.salect.auth.domain.SocialProvider;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SignupTicketRepository extends JpaRepository<SignupTicket, Long> {

    /** 같은 토큰으로 동시에 가입하면 나중 요청이 앞 요청의 결과(사용됨 또는 되돌림)를 기다리도록 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SignupTicket> findByTokenHash(String tokenHash);

    @Modifying
    @Query(
            "delete from SignupTicket t"
                    + " where t.provider = :provider and t.providerUserId = :providerUserId")
    void deleteAccount(SocialProvider provider, String providerUserId);
}
