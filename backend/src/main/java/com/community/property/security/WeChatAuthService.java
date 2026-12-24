package com.community.property.security;

import com.community.property.common.constant.RoleCodes;
import com.community.property.common.exception.BusinessException;
import com.community.property.security.dto.WechatLoginRequest;
import com.community.property.system.entity.User;
import com.community.property.system.mapper.UserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

/**
 * 微信授权登录：真实环境调用 jscode2session；演示/测试环境使用 mock code 映射种子账号。
 *
 * 开启真实模式：WECHAT_MOCK_ENABLED=false，并配置 WECHAT_APP_ID / WECHAT_APP_SECRET。
 */
@Slf4j
@Service
public class WeChatAuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final boolean mockEnabled;
    private final String appId;
    private final String appSecret;
    private final Long defaultCommunityId;
    private final RestClient restClient;

    public WeChatAuthService(UserMapper userMapper,
                             PasswordEncoder passwordEncoder,
                             @Value("${app.wechat.mock-enabled:true}") boolean mockEnabled,
                             @Value("${app.wechat.app-id:}") String appId,
                             @Value("${app.wechat.app-secret:}") String appSecret,
                             @Value("${app.wechat.default-community-id:1}") Long defaultCommunityId) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.mockEnabled = mockEnabled;
        this.appId = appId;
        this.appSecret = appSecret;
        this.defaultCommunityId = defaultCommunityId;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(8000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public boolean isMockEnabled() {
        return mockEnabled;
    }

    /**
     * 根据微信登录 code 找到或注册用户（真实模式自动注册为业主）。
     */
    public User resolveOrRegister(WechatLoginRequest request) {
        String openid;
        if (mockEnabled) {
            openid = resolveMockOpenid(request.getCode());
        } else {
            openid = exchangeCodeForOpenid(request.getCode());
        }
        User user = userMapper.findByOpenid(openid);
        if (user != null) {
            if (!user.isActive()) {
                throw BusinessException.forbidden("账号已被停用，请联系物业管理员");
            }
            return user;
        }
        if (mockEnabled) {
            throw BusinessException.badRequest("无效的演示登录凭证，请使用 demo-owner / demo-staff / demo-admin");
        }
        return registerWechatOwner(openid, request);
    }

    private String resolveMockOpenid(String code) {
        if (code == null) {
            throw BusinessException.badRequest("微信登录凭证不能为空");
        }
        String normalized = code.trim();
        return switch (normalized) {
            case "demo-owner", "mock-owner" -> "mock-owner";
            case "demo-owner2", "mock-owner2" -> "mock-owner2";
            case "demo-owner3", "mock-owner3" -> "mock-owner3";
            case "demo-staff", "mock-staff" -> "mock-staff";
            case "demo-staff2", "mock-staff2" -> "mock-staff2";
            case "demo-admin", "mock-admin" -> "mock-admin";
            default -> throw BusinessException.badRequest("无效的演示登录凭证，请使用 demo-owner / demo-staff / demo-admin");
        };
    }

    private String exchangeCodeForOpenid(String code) {
        if (appId == null || appId.isBlank() || appSecret == null || appSecret.isBlank()) {
            throw new BusinessException(500, "微信登录未配置：请设置 WECHAT_APP_ID 与 WECHAT_APP_SECRET");
        }
        URI uri = UriComponentsBuilder.fromUriString("https://api.weixin.qq.com/sns/jscode2session")
                .queryParam("appid", appId)
                .queryParam("secret", appSecret)
                .queryParam("js_code", code)
                .queryParam("grant_type", "authorization_code")
                .build()
                .encode()
                .toUri();
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = restClient.get().uri(uri).retrieve().body(Map.class);
            if (body == null) {
                throw BusinessException.badRequest("微信授权失败，请稍后重试");
            }
            if (body.get("errcode") != null && !"0".equals(String.valueOf(body.get("errcode")))) {
                log.warn("WeChat jscode2session failed: errcode={}, errmsg={}", body.get("errcode"), body.get("errmsg"));
                throw BusinessException.badRequest("微信授权失败，请重新进入小程序授权");
            }
            Object openid = body.get("openid");
            if (openid == null || String.valueOf(openid).isBlank()) {
                throw BusinessException.badRequest("微信授权失败：未获取到用户标识");
            }
            return String.valueOf(openid);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("WeChat jscode2session request failed", e);
            throw new BusinessException(502, "微信服务暂时不可用，请稍后重试");
        }
    }

    private User registerWechatOwner(String openid, WechatLoginRequest request) {
        String base = "wx_" + Math.abs(openid.hashCode());
        String username = base;
        int suffix = 1;
        while (userMapper.countByUsername(username) > 0) {
            username = base + "_" + suffix++;
        }
        String nickname = request.getNickname() == null || request.getNickname().isBlank()
                ? "微信业主" : request.getNickname().trim();
        if (nickname.length() > 50) {
            nickname = nickname.substring(0, 50);
        }
        User user = User.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(UUID.randomUUID().toString()))
                .nickname(nickname)
                .realName(nickname)
                .avatarUrl(request.getAvatarUrl())
                .openid(openid)
                .communityId(defaultCommunityId)
                .status(1)
                .build();
        userMapper.insert(user);
        Long ownerRoleId = userMapper.findRoleIdByCode(RoleCodes.OWNER);
        if (ownerRoleId == null) {
            throw new BusinessException(500, "系统角色初始化异常：缺少 OWNER 角色");
        }
        userMapper.insertUserRole(user.getId(), ownerRoleId);
        return userMapper.findById(user.getId());
    }
}
