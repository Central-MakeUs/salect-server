package com.salect.auth.repository;

import com.salect.auth.domain.SignupTicket;
import com.salect.auth.domain.SocialProvider;
import jakarta.persistence.LockModeType;
import java.time.Instant;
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

    boolean existsByProviderAndProviderUserIdAndExpiresAtAfter(
            SocialProvider provider, String providerUserId, Instant now);

    /** 만료된 대기표를 최대 limit개 지운다. 다른 요청이 잠근 행은 기다리지 않고 건너뛴다. */
    // array()로 감싸야 하위 쿼리가 한 번만 실행돼 limit보다 많이 잠그거나 지우지 않는다
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    delete from signup_tickets
                    where id = any (array(
                        select id from signup_tickets
                        where expires_at <= :now
                        order by id
                        limit :limit
                        for update skip locked))
                    """)
    int deleteExpired(Instant now, int limit);
}
