package com.community.property.repair.dto;

import com.community.property.repair.entity.RepairEvent;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RepairEventVO {

    private Long id;
    private String eventType;
    private String description;
    private Long operatorId;
    private String operatorName;
    private String operatorRole;
    private LocalDateTime createdAt;

    public static RepairEventVO from(RepairEvent event) {
        if (event == null) {
            return null;
        }
        return RepairEventVO.builder()
                .id(event.getId())
                .eventType(event.getEventType())
                .description(event.getDescription())
                .operatorId(event.getOperatorId())
                .operatorName(event.getOperatorName())
                .operatorRole(event.getOperatorRole())
                .createdAt(event.getCreatedAt())
                .build();
    }
}
