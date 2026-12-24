package com.community.property.fund.dto;

import lombok.Data;

/**
 * 楼栋基础信息（登记流水时用于推导 communityId 与返回名称）。
 */
@Data
public class BuildingRef {

    private Long id;
    private Long communityId;
    private String communityName;
    private String buildingName;
}
