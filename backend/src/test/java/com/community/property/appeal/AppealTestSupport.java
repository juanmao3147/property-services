package com.community.property.appeal;

import com.community.property.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 诉求模块集成测试公共方法：真实 token + MockMvc + JdbcTemplate 校验落库/消息/审计。
 */
abstract class AppealTestSupport extends IntegrationTestSupport {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    protected static Map<String, Object> createPayload(long roomId, String type, String category,
                                                       String title, String content, String contactPhone) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("roomId", roomId);
        payload.put("type", type);
        payload.put("category", category);
        payload.put("title", title);
        payload.put("content", content);
        payload.put("contactPhone", contactPhone);
        return payload;
    }

    protected static Map<String, Object> defaultCreatePayload() {
        return createPayload(1L, "APPEAL", "环境卫生", "楼道堆放杂物影响通行",
                "1号楼1层楼道长期堆放纸箱和旧家具，影响通行并存在消防隐患，请物业尽快清理。", "13800000011");
    }

    protected MvcResult postCreate(String username, Object payload) throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/appeals");
        if (username != null) {
            builder.header("Authorization", bearer(username));
        }
        if (payload != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json(payload));
        }
        return mockMvc.perform(builder).andReturn();
    }

    protected JsonNode createAppeal(String username, long roomId, String type, String category,
                                    String title, String content, String contactPhone) throws Exception {
        MvcResult result = postCreate(username, createPayload(roomId, type, category, title, content, contactPhone));
        assertThat(result.getResponse().getStatus())
                .as("提交诉求应成功: %s", result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(200);
        return dataOf(result);
    }

    protected JsonNode createAppeal(String username, long roomId) throws Exception {
        return createAppeal(username, roomId, "APPEAL", "环境卫生", "楼道堆放杂物影响通行",
                "1号楼1层楼道长期堆放纸箱和旧家具，影响通行并存在消防隐患，请物业尽快清理。", "13800000011");
    }

    protected MvcResult postAction(String username, long id, String action) throws Exception {
        return postAction(username, id, action, null);
    }

    protected MvcResult postAction(String username, long id, String action, Object payload) throws Exception {
        MockHttpServletRequestBuilder builder = post("/api/appeals/" + id + "/" + action);
        if (username != null) {
            builder.header("Authorization", bearer(username));
        }
        if (payload != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json(payload));
        }
        return mockMvc.perform(builder).andReturn();
    }

    protected MvcResult getAppeal(String username, long id) throws Exception {
        MockHttpServletRequestBuilder builder = get("/api/appeals/" + id);
        if (username != null) {
            builder.header("Authorization", bearer(username));
        }
        return mockMvc.perform(builder).andReturn();
    }

    protected MvcResult listAppeals(String username, Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder builder = get("/api/appeals");
        if (username != null) {
            builder.header("Authorization", bearer(username));
        }
        if (params != null) {
            params.forEach(builder::param);
        }
        return mockMvc.perform(builder).andReturn();
    }

    protected JsonNode dataOf(MvcResult result) throws Exception {
        JsonNode root = body(result);
        assertThat(root.path("code").asInt()).as("响应 code 应为 0: %s", root).isZero();
        return root.path("data");
    }

    protected JsonNode okData(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus())
                .as("请求应成功: %s", result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(200);
        return dataOf(result);
    }

    protected JsonNode expectError(MvcResult result, int expectedStatus) throws Exception {
        assertThat(result.getResponse().getStatus())
                .as("HTTP 状态码不符: %s", result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(expectedStatus);
        JsonNode root = body(result);
        assertThat(root.path("code").asInt()).isEqualTo(expectedStatus);
        assertThat(root.path("message").asText()).isNotBlank();
        return root;
    }

    protected List<String> eventTypes(JsonNode appeal) {
        List<String> types = new ArrayList<>();
        appeal.path("events").forEach(e -> types.add(e.path("eventType").asText()));
        return types;
    }

    protected JsonNode lastEvent(JsonNode appeal) {
        JsonNode events = appeal.path("events");
        return events.get(events.size() - 1);
    }

    protected List<Long> listIds(JsonNode pageData) {
        List<Long> ids = new ArrayList<>();
        pageData.path("list").forEach(item -> ids.add(item.path("id").asLong()));
        return ids;
    }

    protected JsonNode findInList(JsonNode pageData, long id) {
        for (JsonNode item : pageData.path("list")) {
            if (item.path("id").asLong() == id) {
                return item;
            }
        }
        return null;
    }

    protected List<Map<String, Object>> notificationsOf(long appealId) {
        return jdbcTemplate.queryForList(
                "SELECT id, user_id, type, title, content, biz_type, biz_id, link, push_status, created_at "
                        + "FROM notifications WHERE biz_type = 'APPEAL' AND biz_id = ? ORDER BY id", appealId);
    }

    protected List<Map<String, Object>> notificationsOf(long appealId, long userId) {
        return notificationsOf(appealId).stream()
                .filter(n -> ((Number) n.get("user_id")).longValue() == userId)
                .toList();
    }

    protected List<Map<String, Object>> auditLogsOf(long appealId) {
        return jdbcTemplate.queryForList(
                "SELECT id, user_id, username, action, resource_type, resource_id, summary, result, method, path "
                        + "FROM audit_logs WHERE resource_type = '便民诉求' AND resource_id = ? ORDER BY id",
                String.valueOf(appealId));
    }

    protected List<String> auditActions(JsonNode pageData) {
        List<String> actions = new ArrayList<>();
        pageData.path("list").forEach(item -> actions.add(item.path("action").asText()));
        return actions;
    }

    protected long number(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).longValue();
    }

    protected int countRows(String sql, Object... args) {
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}
