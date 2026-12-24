package com.community.property.fund.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 分楼栋大修基金公示与平衡校验结果。
 * depositTotal/expenditureTotal 由流水重新汇总；balance 取 fund_accounts 台账值（无台账按 0）。
 * difference = depositTotal - expenditureTotal - balance；balanced = |difference| < 0.005。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BuildingFundVO {

    private Long buildingId;
    private String buildingName;
    private Long communityId;
    private String communityName;
    private BigDecimal depositTotal;
    private BigDecimal expenditureTotal;
    private BigDecimal balance;
    private BigDecimal difference;
    private boolean balanced;
    private int depositCount;
    private int expenditureCount;
    private LocalDateTime updatedAt;
}
