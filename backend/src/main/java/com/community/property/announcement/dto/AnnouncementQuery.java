package com.community.property.announcement.dto;

import lombok.Data;

/**
 * 公告分页查询条件。
 */
@Data
public class AnnouncementQuery {

    private Long communityId;
    private String category;
    private String keyword;
    private String status;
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
