package com.community.property.repair.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RepairRejectRequest {

    @NotBlank(message = "退回原因不能为空")
    @Size(max = 500, message = "退回原因长度不能超过 500 个字符")
    private String reason;
}
