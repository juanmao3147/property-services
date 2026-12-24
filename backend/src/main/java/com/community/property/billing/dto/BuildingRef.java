package com.community.property.billing.dto;

import lombok.Data;

/**
 * 楼栋引用信息（用于校验楼栋与小区归属）。
 */
@Data
public class BuildingRef {

    private Long id;
    private Long communityId;
    private String name;
}
