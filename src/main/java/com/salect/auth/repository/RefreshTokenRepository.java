package com.salect.auth.repository;

import com.salect.auth.domain.RefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Query("select t.userId from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<Long> findUserId(String tokenHash);

    @Query("select t.familyId from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<UUID> findFamilyId(String tokenHash);

    /** family의 첫 토큰 행을 잠근다. 재발급·폐기·로그아웃이 겹칠 때 family 단위로 한 번에 하나씩 처리하기 위한 잠금이다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findFirstByFamilyIdOrderByIdAsc(UUID familyId);

    @Modifying
    @Query("delete from RefreshToken t where t.familyId = :familyId and t.userId = :userId")
    void deleteFamily(UUID familyId, Long userId);

    @Modifying
    @Query("delete from RefreshToken t where t.userId = :userId")
    void deleteByUser(Long userId);

    /**
     * cutoff까지 만료된 토큰을 최대 limit개 지운다. 다른 요청이 잠근 행은 기다리지 않고 건너뛴다.
     *
     * <p>cutoff 뒤에 만료되는 토큰이 남은 family의 첫 행은 재발급이 잠그는 행이라 만료됐어도 남긴다.
     */
    // array()로 감싸야 하위 쿼리가 한 번만 실행돼 limit보다 많이 잠그거나 지우지 않는다
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    delete from refresh_tokens
                    where id = any (array(
                        select t.id from refresh_tokens t
                        where t.expires_at <= :cutoff
                          and (exists (select 1 from refresh_tokens earlier
                                       where earlier.family_id = t.family_id and earlier.id < t.id)
                               or not exists (select 1 from refresh_tokens later
                                              where later.family_id = t.family_id
                                                and later.expires_at > :cutoff))
                        order by t.id
                        limit :limit
                        for update of t skip locked))
                    """)
    int deleteExpired(Instant cutoff, int limit);
}
