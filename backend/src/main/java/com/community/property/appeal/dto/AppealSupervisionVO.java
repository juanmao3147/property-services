package com.community.property.appeal.dto;

import com.community.property.appeal.entity.AppealSupervision;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 诉求督办记录，字段与 docs/API.md 7.2 一致。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppealSupervisionVO {

    private Long id;
    private Long userId;
    private String userName;
    private String userRole;
    private String reason;
    private LocalDateTime createdAt;

    public static AppealSupervisionVO from(AppealSupervision supervision) {
        if (supervision == null) {
            return null;
        }
        return AppealSupervisionVO.builder()
                .id(supervision.getId())
                .userId(supervision.getUserId())
                .userName(supervision.getUserName())
                .userRole(supervision.getUserRole())
                .reason(supervision.getReason())
                .createdAt(supervision.getCreatedAt())
                .build();
    }
}
