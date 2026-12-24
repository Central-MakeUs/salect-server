package com.salect.user.repository;

import com.salect.user.domain.User;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

    /** 이 트랜잭션이 끝날 때까지 회원이 탈퇴하지 못하게 잠근다. 같은 잠금끼리는 기다리지 않는다. 회원의 다른 행을 잠그기 전에 부른다. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForShare(Long id);

    /** 탈퇴하려고 잠근다. 이 회원에게 토큰을 발급하는 요청은 끝날 때까지 기다린다. 회원의 다른 행을 잠그기 전에 부른다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(Long id);

    /** 데모 회원을 찾아 {@link #findByIdForUpdate}와 같이 잠근다. 탈퇴하는 중이면 끝날 때까지 기다렸다가 빈 값을 준다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.isDemo = true")
    Optional<User> findDemoForUpdate();
}
