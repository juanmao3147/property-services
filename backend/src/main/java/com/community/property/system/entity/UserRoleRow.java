package com.community.property.system.entity;

import lombok.Data;

/**
 * 批量查询用户角色时使用的行对象（避免列表 N+1）。
 */
@Data
public class UserRoleRow {

    private Long userId;
    private Long id;
    private String code;
    private String name;
    private String description;
}
