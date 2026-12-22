package com.salect.auth.repository;

import com.salect.auth.domain.RefreshToken;
import jakarta.persistence.LockModeType;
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
}
