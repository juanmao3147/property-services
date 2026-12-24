package com.community.property.fund.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 大修基金分楼栋余额台账（fund_accounts），一个楼栋一行。
 * 台账只能由缴存/支出登记在同一事务内更新，对账不会自动改账。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundAccount {

    private Long id;
    private Long communityId;
    private Long buildingId;
    private BigDecimal depositTotal;
    private BigDecimal expenditureTotal;
    private BigDecimal balance;
    private LocalDateTime updatedAt;
}
