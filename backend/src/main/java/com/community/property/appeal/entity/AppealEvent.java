package com.community.property.appeal.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 诉求办理轨迹，对应 appeal_events 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppealEvent {

    private Long id;
    private Long appealId;
    private String eventType;
    private String description;
    private Long operatorId;
    private String operatorName;
    private String operatorRole;
    private LocalDateTime createdAt;
}
