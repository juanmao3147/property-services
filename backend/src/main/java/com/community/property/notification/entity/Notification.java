package com.community.property.notification.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Notification {

    private Long id;
    private Long userId;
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
}
