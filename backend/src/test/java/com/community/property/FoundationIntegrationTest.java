package com.community.property;

import com.community.property.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 基础平台验收：认证、RBAC、审计、消息、统一响应与全局异常处理。
 */
@Transactional
class FoundationIntegrationTest extends IntegrationTestSupport {

    @Test
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("UP"));
    }

    @Test
    void loginReturnsTokenAndRoles() throws Exception {
        String body = json(java.util.Map.of("username", "admin", "password", "Prop@123"));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.user.username").value("admin"))
                .andExpect(jsonPath("$.data.user.roles[0]").value("ADMIN"));
    }

    @Test
    void wrongPasswordReturns401WithUnifiedEnvelope() throws Exception {
        String body = json(java.util.Map.of("username", "admin", "password", "wrong-password"));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void protectedEndpointRequiresToken() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(get("/api/notifications").header("Authorization", "Bearer invalid.token.value"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meReflectsMultiRoleAndRoleBasedAccess() throws Exception {
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.roles.length()").value(2));

        // 业主不能访问管理员审计接口
        mockMvc.perform(get("/api/admin/audit-logs").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 物业人员可以访问业主列表（由 system 模块提供后生效；此处先验证审计接口仍为 ADMIN 专属）
        mockMvc.perform(get("/api/admin/audit-logs").header("Authorization", bearer("staff1")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminAuditLogsContainLoginOperation() throws Exception {
        // 显式登录一次，确保本测试事务内存在登录审计（不依赖其他测试或缓存）
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(java.util.Map.of("username", "admin", "password", "Prop@123"))))
                .andExpect(status().isOk());
        MvcResult result = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "用户登录")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = body(result).path("data");
        assertThat(data.path("total").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(data.path("list").get(0).path("action").asText()).isEqualTo("用户登录");
        assertThat(data.path("list").get(0).path("path").asText()).isEqualTo("/api/auth/login");
    }

    @Test
    void loginFailureIsAuditedWithoutLeakingPassword() throws Exception {
        String body = json(java.util.Map.of("username", "owner1", "password", "bad-secret-123"));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        MvcResult result = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "用户登录")
                        .param("result", "FAILURE")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = body(result).path("data").path("list");
        assertThat(list.size()).isGreaterThanOrEqualTo(1);
        assertThat(list.get(0).path("result").asText()).isEqualTo("FAILURE");
        assertThat(list.get(0).path("detail").asText()).doesNotContain("bad-secret-123");
    }

    @Test
    void notificationsCanBeReadAndMarkedRead() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer("owner1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(2));

        MvcResult page = mockMvc.perform(get("/api/notifications")
                        .param("page", "1").param("size", "20")
                        .header("Authorization", bearer("owner1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = body(page).path("data").path("list");
        assertThat(list.size()).isEqualTo(3);
        long unreadId = -1;
        for (JsonNode item : list) {
            if (!item.path("isRead").asBoolean()) {
                unreadId = item.path("id").asLong();
                break;
            }
        }
        assertThat(unreadId).isPositive();

        // 他人不能标记我的消息
        mockMvc.perform(post("/api/notifications/" + unreadId + "/read")
                        .header("Authorization", bearer("owner2")))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/notifications/" + unreadId + "/read")
                        .header("Authorization", bearer("owner1")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer("owner1")))
                .andExpect(jsonPath("$.data.count").value(1));

        mockMvc.perform(post("/api/notifications/read-all").header("Authorization", bearer("owner1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updated").value(1));
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer("owner1")))
                .andExpect(jsonPath("$.data.count").value(0));
    }

    @Test
    void wechatMockLoginMapsDemoCodeToOwner() throws Exception {
        String body = json(java.util.Map.of("code", "demo-owner"));
        MvcResult result = mockMvc.perform(post("/api/auth/wechat-login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.username").value("owner1"))
                .andReturn();
        assertThat(body(result).path("data").path("user").path("roles").get(0).asText()).isEqualTo("OWNER");

        mockMvc.perform(post("/api/auth/wechat-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(java.util.Map.of("code", "not-a-demo-code"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void validationErrorsUseUnifiedEnvelope() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content("not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请求体格式不正确"));
    }
}
