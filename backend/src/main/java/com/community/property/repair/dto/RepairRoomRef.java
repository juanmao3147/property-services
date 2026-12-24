package com.community.property.repair.dto;

import lombok.Data;

/**
 * 提交报修时校验房屋归属所需的只读投影。
 */
@Data
public class RepairRoomRef {

    private Long id;
    private Long communityId;
    private Long buildingId;
    private String roomNo;
    private Long ownerUserId;
}
