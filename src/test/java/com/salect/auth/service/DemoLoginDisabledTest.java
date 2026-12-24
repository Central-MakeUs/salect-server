package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.salect.auth.dto.DemoLoginRequest;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 데모 로그인이 꺼졌거나 아이디가 틀리면 DB를 건드리지 않고 거절하는지 확인한다. */
class DemoLoginDisabledTest {

    private static final String PASSWORD = "test-only-password-0123456789";

    private final DemoAccountService demoAccountService = mock(DemoAccountService.class);

    @ParameterizedTest
    @CsvSource({"test-reviewer," + PASSWORD, "someone,wrong"})
    @DisplayName("꺼져 있으면 값이 맞든 틀리든 C003이다")
    void login_disabled_isNotFound(String loginId, String password) {
        assertRejected(false, new DemoLoginRequest(loginId, password), ErrorCode.ENTITY_NOT_FOUND);
    }

    @Test
    @DisplayName("아이디가 틀리면 DB 연결도 쓰지 않고 A008이다")
    void login_wrongId_doesNotTouchDatabase() {
        assertRejected(
                true,
                new DemoLoginRequest("someone", PASSWORD),
                ErrorCode.INVALID_DEMO_CREDENTIALS);
    }

    private void assertRejected(boolean enabled, DemoLoginRequest request, ErrorCode expected) {
        DemoLoginService service =
                new DemoLoginService(
                        new DemoLoginProperties(enabled, "test-reviewer", PASSWORD, "[]"),
                        demoAccountService);

        assertThatThrownBy(() -> service.login(request))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
        verifyNoInteractions(demoAccountService);
    }
}
