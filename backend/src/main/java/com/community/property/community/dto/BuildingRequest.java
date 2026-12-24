package com.community.property.community.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 楼栋新增/修改请求（修改时未提供的字段保持原值）。
 */
@Data
public class BuildingRequest {

    private Long communityId;

    @Size(max = 32, message = "楼栋编码长度不能超过32个字符")
    private String code;

    @Size(max = 50, message = "楼栋名称长度不能超过50个字符")
    private String name;

    @Min(value = 1, message = "楼层数必须大于等于1")
    private Integer floors;

    @Min(value = 0, message = "总户数不能小于0")
    private Integer totalUnits;
}
