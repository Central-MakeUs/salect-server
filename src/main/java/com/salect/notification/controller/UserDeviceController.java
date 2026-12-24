package com.salect.notification.controller;

import com.salect.notification.dto.DeviceRegisterRequest;
import com.salect.notification.service.UserDeviceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class UserDeviceController implements UserDeviceApiDocs {

    private final UserDeviceService userDeviceService;

    @Override
    @PutMapping("/api/v1/users/me/devices")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void registerDevice(
            @AuthenticationPrincipal Long userId,
            @RequestBody @Valid DeviceRegisterRequest request) {
        userDeviceService.register(userId, request.fid());
    }
}
