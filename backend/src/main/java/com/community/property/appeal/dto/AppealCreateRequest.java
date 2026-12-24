package com.community.property.appeal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 提交便民诉求/投诉请求体：{ roomId, type, category, title, content, contactPhone }。
 */
@Data
public class AppealCreateRequest {

    @NotNull(message = "请选择房屋")
    private Long roomId;

    @NotBlank(message = "诉求类型不能为空")
    @Pattern(regexp = "^(APPEAL|COMPLAINT)$", message = "诉求类型不合法")
    private String type;

    @NotBlank(message = "诉求分类不能为空")
    @Size(max = 40, message = "诉求分类不能超过40个字符")
    private String category;

    @NotBlank(message = "标题不能为空")
    @Size(max = 120, message = "标题不能超过120个字符")
    private String title;

    @NotBlank(message = "内容不能为空")
    @Size(max = 2000, message = "内容不能超过2000个字符")
    private String content;

    @NotBlank(message = "联系电话不能为空")
    @Size(max = 20, message = "联系电话不能超过20个字符")
    @Pattern(regexp = "^[0-9+\\-() ]{6,20}$", message = "联系电话格式不正确")
    private String contactPhone;
}
