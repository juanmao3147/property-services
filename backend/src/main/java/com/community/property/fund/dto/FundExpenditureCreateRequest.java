package com.community.property.fund.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 登记大修基金项目支出请求。communityId 由 buildingId 推导，不接受前端传值。
 */
@Data
public class FundExpenditureCreateRequest {

    @NotNull(message = "楼栋不能为空")
    private Long buildingId;

    @NotBlank(message = "项目名称不能为空")
    @Size(max = 150, message = "项目名称不能超过 150 个字符")
    private String projectName;

    @NotNull(message = "支出金额不能为空")
    @DecimalMin(value = "0.01", message = "支出金额必须大于 0")
    @Digits(integer = 12, fraction = 2, message = "支出金额最多 2 位小数且整数部分不超过 12 位")
    private BigDecimal amount;

    @NotNull(message = "支出日期不能为空")
    private LocalDate expenseDate;

    @Size(max = 150, message = "供应商不能超过 150 个字符")
    private String supplier;

    @Size(max = 500, message = "支出说明不能超过 500 个字符")
    private String description;

    @Size(max = 50, message = "凭证号不能超过 50 个字符")
    private String voucherNo;
}
