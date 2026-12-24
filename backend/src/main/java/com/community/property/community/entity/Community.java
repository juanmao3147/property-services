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
public class Community {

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
}
