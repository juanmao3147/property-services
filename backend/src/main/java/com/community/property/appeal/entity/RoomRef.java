package com.community.property.appeal.entity;

import lombok.Data;

/**
 * 提交诉求时校验房屋归属所需的最小房屋信息。
 */
@Data
public class RoomRef {

    private Long id;
    private Long communityId;
    private Long buildingId;
    private Long ownerUserId;
}
