package com.community.property.billing;

import com.community.property.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * billing 集成测试公共辅助：真实 token 调用接口、审计/通知/账单状态 JDBC 断言。
 */
abstract class BillingTestSupport extends IntegrationTestSupport {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    protected Map<String, Object> map(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        return map;
    }

    protected MvcResult getAs(String username, String url, int expectedStatus, String... queryParams) throws Exception {
        MockHttpServletRequestBuilder builder = get(url);
        if (username != null) {
            builder.header("Authorization", bearer(username));
        }
        for (int i = 0; i + 1 < queryParams.length; i += 2) {
            builder.param(queryParams[i], queryParams[i + 1]);
        }
        return mockMvc.perform(builder).andExpect(status().is(expectedStatus)).andReturn();
    }

    protected MvcResult postAs(String username, String url, Object payload, int expectedStatus) throws Exception {
        MockHttpServletRequestBuilder builder = post(url);
        if (username != null) {
            builder.header("Authorization", bearer(username));
        }
        if (payload != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json(payload));
        }
        return mockMvc.perform(builder).andExpect(status().is(expectedStatus)).andReturn();
    }

    protected MvcResult putAs(String username, String url, Object payload, int expectedStatus) throws Exception {
        MockHttpServletRequestBuilder builder = put(url);
        if (username != null) {
            builder.header("Authorization", bearer(username));
        }
        if (payload != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json(payload));
        }
        return mockMvc.perform(builder).andExpect(status().is(expectedStatus)).andReturn();
    }

    protected MvcResult deleteAs(String username, String url, int expectedStatus) throws Exception {
        MockHttpServletRequestBuilder builder = delete(url);
        if (username != null) {
            builder.header("Authorization", bearer(username));
        }
        return mockMvc.perform(builder).andExpect(status().is(expectedStatus)).andReturn();
    }

    protected JsonNode dataOf(MvcResult result) throws Exception {
        JsonNode root = body(result);
        assertThat(root.path("code").asInt()).as("response code: %s", root).isZero();
        return root.path("data");
    }

    protected String messageOf(MvcResult result) throws Exception {
        return body(result).path("message").asText();
    }

    protected int auditCount(String action, String resourceType) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = ? AND resource_type = ?",
                Integer.class, action, resourceType);
        return count == null ? 0 : count;
    }

    protected int auditCount(String action, String resourceType, String result) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = ? AND resource_type = ? AND result = ?",
                Integer.class, action, resourceType, result);
        return count == null ? 0 : count;
    }

    protected int auditCountByResource(String action, String resourceType, String resourceId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = ? AND resource_type = ? AND resource_id = ?",
                Integer.class, action, resourceType, resourceId);
        return count == null ? 0 : count;
    }

    protected int notificationCount(long userId, String type, String title) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = ? AND title = ?",
                Integer.class, userId, type, title);
        return count == null ? 0 : count;
    }

    protected int notificationCountByTitle(String title) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE title = ?", Integer.class, title);
        return count == null ? 0 : count;
    }

    protected String billStatus(long billId) {
        return jdbcTemplate.queryForObject("SELECT status FROM bills WHERE id = ?", String.class, billId);
    }

    protected int count(String sql, Object... args) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
