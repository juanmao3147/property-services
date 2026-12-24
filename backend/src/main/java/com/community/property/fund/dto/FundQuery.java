package com.community.property.fund.dto;

import lombok.Data;

/**
 * 大修基金流水分页查询参数。
 * page 从 1 开始（默认 1）；size 默认 10、最大 100；communityId/buildingId 精确过滤；keyword 模糊匹配。
 */
@Data
public class FundQuery {

    private Integer page = 1;
    private Integer size = 10;
    private Long communityId;
    private Long buildingId;
    private String keyword;

    /**
     * 归一化分页与关键字，避免把非法分页参数传入 SQL。
     */
    public void normalize() {
        if (page == null || page < 1) {
            page = 1;
        }
        if (size == null || size < 1) {
            size = 10;
        }
        if (size > 100) {
            size = 100;
        }
        if (keyword != null) {
            keyword = keyword.trim();
            if (keyword.isEmpty()) {
                keyword = null;
            }
        }
    }

    public int getOffset() {
        int safePage = page == null || page < 1 ? 1 : page;
        int safeSize = size == null || size < 1 ? 10 : Math.min(size, 100);
        return (safePage - 1) * safeSize;
    }
}
