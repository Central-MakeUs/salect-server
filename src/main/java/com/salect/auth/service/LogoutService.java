package com.salect.auth.service;

import com.salect.notification.service.UserDeviceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 로그아웃. 이 기기의 로그인을 끝내고, 알림 받을 기기에서도 뺀다. */
@Service
@RequiredArgsConstructor
public class LogoutService {

    private final TokenService tokenService;
    private final UserDeviceService userDeviceService;

    /** fid가 null이면 로그인만 끝낸다. 토큰이 이미 없어도 기기는 뺀다. */
    // 탈퇴와 같이 토큰, 기기 순서로 지운다. 반대로 하면 기기 행을 잡은 채 토큰을 기다릴 수 있다
    @Transactional
    public void logout(Long userId, String refreshToken, String fid) {
        tokenService.logout(userId, refreshToken);
        if (fid != null) {
            userDeviceService.unregister(userId, fid);
        }
    }
}
