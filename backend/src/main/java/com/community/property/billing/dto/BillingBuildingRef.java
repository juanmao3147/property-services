package com.community.property.billing.dto;

import lombok.Data;

/**
 * 楼栋引用信息（用于校验楼栋与小区归属）。
 * 注：类名带 Billing 前缀，避免 MyBatis type-aliases-package 按简单类名注册时与其他模块（如 fund）冲突。
 */
@Data
public class BillingBuildingRef {

    private Long id;
    private Long communityId;
    private String name;
}
