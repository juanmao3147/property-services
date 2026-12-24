package com.community.property.billing.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 收费标准（每个小区 + 收费类型唯一一条）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeeStandard {

    private Long id;
    private Long communityId;
    private String feeType;
    private String name;
    private BigDecimal unitPrice;
    private String unit;
    private LocalDate effectiveDate;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
