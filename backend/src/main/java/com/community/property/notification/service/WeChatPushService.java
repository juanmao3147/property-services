package com.community.property.notification.service;

import com.community.property.notification.dto.NotificationRecipient;
import com.community.property.notification.entity.Notification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 小程序订阅消息推送适配器。
 * - mock 模式：仅记录日志并将通知标记为 MOCK，便于本地/演示验收；
 * - 真实模式：通过微信 cgi-bin/token + message/subscribe/send 推送，失败不影响站内消息。
 *
 * 生产部署时配置 app.wechat.mock-enabled=false、app-id、app-secret、subscribe-template-id。
 */
@Slf4j
@Service
public class WeChatPushService {

    private final boolean mockEnabled;
    private final String appId;
    private final String appSecret;
    private final String subscribeTemplateId;
    private final RestClient restClient;

    private volatile String accessToken;
    private volatile long accessTokenExpiresAt = 0L;

    public WeChatPushService(@Value("${app.wechat.mock-enabled:true}") boolean mockEnabled,
                             @Value("${app.wechat.app-id:}") String appId,
                             @Value("${app.wechat.app-secret:}") String appSecret,
                             @Value("${app.wechat.subscribe-template-id:}") String subscribeTemplateId) {
        this.mockEnabled = mockEnabled;
        this.appId = appId;
        this.appSecret = appSecret;
        this.subscribeTemplateId = subscribeTemplateId;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * @return push_status: MOCK / SENT / FAILED / SKIPPED
     */
    public String push(Notification notification, NotificationRecipient recipient) {
        if (recipient == null || recipient.getOpenid() == null || recipient.getOpenid().isBlank()) {
            return "SKIPPED";
        }
        if (mockEnabled) {
            log.info("[WeChatPush][MOCK] user={} openid={} type={} title={} link={}",
                    recipient.getId(), recipient.getOpenid(), notification.getType(),
                    notification.getTitle(), notification.getLink());
            return "MOCK";
        }
        if (appId == null || appId.isBlank() || appSecret == null || appSecret.isBlank()
                || subscribeTemplateId == null || subscribeTemplateId.isBlank()) {
            log.warn("[WeChatPush] 未配置微信订阅消息参数，跳过推送: notificationId={}", notification.getId());
            return "SKIPPED";
        }
        try {
            String token = accessToken();
            URI uri = UriComponentsBuilder.fromUriString("https://api.weixin.qq.com/cgi-bin/message/subscribe/send")
                    .queryParam("access_token", token)
                    .build().encode().toUri();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("thing1", Map.of("value", truncate(notification.getTitle(), 20)));
            data.put("thing2", Map.of("value", truncate(notification.getContent(), 20)));
            data.put("time3", Map.of("value", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))));
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("touser", recipient.getOpenid());
            payload.put("template_id", subscribeTemplateId);
            payload.put("page", toMiniProgramPage(notification.getLink()));
            payload.put("data", data);
            payload.put("miniprogram_state", "formal");
            @SuppressWarnings("unchecked")
            Map<String, Object> body = restClient.post()
                    .uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(Map.class);
            if (body != null && body.get("errcode") != null && !"0".equals(String.valueOf(body.get("errcode")))) {
                log.warn("[WeChatPush] 微信返回失败: notificationId={}, errcode={}, errmsg={}",
                        notification.getId(), body.get("errcode"), body.get("errmsg"));
                return "FAILED";
            }
            return "SENT";
        } catch (Exception e) {
            log.warn("[WeChatPush] 推送异常: notificationId={}, error={}", notification.getId(), e.getMessage());
            return "FAILED";
        }
    }

    private String accessToken() {
        long now = System.currentTimeMillis();
        if (accessToken != null && now < accessTokenExpiresAt - 300_000L) {
            return accessToken;
        }
        synchronized (this) {
            if (accessToken != null && System.currentTimeMillis() < accessTokenExpiresAt - 300_000L) {
                return accessToken;
            }
            URI uri = UriComponentsBuilder.fromUriString("https://api.weixin.qq.com/cgi-bin/token")
                    .queryParam("grant_type", "client_credential")
                    .queryParam("appid", appId)
                    .queryParam("secret", appSecret)
                    .build().encode().toUri();
            @SuppressWarnings("unchecked")
            Map<String, Object> body = restClient.get().uri(uri).retrieve().body(Map.class);
            if (body == null || body.get("access_token") == null) {
                throw new IllegalStateException("获取微信 access_token 失败: " + body);
            }
            accessToken = String.valueOf(body.get("access_token"));
            long expiresIn = body.get("expires_in") == null ? 7200L : Long.parseLong(String.valueOf(body.get("expires_in")));
            accessTokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000L;
            return accessToken;
        }
    }

    private String toMiniProgramPage(String link) {
        if (link == null || link.isBlank()) {
            return "pages/home/home";
        }
        String page = link.startsWith("/") ? link.substring(1) : link;
        return page.length() > 128 ? page.substring(0, 128) : page;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
