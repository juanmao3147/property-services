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
 * 登记大修基金缴存请求。communityId 由 buildingId 推导，不接受前端传值。
 */
@Data
public class FundDepositCreateRequest {

    @NotNull(message = "楼栋不能为空")
    private Long buildingId;

    @NotBlank(message = "缴存人不能为空")
    @Size(max = 50, message = "缴存人不能超过 50 个字符")
    private String depositorName;

    @Size(max = 30, message = "房号不能超过 30 个字符")
    private String roomNo;

    @NotNull(message = "缴存金额不能为空")
    @DecimalMin(value = "0.01", message = "缴存金额必须大于 0")
    @Digits(integer = 12, fraction = 2, message = "缴存金额最多 2 位小数且整数部分不超过 12 位")
    private BigDecimal amount;

    @NotNull(message = "缴存日期不能为空")
    private LocalDate depositDate;

    @Size(max = 50, message = "凭证号不能超过 50 个字符")
    private String voucherNo;

    @Size(max = 255, message = "备注不能超过 255 个字符")
    private String remark;
}
