package com.community.property.billing.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 月度账单生成请求。
 */
@Data
public class BillGenerateRequest {

    @NotBlank(message = "账期不能为空")
    private String period;

    private Long communityId;
}
