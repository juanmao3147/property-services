package com.community.property.community.dto;

import lombok.Data;

/**
 * 房屋分页查询条件。
 */
@Data
public class RoomQuery {

    private Long communityId;
    private Long buildingId;
    private String keyword;
    private Long ownerUserId;
    private String occupancyStatus;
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
