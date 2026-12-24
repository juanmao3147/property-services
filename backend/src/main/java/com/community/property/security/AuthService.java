package com.community.property.security;

import com.community.property.common.exception.BusinessException;
import com.community.property.security.dto.AuthResponse;
import com.community.property.security.dto.LoginRequest;
import com.community.property.security.dto.UserVO;
import com.community.property.security.dto.WechatLoginRequest;
import com.community.property.system.entity.Role;
import com.community.property.system.entity.User;
import com.community.property.system.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final WeChatAuthService weChatAuthService;

    public AuthResponse login(LoginRequest request) {
        User user = userMapper.findByUsername(request.getUsername().trim());
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw BusinessException.unauthorized("用户名或密码错误");
        }
        if (!user.isActive()) {
            throw BusinessException.forbidden("账号已被停用，请联系系统管理员");
        }
        return issueToken(user);
    }

    public AuthResponse wechatLogin(WechatLoginRequest request) {
        User user = weChatAuthService.resolveOrRegister(request);
        return issueToken(user);
    }

    public UserVO me() {
        LoginUser current = SecurityUtils.currentUser();
        User user = userMapper.findById(current.getId());
        if (user == null) {
            throw BusinessException.unauthorized("登录用户不存在");
        }
        List<Role> roles = userMapper.findRolesByUserId(user.getId());
        return UserVO.from(user, roles);
    }

    private AuthResponse issueToken(User user) {
        List<Role> roles = userMapper.findRolesByUserId(user.getId());
        if (roles.isEmpty()) {
            throw BusinessException.forbidden("当前账号未分配任何角色，请联系系统管理员");
        }
        LocalDateTime now = LocalDateTime.now();
        userMapper.updateLastLogin(user.getId(), now);
        user.setLastLoginAt(now);
        List<String> roleCodes = roles.stream().map(Role::getCode).toList();
        String token = jwtService.generateToken(user.getId(), user.getUsername(), roleCodes);
        return AuthResponse.builder()
                .token(token)
                .tokenType("Bearer")
                .expiresIn(jwtService.getExpirationSeconds())
                .user(UserVO.from(user, roles))
                .build();
    }
}
