package com.community.property.community.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Room {

    private Long id;
    private Long communityId;
    private String communityName;
    private Long buildingId;
    private String buildingName;
    private String roomNo;
    private BigDecimal area;
    private Long ownerUserId;
    private String ownerName;
    private String ownerPhone;
    private String occupancyStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
