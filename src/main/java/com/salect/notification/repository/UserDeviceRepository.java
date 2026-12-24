package com.salect.notification.repository;

import com.salect.notification.domain.UserDevice;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserDeviceRepository extends JpaRepository<UserDevice, Long> {

    /** 기기를 이 회원의 것으로 저장한다. 이미 있으면 회원과 갱신 시각만 바꾼다. 같은 기기를 동시에 저장해도 오류가 나지 않는다. */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    insert into user_devices (user_id, fid, created_at, updated_at)
                    values (:userId, :fid, :now, :now)
                    on conflict (fid) do update
                    set user_id = excluded.user_id, updated_at = excluded.updated_at
                    """)
    void upsert(Long userId, String fid, Instant now);

    /**
     * fid를 뺀 이 회원의 기기를 최근에 갱신된 것부터 keep개만 남기고 지운다.
     *
     * <p>다른 회원이 가져가는 중인 기기는 어차피 빠지므로 기다리지 않고 건너뛴다. 기다리면 서로의 기기를 가져가는 두 요청이 교착된다.
     */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    delete from user_devices
                    where id = any (array(
                        select id from user_devices
                        where user_id = :userId and fid <> :fid
                        order by updated_at desc, id desc
                        offset :keep
                        for update skip locked))
                    """)
    void deleteOldest(Long userId, String fid, int keep);

    @Modifying
    @Query("delete from UserDevice d where d.fid = :fid and d.userId = :userId")
    void deleteByFid(Long userId, String fid);

    @Modifying
    @Query("delete from UserDevice d where d.userId = :userId")
    void deleteByUser(Long userId);
}
