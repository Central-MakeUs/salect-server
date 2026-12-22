package com.salect.global.common.response;

import java.util.List;
import org.springframework.data.domain.Page;

/** 목록 응답용 얇은 래퍼 (컨벤션 5.2). Page(PageImpl)를 그대로 반환하면 직렬화 구조가 Spring 버전마다 바뀔 수 있어 쓰지 않는다. */
public record PageResponse<T>(
        List<T> content, int page, int size, long totalElements, int totalPages, boolean last) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isLast());
    }
}
