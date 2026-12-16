package com.ssafy.hotelpms.common.response;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

// 페이지 목록 응답 형식(API 명세 0.6)
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    public static <S, T> PageResponse<T> from(Page<S> page, Function<List<S>, List<T>> converter) {
        return new PageResponse<>(converter.apply(page.getContent()), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
