package com.community.property.community.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 房屋新增/修改请求。
 * buildingId / roomNo / area 新增时必填、修改时未提供保持原值；
 * ownerUserId 显式传 null 表示清空业主；occupancyStatus 新增默认 OCCUPIED，修改未提供保持原值。
 */
@Data
public class RoomRequest {

    private Long buildingId;

    @Size(max = 30, message = "房号长度不能超过30个字符")
    private String roomNo;

    @DecimalMin(value = "0.01", message = "房屋面积必须大于0")
    @Digits(integer = 6, fraction = 2, message = "房屋面积最多保留2位小数")
    private BigDecimal area;

    private Long ownerUserId;

    @JsonIgnore
    private boolean ownerUserIdPresent;

    private String occupancyStatus;

    @JsonSetter("ownerUserId")
    public void setOwnerUserId(Long ownerUserId) {
        this.ownerUserId = ownerUserId;
        this.ownerUserIdPresent = true;
    }
}
