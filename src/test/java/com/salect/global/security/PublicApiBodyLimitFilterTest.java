package com.salect.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import com.salect.global.error.BusinessException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import java.io.IOException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** 본문을 어디까지 읽는지 확인한다. */
class PublicApiBodyLimitFilterTest {

    private static final int LIMIT = 512 * 1024;

    private final HandlerExceptionResolver resolver = mock(HandlerExceptionResolver.class);
    private final CountingStream body = new CountingStream();

    @Test
    @DisplayName("Content-Length가 512KB를 넘으면 본문을 읽지 않고 거절한다")
    void filter_declaredTooLarge_isRejectedWithoutReading() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        filter(true, LIMIT + 1L, chain);

        then(chain).should(never()).doFilter(any(), any());
        then(resolver)
                .should()
                .resolveException(any(), any(), eq(null), any(BusinessException.class));
        assertThat(body.count).isZero();
    }

    @Test
    @DisplayName("Content-Length가 없으면 512KB까지만 읽고, 더 있으면 오류를 낸다")
    void filter_unknownLength_stopsAtLimit() throws Exception {
        filter(
                true,
                -1,
                (request, response) ->
                        assertThatThrownBy(() -> request.getInputStream().readAllBytes())
                                .isInstanceOf(IOException.class));

        assertThat(body.count).isLessThanOrEqualTo(LIMIT + 1);
    }

    @Test
    @DisplayName("한 바이트씩 읽어도 정확히 512KB까지 읽을 수 있다")
    void filter_exactLimit_isReadable() throws Exception {
        filter(
                true,
                LIMIT,
                (request, response) -> {
                    for (int i = 0; i < LIMIT; i++) {
                        assertThat(request.getInputStream().read()).isEqualTo('x');
                    }
                    assertThatThrownBy(() -> request.getInputStream().read())
                            .isInstanceOf(IOException.class);
                });
    }

    @Test
    @DisplayName("공개 API가 아니면 요청을 그대로 넘긴다")
    void filter_otherApi_isUntouched() throws Exception {
        filter(
                false,
                LIMIT * 2L,
                (request, response) -> assertThat(request).isInstanceOf(LargeRequest.class));
    }

    private void filter(boolean isPublic, long contentLength, FilterChain chain) throws Exception {
        new PublicApiBodyLimitFilter(request -> isPublic, resolver)
                .doFilter(new LargeRequest(contentLength), new MockHttpServletResponse(), chain);
    }

    private final class LargeRequest extends MockHttpServletRequest {

        private final long contentLength;

        LargeRequest(long contentLength) {
            this.contentLength = contentLength;
        }

        @Override
        public long getContentLengthLong() {
            return contentLength;
        }

        @Override
        public ServletInputStream getInputStream() {
            return body;
        }
    }

    /** 제한의 두 배인 본문. */
    private static final class CountingStream extends ServletInputStream {

        private long count;

        @Override
        public int read() {
            if (count == LIMIT * 2L) {
                return -1;
            }
            count++;
            return 'x';
        }

        @Override
        public boolean isFinished() {
            return false;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener listener) {
            throw new UnsupportedOperationException();
        }
    }
}
