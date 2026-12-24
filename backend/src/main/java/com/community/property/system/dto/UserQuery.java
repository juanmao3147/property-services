package com.community.property.system.dto;

import lombok.Data;

/**
 * 用户分页查询条件。
 */
@Data
public class UserQuery {

    private String keyword;
    private String role;
    private Long communityId;
    private Integer status;
    private int page = 1;
    private int size = 10;

    public int getSafePage() {
        return Math.max(page, 1);
    }

    public int getSafeSize() {
        if (size < 1) {
            return 10;
        }
        return Math.min(size, 100);
    }

    public int getOffset() {
        return (getSafePage() - 1) * getSafeSize();
    }
}
