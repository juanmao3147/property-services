package com.community.property.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 后端集成测试基类：启动完整 Spring 容器 + MockMvc + test profile（独立测试库，自动 Flyway clean/migrate）。
 *
 * 使用：
 *   class XxxIntegrationTest extends IntegrationTestSupport {
 *       @Test @Transactional void ... { String token = tokenFor("admin"); mockMvc.perform(get("/api/...").header("Authorization", bearer("admin"))) ... }
 *   }
 *
 * 注意：测试请使用环境变量 DB_NAME 指向本任务专属库（如 property_services_test_repair），
 * 避免多子代理并行跑测试时互相 clean 数据库。默认 DB_NAME=property_services_test。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestSupport {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    private static final Map<String, String> TOKEN_CACHE = new ConcurrentHashMap<>();

    /**
     * 使用种子账号登录，返回 JWT。所有种子账号密码均为 Prop@123。
     */
    protected String tokenFor(String username) throws Exception {
        String cached = TOKEN_CACHE.get(username);
        if (cached != null) {
            return cached;
        }
        String body = objectMapper.writeValueAsString(Map.of("username", username, "password", "Prop@123"));
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token = root.path("data").path("token").asText();
        TOKEN_CACHE.put(username, token);
        return token;
    }

    protected String bearer(String username) throws Exception {
        return "Bearer " + tokenFor(username);
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
