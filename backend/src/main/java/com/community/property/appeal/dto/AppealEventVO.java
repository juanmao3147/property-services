package com.community.property.appeal.dto;

import com.community.property.appeal.entity.AppealEvent;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 诉求办理轨迹节点，字段与 docs/API.md 7.2 一致。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppealEventVO {

    private Long id;
    private String eventType;
    private String description;
    private Long operatorId;
    private String operatorName;
    private String operatorRole;
    private LocalDateTime createdAt;

    public static AppealEventVO from(AppealEvent event) {
        if (event == null) {
            return null;
        }
        return AppealEventVO.builder()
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
