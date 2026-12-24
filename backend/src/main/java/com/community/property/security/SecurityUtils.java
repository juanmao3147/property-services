package com.community.property.security;

import com.community.property.common.exception.BusinessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;

/**
 * 获取当前登录用户的静态工具。所有业务模块均可直接使用。
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static LoginUser currentUserOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof LoginUser loginUser) {
            return loginUser;
        }
        return null;
    }

    public static LoginUser currentUser() {
        LoginUser loginUser = currentUserOrNull();
        if (loginUser == null) {
            throw BusinessException.unauthorized("未登录或登录状态已失效");
        }
        return loginUser;
    }

    public static Long currentUserId() {
        return currentUser().getId();
    }

    public static List<String> currentRoles() {
        LoginUser user = currentUserOrNull();
        return user == null || user.getRoles() == null ? Collections.emptyList() : user.getRoles();
    }

    public static boolean hasRole(String roleCode) {
        return currentRoles().contains(roleCode);
    }

    public static boolean isAdmin() {
        return hasRole("ADMIN");
    }
}
