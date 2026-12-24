package com.community.property.repair.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 报修工单视图对象，字段与 docs/API.md 第 6.2 节保持一致。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RepairVO {

    private Long id;
    private String orderNo;
    private Long communityId;
    private String communityName;
    private Long buildingId;
    private String buildingName;
    private Long roomId;
    private String roomNo;
    private Long ownerUserId;
    private String ownerName;
    private String ownerPhone;
    private String category;
    private String title;
    private String description;
    private String contactName;
    private String contactPhone;
    private String urgency;
    private String urgencyLabel;
    private String status;
    private String statusLabel;
    private List<String> images;
    private Long acceptorId;
    private String acceptorName;
    private String workerName;
    private LocalDateTime assignedAt;
    private LocalDateTime acceptedAt;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private String repairResult;
    private List<String> completeImages;
    private LocalDateTime confirmedAt;
    private Integer evaluationScore;
    private String evaluationComment;
    private LocalDateTime evaluatedAt;
    private Integer reworkCount;
    private String reworkReason;
    private LocalDateTime acceptDeadline;
    private LocalDateTime processDeadline;
    private Integer reminderCount;
    private boolean escalated;
    private LocalDateTime escalatedAt;
    private Integer escalationLevel;
    private boolean overdue;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Builder.Default
    private List<RepairEventVO> events = new ArrayList<>();
}
