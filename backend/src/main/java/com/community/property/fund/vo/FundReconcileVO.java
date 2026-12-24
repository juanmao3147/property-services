package com.community.property.fund.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 大修基金对账结果：重新汇总流水后与 fund_accounts 台账比对，不自动改账。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundReconcileVO {

    private boolean balanced;
    private BigDecimal differenceTotal;
    private LocalDateTime checkedAt;
    private List<BuildingFundVO> buildings;
}
