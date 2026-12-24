package com.community.property.appeal.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 诉求督办记录，对应 appeal_supervisions 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppealSupervision {

    private Long id;
    private Long appealId;
    private Long userId;
    private String userName;
    private String userRole;
    private String reason;
    private LocalDateTime createdAt;
}
