package com.community.property.fund.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 大修基金缴存流水 VO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FundDepositVO {

    private Long id;
    private Long communityId;
    private String communityName;
    private Long buildingId;
    private String buildingName;
    private String depositorName;
    private String roomNo;
    private BigDecimal amount;
    private LocalDate depositDate;
    private String voucherNo;
    private String remark;
    private String createdByName;
    private LocalDateTime createdAt;
}
