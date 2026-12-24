package com.community.property.repair.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class RepairCompleteRequest {

    @NotBlank(message = "维修结果不能为空")
    @Size(max = 2000, message = "维修结果长度不能超过 2000 个字符")
    private String repairResult;

    private List<String> completeImages;
}
