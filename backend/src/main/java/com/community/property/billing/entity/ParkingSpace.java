package com.community.property.billing.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 停车位。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParkingSpace {

    private Long id;
    private Long communityId;
    private Long buildingId;
    private String spaceNo;
    private Long ownerUserId;
    private String plateNumber;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
