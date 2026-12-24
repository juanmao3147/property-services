package com.community.property.fund.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 大修基金项目支出流水（fund_expenditures）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundExpenditure {

    private Long id;
    private Long communityId;
    private Long buildingId;
    private String projectName;
    private BigDecimal amount;
    private LocalDate expenseDate;
    private String supplier;
    private String description;
    private String voucherNo;
    private Long createdBy;
    private LocalDateTime createdAt;
}
