package com.community.property.repair.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class RepairCreateRequest {

    @NotNull(message = "房屋不能为空")
    private Long roomId;

    @NotBlank(message = "报修分类不能为空")
    @Size(max = 30, message = "报修分类长度不能超过 30 个字符")
    private String category;

    @NotBlank(message = "报修标题不能为空")
    @Size(max = 120, message = "报修标题长度不能超过 120 个字符")
    private String title;

    @NotBlank(message = "报修描述不能为空")
    @Size(max = 2000, message = "报修描述长度不能超过 2000 个字符")
    private String description;

    @NotBlank(message = "联系人不能为空")
    @Size(max = 50, message = "联系人长度不能超过 50 个字符")
    private String contactName;

    @NotBlank(message = "联系电话不能为空")
    @Size(max = 20, message = "联系电话长度不能超过 20 个字符")
    private String contactPhone;

    /** NORMAL 普通 / URGENT 紧急；缺省为 NORMAL。 */
    private String urgency;

    private List<String> images;
}
