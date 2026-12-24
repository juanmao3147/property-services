package com.community.property.audit.dto;

import lombok.Data;

@Data
public class AuditLogQuery {

    private String keyword;
    private String action;
    private String resourceType;
    private String result;
    private Long userId;
    private String startDate;
    private String endDate;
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
