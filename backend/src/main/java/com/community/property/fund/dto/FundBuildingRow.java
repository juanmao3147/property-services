package com.community.property.fund.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 楼栋大修基金聚合行：楼栋/小区名称 + 流水汇总（缴存、支出、笔数）+ 台账余额与更新时间。
 * 无台账记录的楼栋由 LEFT JOIN + COALESCE 按 0 处理。
 */
@Data
public class FundBuildingRow {

    private Long buildingId;
    private String buildingName;
    private Long communityId;
    private String communityName;
    private BigDecimal flowDepositTotal;
    private BigDecimal flowExpenditureTotal;
    private Integer depositCount;
    private Integer expenditureCount;
    private BigDecimal ledgerBalance;
    private LocalDateTime updatedAt;
}
