package com.community.property.community.dto;

import com.community.property.community.entity.Building;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BuildingVO {

    private Long id;
    private Long communityId;
    private String communityName;
    private String code;
    private String name;
    private Integer floors;
    private Integer totalUnits;
    private Long roomCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static BuildingVO from(Building building) {
        if (building == null) {
            return null;
        }
        return BuildingVO.builder()
                .id(building.getId())
                .communityId(building.getCommunityId())
                .communityName(building.getCommunityName())
                .code(building.getCode())
                .name(building.getName())
                .floors(building.getFloors())
                .totalUnits(building.getTotalUnits())
                .roomCount(building.getRoomCount() == null ? 0L : building.getRoomCount())
                .createdAt(building.getCreatedAt())
                .updatedAt(building.getUpdatedAt())
                .build();
    }
}
