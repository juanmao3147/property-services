package com.community.property.system.service;

import com.community.property.common.api.PageResult;
import com.community.property.common.constant.RoleCodes;
import com.community.property.common.exception.BusinessException;
import com.community.property.security.LoginUser;
import com.community.property.security.SecurityUtils;
import com.community.property.security.dto.UserVO;
import com.community.property.system.dto.ProfileUpdateRequest;
import com.community.property.system.dto.ResetPasswordRequest;
import com.community.property.system.dto.RoleVO;
import com.community.property.system.dto.UserCreateRequest;
import com.community.property.system.dto.UserOptionVO;
import com.community.property.system.dto.UserQuery;
import com.community.property.system.dto.UserUpdateRequest;
import com.community.property.system.entity.Role;
import com.community.property.system.entity.User;
import com.community.property.system.entity.UserRoleRow;
import com.community.property.system.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用户与角色管理（system 模块扩展）。
 * 认证相关查询仍复用 UserMapper 中既有方法，行为保持不变。
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private static final String ADMIN = RoleCodes.ADMIN;

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public PageResult<UserVO> page(UserQuery query) {
        query.setKeyword(trimToNull(query.getKeyword()));
        query.setRole(trimToNull(query.getRole()));
        List<User> users = userMapper.selectUserPage(query);
        long total = userMapper.countUserPage(query);
        Map<Long, List<Role>> rolesByUser = loadRoles(users);
        List<UserVO> list = users.stream()
                .map(user -> UserVO.from(user, rolesByUser.getOrDefault(user.getId(), List.of())))
                .toList();
        return PageResult.of(list, total, query.getSafePage(), query.getSafeSize());
    }

    public List<UserOptionVO> options(String role, Long communityId) {
        return userMapper.selectUserOptions(trimToNull(role), communityId);
    }

    public List<RoleVO> roles() {
        return userMapper.findAllRoles().stream().map(RoleVO::from).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public UserVO create(UserCreateRequest request) {
        String username = requireText(request.getUsername(), "用户名不能为空");
        String realName = requireText(request.getRealName(), "姓名不能为空");
        String password = request.getPassword();
        if (password == null || password.isBlank()) {
            throw BusinessException.badRequest("密码不能为空");
        }
        List<Role> roles = resolveRoles(request.getRoleCodes());
        validateCommunity(request.getCommunityId());
        int status = request.getStatus() == null ? 1 : request.getStatus();
        if (status != 0 && status != 1) {
            throw BusinessException.badRequest("状态只能为0或1");
        }
        if (userMapper.countByUsername(username) > 0) {
            throw BusinessException.conflict("用户名已存在");
        }
        User user = User.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(password))
                .nickname(trimToNull(request.getNickname()))
                .realName(realName)
                .phone(trimToNull(request.getPhone()))
                .email(trimToNull(request.getEmail()))
                .avatarUrl(trimToNull(request.getAvatarUrl()))
                .openid(null)
                .communityId(request.getCommunityId())
                .status(status)
                .build();
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("用户名已存在");
        }
        for (Role role : roles) {
            userMapper.insertUserRole(user.getId(), role.getId());
        }
        return toUserVO(user.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public UserVO update(Long id, UserUpdateRequest request) {
        User existing = userMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("用户不存在");
        }
        LoginUser current = SecurityUtils.currentUser();
        List<Role> existingRoles = userMapper.findRolesByUserId(id);
        Set<String> existingCodes = existingRoles.stream().map(Role::getCode).collect(Collectors.toSet());

        List<Role> effectiveRoles = request.getRoleCodes() == null
                ? existingRoles
                : resolveRoles(request.getRoleCodes());
        Set<String> effectiveCodes = effectiveRoles.stream().map(Role::getCode).collect(Collectors.toSet());
        int existingStatus = existing.getStatus() == null ? 1 : existing.getStatus();
        int effectiveStatus = request.getStatus() == null ? existingStatus : request.getStatus();
        if (effectiveStatus != 0 && effectiveStatus != 1) {
            throw BusinessException.badRequest("状态只能为0或1");
        }

        boolean self = current.getId().equals(id);
        if (self && effectiveStatus == 0) {
            throw BusinessException.badRequest("不能停用当前登录的管理员自己");
        }
        if (self && existingCodes.contains(ADMIN) && !effectiveCodes.contains(ADMIN)) {
            throw BusinessException.badRequest("不能移除自己的管理员角色");
        }

        boolean wasEnabledAdmin = existingStatus == 1 && existingCodes.contains(ADMIN);
        boolean willBeEnabledAdmin = effectiveStatus == 1 && effectiveCodes.contains(ADMIN);
        if (wasEnabledAdmin && !willBeEnabledAdmin) {
            // 锁定启用管理员集合后再判断，避免并发下同时移除最后一名管理员。
            List<Long> enabledAdminIds = userMapper.lockEnabledAdminIds();
            if (enabledAdminIds.size() <= 1 && enabledAdminIds.contains(id)) {
                throw BusinessException.badRequest("系统必须至少保留一名启用状态的管理员");
            }
        }

        User updated = User.builder()
                .id(id)
                .realName(existing.getRealName())
                .nickname(existing.getNickname())
                .phone(existing.getPhone())
                .email(existing.getEmail())
                .avatarUrl(existing.getAvatarUrl())
                .communityId(existing.getCommunityId())
                .status(existingStatus)
                .build();
        if (request.isRealNamePresent()) {
            updated.setRealName(requireText(request.getRealName(), "姓名不能为空"));
        }
        if (request.isNicknamePresent()) {
            updated.setNickname(trimToNull(request.getNickname()));
        }
        if (request.isPhonePresent()) {
            updated.setPhone(trimToNull(request.getPhone()));
        }
        if (request.isEmailPresent()) {
            updated.setEmail(trimToNull(request.getEmail()));
        }
        if (request.isAvatarUrlPresent()) {
            updated.setAvatarUrl(trimToNull(request.getAvatarUrl()));
        }
        if (request.isCommunityIdPresent()) {
            validateCommunity(request.getCommunityId());
            updated.setCommunityId(request.getCommunityId());
        }
        updated.setStatus(effectiveStatus);

        userMapper.updateUser(updated);
        if (request.getRoleCodes() != null) {
            userMapper.deleteUserRoles(id);
            for (Role role : effectiveRoles) {
                userMapper.insertUserRole(id, role.getId());
            }
        }
        return toUserVO(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Long id, ResetPasswordRequest request) {
        User existing = userMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("用户不存在");
        }
        String newPassword = request.getNewPassword();
        if (newPassword == null || newPassword.isBlank()) {
            throw BusinessException.badRequest("新密码不能为空");
        }
        userMapper.updatePassword(id, passwordEncoder.encode(newPassword));
    }

    @Transactional(rollbackFor = Exception.class)
    public UserVO updateMe(ProfileUpdateRequest request) {
        Long currentUserId = SecurityUtils.currentUserId();
        User existing = userMapper.findById(currentUserId);
        if (existing == null) {
            throw BusinessException.unauthorized("登录用户不存在");
        }
        User updated = User.builder()
                .id(existing.getId())
                .realName(existing.getRealName())
                .nickname(existing.getNickname())
                .phone(existing.getPhone())
                .email(existing.getEmail())
                .avatarUrl(existing.getAvatarUrl())
                .communityId(existing.getCommunityId())
                .status(existing.getStatus())
                .build();
        if (request.isRealNamePresent()) {
            updated.setRealName(requireText(request.getRealName(), "姓名不能为空"));
        }
        if (request.isNicknamePresent()) {
            updated.setNickname(trimToNull(request.getNickname()));
        }
        if (request.isPhonePresent()) {
            updated.setPhone(trimToNull(request.getPhone()));
        }
        if (request.isEmailPresent()) {
            updated.setEmail(trimToNull(request.getEmail()));
        }
        if (request.isAvatarUrlPresent()) {
            updated.setAvatarUrl(trimToNull(request.getAvatarUrl()));
        }
        userMapper.updateUser(updated);
        return toUserVO(currentUserId);
    }

    private UserVO toUserVO(Long userId) {
        User user = userMapper.findById(userId);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        return UserVO.from(user, userMapper.findRolesByUserId(userId));
    }

    private Map<Long, List<Role>> loadRoles(List<User> users) {
        if (users == null || users.isEmpty()) {
            return Map.of();
        }
        List<Long> userIds = users.stream().map(User::getId).toList();
        List<UserRoleRow> rows = userMapper.findRolesByUserIds(userIds);
        Map<Long, List<Role>> result = new LinkedHashMap<>();
        for (UserRoleRow row : rows) {
            Role role = Role.builder()
                    .id(row.getId())
                    .code(row.getCode())
                    .name(row.getName())
                    .description(row.getDescription())
                    .build();
            result.computeIfAbsent(row.getUserId(), key -> new ArrayList<>()).add(role);
        }
        return result;
    }

    private List<Role> resolveRoles(List<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            throw BusinessException.badRequest("角色不能为空");
        }
        Set<String> codes = new LinkedHashSet<>();
        for (String raw : roleCodes) {
            if (raw == null || raw.isBlank()) {
                throw BusinessException.badRequest("存在无效的角色编码");
            }
            codes.add(raw.trim());
        }
        Map<String, Role> allByCode = new LinkedHashMap<>();
        for (Role role : userMapper.findAllRoles()) {
            allByCode.put(role.getCode(), role);
        }
        List<Role> result = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String code : codes) {
            Role role = allByCode.get(code);
            if (role == null) {
                missing.add(code);
            } else {
                result.add(role);
            }
        }
        if (!missing.isEmpty()) {
            throw BusinessException.badRequest("存在无效的角色编码：" + String.join("、", missing));
        }
        return result;
    }

    private void validateCommunity(Long communityId) {
        if (communityId != null && userMapper.countCommunityById(communityId) == 0) {
            throw BusinessException.badRequest("所选小区不存在");
        }
    }

    private String requireText(String value, String message) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw BusinessException.badRequest(message);
        }
        return trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
