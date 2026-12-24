package com.community.property.repair.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * repair_events 表实体：报修工单流转轨迹。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RepairEvent {

    private Long id;
    private Long repairId;
    private String eventType;
    private String description;
    private Long operatorId;
    private String operatorName;
    private String operatorRole;
    private LocalDateTime createdAt;
}
