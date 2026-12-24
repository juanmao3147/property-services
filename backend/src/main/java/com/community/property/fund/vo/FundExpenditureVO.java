package com.community.property.fund.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 大修基金项目支出流水 VO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundExpenditureVO {

    private Long id;
    private Long communityId;
    private String communityName;
    private Long buildingId;
    private String buildingName;
    private String projectName;
    private BigDecimal amount;
    private LocalDate expenseDate;
    private String supplier;
    private String description;
    private String voucherNo;
    private String createdByName;
    private LocalDateTime createdAt;
}
