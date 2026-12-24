package com.community.property.community.dto;

import com.community.property.community.entity.Community;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommunityVO {

    private Long id;
    private String code;
    private String name;
    private String address;
    private String propertyCompany;
    private String contactPhone;
    private Long buildingCount;
    private Long roomCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static CommunityVO from(Community community) {
        if (community == null) {
            return null;
        }
        return CommunityVO.builder()
                .id(community.getId())
                .code(community.getCode())
                .name(community.getName())
                .address(community.getAddress())
                .propertyCompany(community.getPropertyCompany())
                .contactPhone(community.getContactPhone())
                .buildingCount(community.getBuildingCount() == null ? 0L : community.getBuildingCount())
                .roomCount(community.getRoomCount() == null ? 0L : community.getRoomCount())
                .createdAt(community.getCreatedAt())
                .updatedAt(community.getUpdatedAt())
                .build();
    }
}
