package com.community.property.community.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 小区新增/修改请求（修改时未提供的字段保持原值）。
 */
@Data
public class CommunityRequest {

    @Size(max = 32, message = "小区编码长度不能超过32个字符")
    private String code;

    @Size(max = 100, message = "小区名称长度不能超过100个字符")
    private String name;

    @Size(max = 255, message = "小区地址长度不能超过255个字符")
    private String address;

    @Size(max = 100, message = "物业公司名称长度不能超过100个字符")
    private String propertyCompany;

    @Size(max = 30, message = "联系电话长度不能超过30个字符")
    private String contactPhone;
}
