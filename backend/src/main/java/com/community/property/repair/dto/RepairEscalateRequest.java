package com.community.property.repair.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RepairEscalateRequest {

    @Size(max = 500, message = "升级原因长度不能超过 500 个字符")
    private String reason;
}
