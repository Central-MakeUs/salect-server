package com.salect.appversion.repository;

import com.salect.appversion.domain.AppPlatform;
import com.salect.appversion.domain.AppVersion;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AppVersionRepository extends JpaRepository<AppVersion, Long> {

    Optional<AppVersion> findByPlatform(AppPlatform platform);

    /** 플랫폼의 값을 저장한다. 이미 있으면 값과 갱신 시각만 바꾼다. 같은 플랫폼을 동시에 저장해도 오류가 나지 않는다. */
    @Modifying
    @Query(
            nativeQuery = true,
            value =
                    """
                    insert into app_versions
                        (platform, minimum_version, latest_version, store_url, created_at, updated_at)
                    values (:platform, :minimumVersion, :latestVersion, :storeUrl, :now, :now)
                    on conflict (platform) do update
                    set minimum_version = excluded.minimum_version,
                        latest_version = excluded.latest_version,
                        store_url = excluded.store_url,
                        updated_at = excluded.updated_at
                    """)
    void upsert(
            String platform,
            String minimumVersion,
            String latestVersion,
            String storeUrl,
            Instant now);
}
