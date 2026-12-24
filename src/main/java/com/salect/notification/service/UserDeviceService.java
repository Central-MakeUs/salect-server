package com.salect.notification.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.notification.domain.UserDevice;
import com.salect.notification.repository.UserDeviceRepository;
import com.salect.user.repository.UserRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원이 알림을 받을 기기를 등록하고 지운다. 회원 행부터 잠가 탈퇴와 같은 순서를 지킨다. */
@Service
@RequiredArgsConstructor
public class UserDeviceService {

    private final UserDeviceRepository userDeviceRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    /** 다른 회원의 기기였으면 이 회원으로 옮긴다. 한도를 넘으면 가장 오래전에 갱신된 기기를 지운다. */
    @Transactional
    public void register(Long userId, String fid) {
        // 탈퇴한 뒤에도 Access Token은 만료될 때까지 통과한다
        userRepository
                .findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        userDeviceRepository.upsert(userId, fid, clock.instant());
        // 서버마다 시계가 조금씩 달라도 방금 등록한 기기는 지우지 않도록 빼고 센다
        userDeviceRepository.deleteOldest(userId, fid, UserDevice.MAX_PER_USER - 1);
    }

    /** 이 회원의 기기가 아니거나 이미 없으면 아무 일도 하지 않는다. */
    @Transactional
    public void unregister(Long userId, String fid) {
        // 잠그지 않으면 아직 커밋되지 않은 등록을 보지 못해 기기가 남는다
        userRepository
                .findByIdForShare(userId)
                .ifPresent(user -> userDeviceRepository.deleteByFid(userId, fid));
    }

    /** 탈퇴하는 회원의 기기를 모두 지운다. */
    @Transactional
    public void deleteAll(Long userId) {
        userDeviceRepository.deleteByUser(userId);
    }
}
