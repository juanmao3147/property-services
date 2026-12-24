package com.community.property.appeal.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 便民诉求/投诉实体，对应 appeals 表；社区/楼栋/房号/业主姓名电话由 SQL join 回填。
 */
@Data
public class Appeal {

    private Long id;
    private String appealNo;
    private Long communityId;
    private String communityName;
    private Long buildingId;
    private String buildingName;
    private Long roomId;
    private String roomNo;
    private Long ownerUserId;
    private String ownerName;
    private String ownerPhone;
    private String contactPhone;
    private String type;
    private String category;
    private String title;
    private String content;
    private String status;
    private Long handlerId;
    private String handlerName;
    private String result;
    private LocalDateTime repliedAt;
    private LocalDateTime completedAt;
    private Integer superviseCount;
    private LocalDateTime lastSupervisedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
