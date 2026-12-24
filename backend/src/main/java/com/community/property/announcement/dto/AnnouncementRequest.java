package com.community.property.announcement.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 公告新增/修改请求。新增时 communityId/category/title/content 必填；
 * 修改时未提供的字段保持原值（status 未提供时保持原状态）。
 */
@Data
public class AnnouncementRequest {

    private Long communityId;
    private String category;

    @Size(max = 150, message = "公告标题长度不能超过150个字符")
    private String title;

    private String content;
    private Boolean isPinned;
    private String status;
}
