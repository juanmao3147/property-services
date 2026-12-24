package com.community.property.billing.dto;

import lombok.Data;

/**
 * 账单分页查询条件。
 */
@Data
public class BillQuery {

    private int page = 1;
    private int size = 10;
    private Long communityId;
    private String feeType;
    private String period;
    private String status;
    private String keyword;
    private Long ownerUserId;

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
