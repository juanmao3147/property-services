package com.community.property.appeal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 反馈诉求处理结果请求体：{ result }。
 */
@Data
public class AppealReplyRequest {

    @NotBlank(message = "处理结果不能为空")
    @Size(max = 1000, message = "处理结果不能超过1000个字符")
    private String result;
}
