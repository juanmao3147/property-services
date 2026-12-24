package com.community.property.repair.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * repair_orders 表实体；末尾若干字段为查询时关联的展示字段，不参与写入。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RepairOrder {

    private Long id;
    private String orderNo;
    private Long communityId;
    private Long buildingId;
    private Long roomId;
    private Long ownerUserId;
    private String category;
    private String title;
    private String description;
    private String contactName;
    private String contactPhone;
    private String urgency;
    private String status;
    private String images;
    private Long acceptorId;
    private String acceptorName;
    private String workerName;
    private LocalDateTime assignedAt;
    private LocalDateTime acceptedAt;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private String repairResult;
    private String completeImages;
    private LocalDateTime confirmedAt;
    private Integer evaluationScore;
    private String evaluationComment;
    private LocalDateTime evaluatedAt;
    private Integer reworkCount;
    private String reworkReason;
    private LocalDateTime acceptDeadline;
    private LocalDateTime processDeadline;
    private Integer reminderCount;
    private Boolean escalated;
    private LocalDateTime escalatedAt;
    private Integer escalationLevel;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 关联查询字段：小区名称。 */
    private String communityName;
    /** 关联查询字段：楼栋名称。 */
    private String buildingName;
    /** 关联查询字段：房号。 */
    private String roomNo;
    /** 关联查询字段：业主姓名。 */
    private String ownerName;
    /** 关联查询字段：业主手机号。 */
    private String ownerPhone;
}
