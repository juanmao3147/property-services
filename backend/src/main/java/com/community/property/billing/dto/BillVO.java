package com.community.property.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 账单展示对象，含关联的房屋/车位/业主信息与缴费记录。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BillVO {

    private Long id;
    private String billNo;
    private Long communityId;
    private String communityName;
    private Long ownerUserId;
    private String ownerName;
    private Long roomId;
    private String buildingName;
    private String roomNo;
    private Long parkingSpaceId;
    private String spaceNo;
    private String plateNumber;
    private String feeType;
    private String feeTypeLabel;
    private String period;
    private BigDecimal amount;
    private LocalDate dueDate;
    private String status;
    private String statusLabel;
    private LocalDateTime paidAt;
    private String description;
    private LocalDateTime generatedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private PaymentVO payment;
}
