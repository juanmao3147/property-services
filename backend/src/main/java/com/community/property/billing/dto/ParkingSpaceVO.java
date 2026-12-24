package com.community.property.billing.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 停车位展示对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParkingSpaceVO {

    private Long id;
    private Long communityId;
    private String communityName;
    private Long buildingId;
    private String buildingName;
    private String spaceNo;
    private Long ownerUserId;
    private String ownerName;
    private String plateNumber;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
