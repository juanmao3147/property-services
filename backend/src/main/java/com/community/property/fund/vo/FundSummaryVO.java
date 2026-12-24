package com.community.property.fund.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 大修基金汇总口径：缴存合计 - 支出合计 = 台账余额（balance 取台账值）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundSummaryVO {

    private BigDecimal depositTotal;
    private BigDecimal expenditureTotal;
    private BigDecimal balance;
    private BigDecimal difference;
    private boolean balanced;
    private int depositCount;
    private int expenditureCount;
}
