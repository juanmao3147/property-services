package com.community.property.appeal.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 督办诉求请求体：{ reason? }。
 */
@Data
public class AppealSuperviseRequest {

    @Size(max = 500, message = "督办原因不能超过500个字符")
    private String reason;
}
