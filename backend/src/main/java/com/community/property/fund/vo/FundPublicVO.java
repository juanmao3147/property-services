package com.community.property.fund.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 大修基金公共公示 VO（无需登录）。
 * summary/deposits/expenditures 随 communityId、buildingId 过滤；buildings 始终为 communityId 范围内全部楼栋。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundPublicVO {

    private FundSummaryVO summary;
    private LocalDateTime checkedAt;
    private List<BuildingFundVO> buildings;
    private List<FundDepositVO> deposits;
    private List<FundExpenditureVO> expenditures;
}
