package com.salect.auth.repository;

import com.salect.auth.domain.DemoLoginLock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DemoLoginLockRepository extends JpaRepository<DemoLoginLock, Short> {

    /** 하나뿐인 행을 잠가 데모 로그인을 차례로 처리한다. 회원 행보다 먼저 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from DemoLoginLock l")
    DemoLoginLock lock();
}
