package com.salect.global.security;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * 로그인 없이 부르는 API가 큰 본문으로 메모리를 채우지 못하게 512KB까지만 읽는다. 넘으면 400(C001)이고, 응답은 {@link
 * com.salect.global.error.GlobalExceptionHandler}가 만든다.
 */
@RequiredArgsConstructor
class PublicApiBodyLimitFilter extends OncePerRequestFilter {

    private static final int MAX_BYTES = 512 * 1024;

    private final RequestMatcher publicApi;
    private final HandlerExceptionResolver resolver;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !publicApi.matches(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getContentLengthLong() > MAX_BYTES) {
            resolver.resolveException(
                    request, response, null, new BusinessException(ErrorCode.INVALID_INPUT_VALUE));
            return;
        }
        chain.doFilter(new LimitedRequest(request), response);
    }

    /** 길이를 알리지 않은 본문도 제한을 넘기 전까지만 읽게 한다. 넘으면 본문을 읽던 쪽에서 읽을 수 없는 요청(400)으로 끝난다. */
    private static final class LimitedRequest extends HttpServletRequestWrapper {

        private final ServletInputStream body;

        LimitedRequest(HttpServletRequest request) throws IOException {
            super(request);
            // 스트림을 먼저 꺼내 두면, 서버가 폼 파라미터를 만들려고 제한 없이 본문을 읽지 않는다
            this.body = new LimitedStream(request.getInputStream());
        }

        @Override
        public ServletInputStream getInputStream() {
            return body;
        }

        // 파일을 받는 공개 API는 없다. 원래 메서드는 이 스트림을 거치지 않고 본문을 읽는다
        @Override
        public Collection<Part> getParts() {
            return List.of();
        }

        @Override
        public Part getPart(String name) {
            return null;
        }
    }

    @RequiredArgsConstructor
    private static final class LimitedStream extends ServletInputStream {

        private final ServletInputStream source;
        private long count;

        @Override
        public int read() throws IOException {
            int value = source.read();
            if (value >= 0) {
                add(1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            // 제한을 넘는지 알 수 있게 한 바이트만 더 읽는다
            int read = source.read(buffer, offset, (int) Math.min(length, MAX_BYTES - count + 1));
            if (read > 0) {
                add(read);
            }
            return read;
        }

        private void add(int read) throws IOException {
            count += read;
            if (count > MAX_BYTES) {
                throw new IOException("본문이 너무 큽니다");
            }
        }

        @Override
        public boolean isFinished() {
            return source.isFinished();
        }

        @Override
        public boolean isReady() {
            return source.isReady();
        }

        @Override
        public void setReadListener(ReadListener listener) {
            source.setReadListener(listener);
        }
    }
}
