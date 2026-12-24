package com.community.property.billing.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 缴费登记请求。
 */
@Data
public class PayRequest {

    @NotBlank(message = "缴费方式不能为空")
    private String payMethod;

    @Size(max = 255, message = "备注不能超过255个字符")
    private String remark;
}
