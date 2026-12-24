package com.community.property.common.api;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * 统一分页响应。page 从 1 开始；size 默认 10，最大 100。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> {

    private List<T> list;
    private long total;
    private int page;
    private int size;
    private int pages;

    public static <T> PageResult<T> of(List<T> list, long total, int page, int size) {
        int safeSize = Math.max(size, 1);
        int pages = (int) ((total + safeSize - 1) / safeSize);
        return new PageResult<>(list == null ? Collections.emptyList() : list, total, Math.max(page, 1), safeSize, pages);
    }

    public static <T> PageResult<T> empty(int page, int size) {
        return of(Collections.emptyList(), 0, page, size);
    }
}
