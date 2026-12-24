package com.community.property.billing.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 账单生成候选源（房间物业费 / 停车位停车费），由 SQL 计算金额、幂等键与账单号。
 */
@Data
public class BillCandidate {

    private String feeType;
    private Long communityId;
    private Long ownerUserId;
    private Long roomId;
    private Long parkingSpaceId;
    private BigDecimal amount;
    private String sourceKey;
    private String billNo;
    private String description;
    private Boolean alreadyExists;
}
