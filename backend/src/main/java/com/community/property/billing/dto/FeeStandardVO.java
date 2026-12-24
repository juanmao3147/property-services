package com.community.property.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 收费标准展示对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeeStandardVO {

    private Long id;
    private Long communityId;
    private String communityName;
    private String feeType;
    private String feeTypeLabel;
    private String name;
    private BigDecimal unitPrice;
    private String unit;
    private LocalDate effectiveDate;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
