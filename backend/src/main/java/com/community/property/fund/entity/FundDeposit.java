package com.community.property.fund.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 大修基金缴存流水（fund_deposits）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundDeposit {

    private Long id;
    private Long communityId;
    private Long buildingId;
    private String depositorName;
    private String roomNo;
    private BigDecimal amount;
    private LocalDate depositDate;
    private String voucherNo;
    private String remark;
    private Long createdBy;
    private LocalDateTime createdAt;
}
