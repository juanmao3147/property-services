package com.community.property.community.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Building {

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
}
