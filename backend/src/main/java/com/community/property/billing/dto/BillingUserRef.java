package com.community.property.billing.dto;

import lombok.Data;

/**
 * 用户引用信息（用于校验业主存在且启用）。
 * 注：类名带 Billing 前缀，避免 MyBatis type-aliases-package 按简单类名注册时与其他模块冲突。
 */
@Data
public class BillingUserRef {

    private Long id;
    private String realName;
    private Integer status;
}
