package com.community.property.repair.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RepairAcceptRequest {

    /** 维修人员姓名；不传时默认为当前操作人姓名。 */
    @Size(max = 50, message = "维修人员姓名长度不能超过 50 个字符")
    private String workerName;
}
