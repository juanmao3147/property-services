package com.community.property.appeal.dto;

import lombok.Data;

/**
 * 诉求列表查询参数：page/size/type/category/status/keyword/communityId。
 */
@Data
public class AppealQuery {

    private String type;
    private String category;
    private String status;
    private String keyword;
    private Long communityId;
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

    public long getOffset() {
        return (long) (getSafePage() - 1) * getSafeSize();
    }
}
