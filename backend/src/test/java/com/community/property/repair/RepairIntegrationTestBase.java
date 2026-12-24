package com.community.property.repair;

import com.community.property.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 报修集成测试公共辅助：MockMvc 调用、测试工单构造、数据库断言辅助。
 */
abstract class RepairIntegrationTestBase extends IntegrationTestSupport {

    protected static final String RESOURCE_TYPE = "报修工单";

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected SqlSessionTemplate sqlSessionTemplate;

    /**
     * 测试里用 JdbcTemplate 直接改库后，MyBatis 一级缓存（SqlSession 级）可能仍保留旧结果，
     * 这里显式清空，保证后续接口查询读取最新数据。
     */
    protected void clearMybatisCache() {
        sqlSessionTemplate.clearCache();
    }

    // ------------------------------------------------------------------
    // MockMvc 辅助
    // ------------------------------------------------------------------

    protected JsonNode postExpect(String path, String token, Object body, int expectedStatus) throws Exception {
        MockHttpServletRequestBuilder builder = post(path).header("Authorization", token);
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json(body));
        }
        MvcResult result = mockMvc.perform(builder).andExpect(status().is(expectedStatus)).andReturn();
        return body(result);
    }

    protected JsonNode postOk(String path, String token, Object body) throws Exception {
        JsonNode root = postExpect(path, token, body, 200);
        assertThat(root.path("code").asInt()).isZero();
        return root.path("data");
    }

    protected JsonNode postError(String path, String token, Object body, int expectedStatus) throws Exception {
        JsonNode root = postExpect(path, token, body, expectedStatus);
        assertThat(root.path("code").asInt()).isEqualTo(expectedStatus);
        return root;
    }

    protected JsonNode getExpect(String path, String token, int expectedStatus, String... params) throws Exception {
        MockHttpServletRequestBuilder builder = get(path).header("Authorization", token);
        for (int i = 0; i + 1 < params.length; i += 2) {
            builder.param(params[i], params[i + 1]);
        }
        MvcResult result = mockMvc.perform(builder).andExpect(status().is(expectedStatus)).andReturn();
        return body(result);
    }

    protected JsonNode getOk(String path, String token, String... params) throws Exception {
        JsonNode root = getExpect(path, token, 200, params);
        assertThat(root.path("code").asInt()).isZero();
        return root.path("data");
    }

    // ------------------------------------------------------------------
    // 工单构造
    // ------------------------------------------------------------------

    protected Map<String, Object> repairPayload(long roomId, String title) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("roomId", roomId);
        payload.put("category", "水电维修");
        payload.put("title", title);
        payload.put("description", "集成测试报修：" + title + "，请安排师傅上门检查。");
        payload.put("contactName", "测试联系人");
        payload.put("contactPhone", "13800001111");
        payload.put("urgency", "NORMAL");
        payload.put("images", List.of());
        return payload;
    }

    protected JsonNode submitPending(String owner, long roomId, String title) throws Exception {
        return postOk("/api/repairs", bearer(owner), repairPayload(roomId, title));
    }

    /**
     * 走完 提交 → 接单 → 开始 → 完工 → 确认，返回 CONFIRMED 状态的工单。
     */
    protected JsonNode createConfirmedRepair(String owner, long roomId, String title) throws Exception {
        long id = submitPending(owner, roomId, title).path("id").asLong();
        postOk("/api/repairs/" + id + "/accept", bearer("staff1"), Map.of());
        postOk("/api/repairs/" + id + "/start", bearer("staff1"), null);
        postOk("/api/repairs/" + id + "/complete", bearer("staff1"),
                Map.of("repairResult", "测试维修完成：已处理故障并复测正常。", "completeImages", List.of()));
        postOk("/api/repairs/" + id + "/confirm", bearer(owner), null);
        return getOk("/api/repairs/" + id, bearer(owner));
    }

    // ------------------------------------------------------------------
    // DB 辅助
    // ------------------------------------------------------------------

    /** 将种子中已临近/已超时的活跃工单截止时间推到未来，隔离种子对 SLA 测试的影响。 */
    protected void neutralizeSeedDeadlines() {
        jdbcTemplate.update("UPDATE repair_orders "
                + "SET accept_deadline = DATE_ADD(NOW(), INTERVAL 1 DAY), "
                + "    process_deadline = DATE_ADD(NOW(), INTERVAL 1 DAY) "
                + "WHERE status IN ('PENDING', 'ASSIGNED', 'PROCESSING', 'REWORK')");
        clearMybatisCache();
    }

    protected void setAcceptDeadline(long id, int minutesFromNow) {
        setDeadline(id, "accept_deadline", minutesFromNow);
    }

    protected void setProcessDeadline(long id, int minutesFromNow) {
        setDeadline(id, "process_deadline", minutesFromNow);
    }

    private void setDeadline(long id, String column, int minutesFromNow) {
        if (!Set.of("accept_deadline", "process_deadline").contains(column)) {
            throw new IllegalArgumentException("unsupported deadline column: " + column);
        }
        jdbcTemplate.update("UPDATE repair_orders SET " + column + " = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().plusMinutes(minutesFromNow)), id);
        clearMybatisCache();
    }

    protected LocalDateTime readDeadline(long id, String column) {
        if (!Set.of("accept_deadline", "process_deadline").contains(column)) {
            throw new IllegalArgumentException("unsupported deadline column: " + column);
        }
        Timestamp ts = jdbcTemplate.queryForObject(
                "SELECT " + column + " FROM repair_orders WHERE id = ?", Timestamp.class, id);
        return ts == null ? null : ts.toLocalDateTime();
    }

    protected List<Long> notificationRecipients(long repairId, String title) {
        return jdbcTemplate.queryForList(
                "SELECT user_id FROM notifications WHERE biz_type = 'REPAIR' AND biz_id = ? AND title = ? ORDER BY user_id",
                Long.class, repairId, title);
    }

    protected int notificationCount(long repairId, String title) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE biz_type = 'REPAIR' AND biz_id = ? AND title = ?",
                Integer.class, repairId, title);
        return count == null ? 0 : count;
    }

    protected List<Map<String, Object>> notificationsOfRepair(long repairId) {
        return jdbcTemplate.queryForList(
                "SELECT id, user_id, type, title, content, biz_type, biz_id, link "
                        + "FROM notifications WHERE biz_type = 'REPAIR' AND biz_id = ? ORDER BY id", repairId);
    }

    protected int auditSuccessCount(String action, long repairId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = ? AND resource_type = ? AND resource_id = ? AND result = 'SUCCESS'",
                Integer.class, action, RESOURCE_TYPE, String.valueOf(repairId));
        return count == null ? 0 : count;
    }

    protected List<Map<String, Object>> auditRows(String action) {
        return jdbcTemplate.queryForList(
                "SELECT id, user_id, username, user_name, user_role, action, resource_type, resource_id, summary, detail, result, method, path "
                        + "FROM audit_logs WHERE action = ? ORDER BY id", action);
    }

    protected List<String> eventTypes(JsonNode repair) {
        List<String> types = new ArrayList<>();
        repair.path("events").forEach(event -> types.add(event.path("eventType").asText()));
        return types;
    }
}
