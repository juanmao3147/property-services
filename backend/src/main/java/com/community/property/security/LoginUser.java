package com.community.property.security;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 放入 SecurityContext 的当前登录用户。角色每次请求从数据库加载，
 * 角色变更/停用可立即生效。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginUser {

    private Long id;
    private String username;
    private String realName;
    private String nickname;
    private String phone;
    private String avatarUrl;
    private Long communityId;
    private String openid;
    private List<String> roles;

    public boolean hasRole(String roleCode) {
        return roles != null && roles.contains(roleCode);
    }

    public boolean hasAnyRole(String... roleCodes) {
        if (roles == null) {
            return false;
        }
        for (String role : roleCodes) {
            if (roles.contains(role)) {
                return true;
            }
        }
        return false;
    }
}
