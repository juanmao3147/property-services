package com.community.property.audit.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLog {

    private Long id;
    private Long userId;
    private String username;
    private String operatorName;
    private String userRole;
    private String action;
    private String resourceType;
    private String resourceId;
    private String summary;
    private String detail;
    private String result;
    private String method;
    private String path;
    private String ip;
    private String userAgent;
    private LocalDateTime createdAt;
}
