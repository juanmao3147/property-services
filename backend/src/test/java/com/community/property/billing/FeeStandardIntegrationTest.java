package com.community.property.billing;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 收费标准：查询、创建（唯一约束/校验/审计）、修改、权限。
 */
@Transactional
class FeeStandardIntegrationTest extends BillingTestSupport {

    @Test
    void listReturnsSeedStandardsWithLabelsAndRespectsPermissions() throws Exception {
        JsonNode list = dataOf(getAs("staff1", "/api/fee-standards", 200));
        assertThat(list.isArray()).isTrue();
        assertThat(list.size()).isEqualTo(4);

        JsonNode property = null;
        for (JsonNode item : list) {
            if (item.path("communityId").asLong() == 1L && "PROPERTY".equals(item.path("feeType").asText())) {
                property = item;
            }
        }
        assertThat(property).isNotNull();
        assertThat(property.path("id").asLong()).isEqualTo(1L);
        assertThat(property.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(property.path("feeTypeLabel").asText()).isEqualTo("物业费");
        assertThat(property.path("name").asText()).isEqualTo("物业服务费");
        assertThat(property.path("unitPrice").decimalValue()).isEqualByComparingTo("2.80");
        assertThat(property.path("unit").asText()).isEqualTo("元/㎡·月");
        assertThat(property.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(property.path("effectiveDate").asText()).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(property.path("createdAt").asText()).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(property.path("updatedAt").asText()).isNotBlank();

        JsonNode filtered = dataOf(getAs("staff1", "/api/fee-standards", 200, "communityId", "2"));
        assertThat(filtered.size()).isEqualTo(2);
        for (JsonNode item : filtered) {
            assertThat(item.path("communityId").asLong()).isEqualTo(2L);
            assertThat(item.path("communityName").asText()).isEqualTo("翠湖雅苑");
        }

        // ADMIN 与 STAFF 均可查看；OWNER 无权限；未登录 401
        assertThat(dataOf(getAs("admin", "/api/fee-standards", 200)).size()).isEqualTo(4);
        assertThat(dataOf(getAs("staff2", "/api/fee-standards", 200)).size()).isEqualTo(4);
        getAs("owner1", "/api/fee-standards", 403);
        getAs(null, "/api/fee-standards", 401);
    }

    @Test
    void createFeeStandardWithUniquenessAndAudit() throws Exception {
        long communityId = createCommunity("BILL_TEST_FEE", "计费测试小区");
        int auditBefore = auditCount("新增收费标准", "收费标准");
        Map<String, Object> payload = map(
                "communityId", communityId,
                "feeType", "PROPERTY",
                "name", "测试物业费",
                "unitPrice", new BigDecimal("2.35"),
                "unit", "元/㎡·月",
                "effectiveDate", "2026-01-01");

        JsonNode vo = dataOf(postAs("staff1", "/api/fee-standards", payload, 200));
        long id = vo.path("id").asLong();
        assertThat(id).isPositive();
        assertThat(vo.path("communityId").asLong()).isEqualTo(communityId);
        assertThat(vo.path("communityName").asText()).isEqualTo("计费测试小区");
        assertThat(vo.path("feeType").asText()).isEqualTo("PROPERTY");
        assertThat(vo.path("feeTypeLabel").asText()).isEqualTo("物业费");
        assertThat(vo.path("name").asText()).isEqualTo("测试物业费");
        assertThat(vo.path("unitPrice").decimalValue()).isEqualByComparingTo("2.35");
        assertThat(vo.path("unit").asText()).isEqualTo("元/㎡·月");
        assertThat(vo.path("effectiveDate").asText()).isEqualTo("2026-01-01");
        assertThat(vo.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(vo.path("createdAt").asText()).isNotBlank();
        assertThat(vo.path("updatedAt").asText()).isNotBlank();

        // 审计：新增收费标准（@Audit，精确一条，资源 id 为返回 VO id）
        assertThat(auditCount("新增收费标准", "收费标准")).isEqualTo(auditBefore + 1);
        assertThat(auditCountByResource("新增收费标准", "收费标准", String.valueOf(id))).isEqualTo(1);
        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT method, path, username, result FROM audit_logs WHERE action = ? AND resource_id = ?",
                "新增收费标准", String.valueOf(id));
        assertThat(audit.get("method")).isEqualTo("POST");
        assertThat(audit.get("path")).isEqualTo("/api/fee-standards");
        assertThat(audit.get("username")).isEqualTo("staff1");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");

        // 同小区同类型重复 → 409
        MvcResult duplicate = postAs("staff1", "/api/fee-standards", payload, 409);
        assertThat(messageOf(duplicate)).contains("已存在");
        assertThat(dataOf(getAs("staff1", "/api/fee-standards", 200,
                "communityId", String.valueOf(communityId))).size()).isEqualTo(1);

        // 同小区不同类型可创建（显式 status），PARKING 不冲突
        JsonNode parking = dataOf(postAs("admin", "/api/fee-standards", map(
                "communityId", communityId,
                "feeType", "PARKING",
                "name", "测试停车费",
                "unitPrice", new BigDecimal("120.00"),
                "unit", "元/位·月",
                "effectiveDate", "2026-01-01",
                "status", "INACTIVE"), 200));
        assertThat(parking.path("feeTypeLabel").asText()).isEqualTo("停车费");
        assertThat(parking.path("status").asText()).isEqualTo("INACTIVE");
        assertThat(parking.path("id").asLong()).isNotEqualTo(id);

        // OWNER 不能新增收费标准
        int auditBeforeForbidden = auditCount("新增收费标准", "收费标准");
        postAs("owner1", "/api/fee-standards", payload, 403);
        assertThat(auditCount("新增收费标准", "收费标准")).isGreaterThanOrEqualTo(auditBeforeForbidden);
    }

    @Test
    void updateFeeStandardChangesFieldsAndAudits() throws Exception {
        int auditBefore = auditCountByResource("修改收费标准", "收费标准", "1");
        JsonNode vo = dataOf(putAs("staff1", "/api/fee-standards/1", map(
                "name", "物业服务费（调整）",
                "unitPrice", new BigDecimal("3.15"),
                "unit", "元/㎡·月",
                "effectiveDate", "2026-02-01",
                "status", "INACTIVE"), 200));
        assertThat(vo.path("id").asLong()).isEqualTo(1L);
        assertThat(vo.path("communityId").asLong()).isEqualTo(1L);
        assertThat(vo.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(vo.path("feeType").asText()).isEqualTo("PROPERTY");
        assertThat(vo.path("feeTypeLabel").asText()).isEqualTo("物业费");
        assertThat(vo.path("name").asText()).isEqualTo("物业服务费（调整）");
        assertThat(vo.path("unitPrice").decimalValue()).isEqualByComparingTo("3.15");
        assertThat(vo.path("unit").asText()).isEqualTo("元/㎡·月");
        assertThat(vo.path("effectiveDate").asText()).isEqualTo("2026-02-01");
        assertThat(vo.path("status").asText()).isEqualTo("INACTIVE");

        assertThat(auditCountByResource("修改收费标准", "收费标准", "1")).isEqualTo(auditBefore + 1);
        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT method, path, result FROM audit_logs WHERE action = ? AND resource_id = ? ORDER BY id DESC LIMIT 1",
                "修改收费标准", "1");
        assertThat(audit.get("method")).isEqualTo("PUT");
        assertThat(audit.get("path")).isEqualTo("/api/fee-standards/1");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");

        // 列表反映更新结果
        JsonNode list = dataOf(getAs("staff1", "/api/fee-standards", 200, "communityId", "1"));
        boolean found = false;
        for (JsonNode item : list) {
            if (item.path("id").asLong() == 1L) {
                found = true;
                assertThat(item.path("status").asText()).isEqualTo("INACTIVE");
                assertThat(item.path("unitPrice").decimalValue()).isEqualByComparingTo("3.15");
            }
        }
        assertThat(found).isTrue();

        // 不存在 → 404
        putAs("staff1", "/api/fee-standards/999999", map(
                "name", "不存在", "unitPrice", new BigDecimal("1.00"), "unit", "元", "effectiveDate", "2026-01-01"),
                404);
        // OWNER → 403
        putAs("owner1", "/api/fee-standards/1", map(
                "name", "越权", "unitPrice", new BigDecimal("1.00"), "unit", "元", "effectiveDate", "2026-01-01"),
                403);
    }

    @Test
    void createAndUpdateValidationErrorsReturn400() throws Exception {
        long communityId = createCommunity("BILL_TEST_FEE_VALID", "计费校验小区");
        Map<String, Object> valid = map(
                "communityId", communityId,
                "feeType", "PROPERTY",
                "name", "校验物业费",
                "unitPrice", new BigDecimal("2.00"),
                "unit", "元/㎡·月",
                "effectiveDate", "2026-01-01");

        // 单价 <= 0
        Map<String, Object> zeroPrice = map("communityId", communityId, "feeType", "PROPERTY",
                "name", "校验物业费", "unitPrice", new BigDecimal("0"), "unit", "元/㎡·月",
                "effectiveDate", "2026-01-01");
        assertThat(messageOf(postAs("staff1", "/api/fee-standards", zeroPrice, 400))).contains("单价");
        Map<String, Object> negativePrice = map("communityId", communityId, "feeType", "PROPERTY",
                "name", "校验物业费", "unitPrice", new BigDecimal("-1.5"), "unit", "元/㎡·月",
                "effectiveDate", "2026-01-01");
        postAs("staff1", "/api/fee-standards", negativePrice, 400);
        // 超过 2 位小数
        Map<String, Object> tooPrecise = map("communityId", communityId, "feeType", "PROPERTY",
                "name", "校验物业费", "unitPrice", new BigDecimal("2.345"), "unit", "元/㎡·月",
                "effectiveDate", "2026-01-01");
        postAs("staff1", "/api/fee-standards", tooPrecise, 400);

        // 非法收费类型 / 缺失字段
        Map<String, Object> badType = map("communityId", communityId, "feeType", "WATER",
                "name", "校验", "unitPrice", new BigDecimal("2.00"), "unit", "元", "effectiveDate", "2026-01-01");
        assertThat(messageOf(postAs("staff1", "/api/fee-standards", badType, 400))).contains("收费类型");
        Map<String, Object> blankName = map("communityId", communityId, "feeType", "PROPERTY",
                "name", " ", "unitPrice", new BigDecimal("2.00"), "unit", "元", "effectiveDate", "2026-01-01");
        assertThat(messageOf(postAs("staff1", "/api/fee-standards", blankName, 400))).contains("名称");
        Map<String, Object> blankUnit = map("communityId", communityId, "feeType", "PROPERTY",
                "name", "校验", "unitPrice", new BigDecimal("2.00"), "unit", "", "effectiveDate", "2026-01-01");
        postAs("staff1", "/api/fee-standards", blankUnit, 400);
        Map<String, Object> missingDate = map("communityId", communityId, "feeType", "PROPERTY",
                "name", "校验", "unitPrice", new BigDecimal("2.00"), "unit", "元");
        postAs("staff1", "/api/fee-standards", missingDate, 400);
        Map<String, Object> missingPrice = map("communityId", communityId, "feeType", "PROPERTY",
                "name", "校验", "unit", "元", "effectiveDate", "2026-01-01");
        postAs("staff1", "/api/fee-standards", missingPrice, 400);

        // 小区不存在
        Map<String, Object> missingCommunity = map("communityId", 999999, "feeType", "PROPERTY",
                "name", "校验", "unitPrice", new BigDecimal("2.00"), "unit", "元", "effectiveDate", "2026-01-01");
        MvcResult notFound = postAs("staff1", "/api/fee-standards", missingCommunity, 400);
        assertThat(messageOf(notFound)).contains("小区不存在");

        // 非法 status
        Map<String, Object> badStatus = map("communityId", communityId, "feeType", "PROPERTY",
                "name", "校验", "unitPrice", new BigDecimal("2.00"), "unit", "元",
                "effectiveDate", "2026-01-01", "status", "DISABLED");
        postAs("staff1", "/api/fee-standards", badStatus, 400);

        // 非法状态不被写入
        assertThat(dataOf(getAs("staff1", "/api/fee-standards", 200,
                "communityId", String.valueOf(communityId))).size()).isZero();

        // 合法请求成功，随后 PUT 的非法状态/金额 → 400 且不改变原数据
        JsonNode created = dataOf(postAs("staff1", "/api/fee-standards", valid, 200));
        long id = created.path("id").asLong();
        putAs("staff1", "/api/fee-standards/" + id, map(
                "name", "校验物业费", "unitPrice", new BigDecimal("0"), "unit", "元/㎡·月",
                "effectiveDate", "2026-01-01", "status", "INACTIVE"), 400);
        putAs("staff1", "/api/fee-standards/" + id, map(
                "name", "校验物业费", "unitPrice", new BigDecimal("2.00"), "unit", "元/㎡·月",
                "effectiveDate", "2026-01-01", "status", "BROKEN"), 400);
        JsonNode current = dataOf(getAs("staff1", "/api/fee-standards", 200,
                "communityId", String.valueOf(communityId))).get(0);
        assertThat(current.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(current.path("unitPrice").decimalValue()).isEqualByComparingTo("2.00");
    }

    private long createCommunity(String code, String name) {
        jdbcTemplate.update("INSERT INTO communities (code, name, address, property_company, contact_phone) "
                + "VALUES (?, ?, '测试路1号', '测试物业', '010-12345678')", code, name);
        Long id = jdbcTemplate.queryForObject("SELECT id FROM communities WHERE code = ?", Long.class, code);
        assertThat(id).isNotNull();
        return id;
    }
}
