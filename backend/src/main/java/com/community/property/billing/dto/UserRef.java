package com.community.property.billing.dto;

import lombok.Data;

/**
 * 用户引用信息（用于校验业主存在且启用）。
 */
@Data
public class UserRef {

    private Long id;
    private String realName;
    private Integer status;
}
