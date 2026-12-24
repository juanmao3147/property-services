package com.community.property.fund;

import com.community.property.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 大修基金集成测试公共辅助：登录 token 由 IntegrationTestSupport 提供，数据访问用 JdbcTemplate 校验落库结果。
 */
abstract class FundTestSupport extends IntegrationTestSupport {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @BeforeEach
    void parseJsonAmountsAsBigDecimal() {
        // 金额按 BigDecimal 解析，保留 2 位小数文本，避免 DoubleNode 丢失尾零
        objectMapper.enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    protected JsonNode okData(MvcResult result) throws Exception {
        JsonNode root = body(result);
        assertThat(root.path("code").asInt()).as("unified response: %s", root).isZero();
        return root.path("data");
    }

    /** 匿名访问公共公示（不带 Authorization）。 */
    protected JsonNode publicFund(String... params) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/fund/public");
        for (int i = 0; i + 1 < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return okData(result);
    }

    /** 带真实登录 token 的 GET，断言 200 与统一响应 code=0。 */
    protected JsonNode getOk(String path, String username, String... params) throws Exception {
        MockHttpServletRequestBuilder request = get(path);
        for (int i = 0; i + 1 < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        MvcResult result = mockMvc.perform(request.header("Authorization", bearer(username)))
                .andExpect(status().isOk())
                .andReturn();
        return okData(result);
    }

    /** 发送 JSON POST；authHeader 为 null 表示匿名。 */
    protected MvcResult postJson(String url, String authHeader, Object body) throws Exception {
        MockHttpServletRequestBuilder request = post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body));
        if (authHeader != null) {
            request.header("Authorization", authHeader);
        }
        return mockMvc.perform(request).andReturn();
    }

    protected Map<String, Object> validDepositBody(long buildingId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("buildingId", buildingId);
        body.put("depositorName", "集成测试业主");
        body.put("roomNo", "1-999");
        body.put("amount", new BigDecimal("1000.00"));
        body.put("depositDate", LocalDate.now().toString());
        body.put("voucherNo", "FD-TEST-001");
        body.put("remark", "集成测试缴存");
        return body;
    }

    protected Map<String, Object> validExpenditureBody(long buildingId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("buildingId", buildingId);
        body.put("projectName", "集成测试维修项目");
        body.put("amount", new BigDecimal("1000.00"));
        body.put("expenseDate", LocalDate.now().toString());
        body.put("supplier", "集成测试供应商");
        body.put("description", "集成测试支出说明");
        body.put("voucherNo", "FE-TEST-001");
        return body;
    }

    /** 金额断言：JSON 数值相等（2 位小数文本格式在原始报文测试中单独校验）。 */
    protected void assertMoney(JsonNode node, String expected) {
        assertThat(node.isNumber()).as("expected numeric money node, got %s", node).isTrue();
        assertThat(node.decimalValue()).isEqualByComparingTo(new BigDecimal(expected));
    }

    protected void assertAccount(long buildingId, String depositTotal, String expenditureTotal, String balance) {
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT deposit_total, expenditure_total, balance FROM fund_accounts WHERE building_id = ?",
                buildingId);
        assertThat((BigDecimal) row.get("deposit_total")).isEqualByComparingTo(new BigDecimal(depositTotal));
        assertThat((BigDecimal) row.get("expenditure_total")).isEqualByComparingTo(new BigDecimal(expenditureTotal));
        assertThat((BigDecimal) row.get("balance")).isEqualByComparingTo(new BigDecimal(balance));
    }

    protected long count(String sql, Object... args) {
        Long total = jdbcTemplate.queryForObject(sql, Long.class, args);
        return total == null ? 0L : total;
    }

    protected static List<Long> ids(JsonNode array, String field) {
        List<Long> values = new ArrayList<>();
        array.forEach(node -> values.add(node.path(field).asLong()));
        return values;
    }

    protected static void assertDateTime(String text) {
        assertThat(text).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
    }

    protected static void assertDate(String text) {
        assertThat(text).matches("\\d{4}-\\d{2}-\\d{2}");
    }
}
