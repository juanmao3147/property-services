package com.community.property.notification.dto;

import com.community.property.notification.entity.Notification;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationVO {

    private Long id;
    private String type;
    private String title;
    private String content;
    private String bizType;
    private Long bizId;
    private String link;
    private Boolean isRead;
    private LocalDateTime readAt;
    private String pushStatus;
    private LocalDateTime createdAt;

    public static NotificationVO from(Notification n) {
        return NotificationVO.builder()
                .id(n.getId())
                .type(n.getType())
                .title(n.getTitle())
                .content(n.getContent())
                .bizType(n.getBizType())
                .bizId(n.getBizId())
                .link(n.getLink())
                .isRead(Boolean.TRUE.equals(n.getIsRead()))
                .readAt(n.getReadAt())
                .pushStatus(n.getPushStatus())
                .createdAt(n.getCreatedAt())
                .build();
    }
}
