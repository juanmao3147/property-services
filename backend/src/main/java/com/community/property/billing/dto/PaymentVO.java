package com.community.property.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 缴费记录展示对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentVO {

    private Long id;
    private String paymentNo;
    private Long billId;
    private String billNo;
    private Long communityId;
    private String communityName;
    private Long ownerUserId;
    private String ownerName;
    private String feeType;
    private String feeTypeLabel;
    private String period;
    private BigDecimal amount;
    private String payMethod;
    private String payMethodLabel;
    private String status;
    private LocalDateTime paidAt;
    private String remark;
    private LocalDateTime createdAt;
}
