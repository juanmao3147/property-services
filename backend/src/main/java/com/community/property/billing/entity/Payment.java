package com.community.property.billing.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 缴费记录（一张账单最多一条成功缴费记录）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Payment {

    private Long id;
    private String paymentNo;
    private Long billId;
    private Long ownerUserId;
    private BigDecimal amount;
    private String payMethod;
    private String status;
    private LocalDateTime paidAt;
    private String remark;
    private LocalDateTime createdAt;
}
