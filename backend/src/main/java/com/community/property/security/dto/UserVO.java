package com.community.property.security.dto;

import com.community.property.system.entity.Role;
import com.community.property.system.entity.User;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserVO {

    private Long id;
    private String username;
    private String realName;
    private String nickname;
    private String phone;
    private String email;
    private String avatarUrl;
    private Long communityId;
    private String communityName;
    private List<String> roles;
    private List<String> roleNames;
    private Integer status;
    private LocalDateTime lastLoginAt;
    private LocalDateTime createdAt;

    public static UserVO from(User user, List<Role> roles) {
        List<Role> safeRoles = roles == null ? List.of() : roles;
        return UserVO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .realName(user.getRealName())
                .nickname(user.getNickname())
                .phone(user.getPhone())
                .email(user.getEmail())
                .avatarUrl(user.getAvatarUrl())
                .communityId(user.getCommunityId())
                .communityName(user.getCommunityName())
                .roles(safeRoles.stream().map(Role::getCode).toList())
                .roleNames(safeRoles.stream().map(Role::getName).toList())
                .status(user.getStatus())
                .lastLoginAt(user.getLastLoginAt())
                .createdAt(user.getCreatedAt())
                .build();
    }
}
