package com.community.property.billing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增 / 修改停车位请求（PUT 为全量字段）。
 */
@Data
public class ParkingSpaceRequest {

    @NotNull(message = "小区不能为空")
    private Long communityId;

    private Long buildingId;

    @NotBlank(message = "车位编号不能为空")
    @Size(max = 30, message = "车位编号不能超过30个字符")
    private String spaceNo;

    private Long ownerUserId;

    @Size(max = 20, message = "车牌号不能超过20个字符")
    private String plateNumber;

    private String status;
}
