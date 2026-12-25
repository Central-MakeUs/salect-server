package com.salect.event.repository;

import com.salect.event.domain.Event;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EventRepository extends JpaRepository<Event, Long> {

    /** 이 코드의 행사가 없을 때만 넣는다. 같은 행사를 넣는 다른 트랜잭션이 있으면 끝날 때까지 기다리고, 오류는 나지 않는다. */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    insert into events (code, name, starts_at, ends_at, created_at, updated_at)
                    values (:code, :name, :startsAt, :endsAt, :now, :now)
                    on conflict (code) do nothing
                    """)
    void insertIfAbsent(String code, String name, Instant startsAt, Instant endsAt, Instant now);

    /** 이 트랜잭션이 끝날 때까지 같은 행사를 고치는 요청이 기다리게 잠근다. {@link #insertIfAbsent}를 먼저 불러야 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.code = :code")
    Event getByCodeForUpdate(String code);
}
