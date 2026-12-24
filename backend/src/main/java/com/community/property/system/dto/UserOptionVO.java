package com.community.property.system.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户下拉选项。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserOptionVO {

    private Long id;
    private String username;
    private String realName;
    private String phone;
    private Long communityId;
    private String communityName;
}
