package com.community.property.billing.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 月度费用账单。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Bill {

    private Long id;
    private String billNo;
    private Long communityId;
    private Long ownerUserId;
    private Long roomId;
    private Long parkingSpaceId;
    private String feeType;
    private String period;
    private BigDecimal amount;
    private LocalDate dueDate;
    private String status;
    private LocalDateTime paidAt;
    private String description;
    private String sourceKey;
    private LocalDateTime generatedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
