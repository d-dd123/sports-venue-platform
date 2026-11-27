package com.sportsvenue.venue.shared.dto;

import java.util.List;

/**
 * 统一分页响应包装，对应 OpenAPI 分页结构（items, page, pageSize, total）。
 */
public record PageResult<T>(
        List<T> items,
        long page,
        long pageSize,
        long total
) {

    public PageResult {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
