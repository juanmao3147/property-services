package com.community.property.repair.dto;

import lombok.Data;

/**
 * 报修工单列表查询参数。ownerUserId 由服务端按数据权限注入，不接受前端伪造。
 */
@Data
public class RepairQuery {

    private Integer page;
    private Integer size;
    private String status;
    private String urgency;
    private String keyword;
    private Long communityId;
    private Boolean overdueOnly;
    private Long ownerUserId;

    public int getSafePage() {
        return page == null || page < 1 ? 1 : page;
    }

    public int getSafeSize() {
        if (size == null) {
            return 10;
        }
        return Math.min(Math.max(size, 1), 100);
    }

    public int getOffset() {
        return (getSafePage() - 1) * getSafeSize();
    }
}
