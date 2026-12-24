package com.community.property.billing.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 新增收费标准请求。
 */
@Data
public class FeeStandardRequest {

    @NotNull(message = "小区不能为空")
    private Long communityId;

    @NotBlank(message = "收费类型不能为空")
    private String feeType;

    @NotBlank(message = "收费标准名称不能为空")
    @Size(max = 80, message = "收费标准名称不能超过80个字符")
    private String name;

    @NotNull(message = "单价不能为空")
    @DecimalMin(value = "0", inclusive = false, message = "单价必须大于0")
    @Digits(integer = 8, fraction = 2, message = "单价最多8位整数、2位小数")
    private BigDecimal unitPrice;

    @NotBlank(message = "计费单位不能为空")
    @Size(max = 30, message = "计费单位不能超过30个字符")
    private String unit;

    @NotNull(message = "生效日期不能为空")
    private LocalDate effectiveDate;

    private String status;
}
