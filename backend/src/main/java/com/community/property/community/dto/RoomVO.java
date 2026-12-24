package com.community.property.community.dto;

import com.community.property.common.constant.LabelMaps;
import com.community.property.community.entity.Room;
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
public class RoomVO {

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
    private String occupancyLabel;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static RoomVO from(Room room) {
        if (room == null) {
            return null;
        }
        return RoomVO.builder()
                .id(room.getId())
                .communityId(room.getCommunityId())
                .communityName(room.getCommunityName())
                .buildingId(room.getBuildingId())
                .buildingName(room.getBuildingName())
                .roomNo(room.getRoomNo())
                .area(room.getArea())
                .ownerUserId(room.getOwnerUserId())
                .ownerName(room.getOwnerName())
                .ownerPhone(room.getOwnerPhone())
                .occupancyStatus(room.getOccupancyStatus())
                .occupancyLabel(LabelMaps.label(LabelMaps.OCCUPANCY, room.getOccupancyStatus()))
                .createdAt(room.getCreatedAt())
                .updatedAt(room.getUpdatedAt())
                .build();
    }
}
