package com.community.property.fund;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 大修基金写接口：缴存/支出登记、台账联动、余额不足 409、金额/日期校验、审计与并发前置条件。
 */
@Transactional
class FundWriteIntegrationTest extends FundTestSupport {

    @Test
    void createDepositWritesFlowUpdatesLedgerAndKeepsBalanced() throws Exception {
        String today = LocalDate.now().toString();
        Map<String, Object> body = validDepositBody(2);
        body.put("depositorName", "测试缴存人");
        body.put("roomNo", "2-999");
        body.put("amount", new BigDecimal("1234.56"));
        body.put("depositDate", today);
        body.put("voucherNo", "FD-TEST-001");
        body.put("remark", "集成测试缴存");

        MvcResult result = postJson("/api/fund/deposits", bearer("staff1"), body);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = okData(result);
        long id = data.path("id").asLong();
        assertThat(id).isGreaterThan(9L);

        // 返回 VO 字段完整，communityId/communityName 由楼栋推导
        assertThat(data.path("communityId").asLong()).isEqualTo(1L);
        assertThat(data.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(data.path("buildingId").asLong()).isEqualTo(2L);
        assertThat(data.path("buildingName").asText()).isEqualTo("2号楼");
        assertThat(data.path("depositorName").asText()).isEqualTo("测试缴存人");
        assertThat(data.path("roomNo").asText()).isEqualTo("2-999");
        assertMoney(data.path("amount"), "1234.56");
        assertThat(data.path("depositDate").asText()).isEqualTo(today);
        assertThat(data.path("voucherNo").asText()).isEqualTo("FD-TEST-001");
        assertThat(data.path("remark").asText()).isEqualTo("集成测试缴存");
        assertThat(data.path("createdByName").asText()).isEqualTo("张敏");
        assertThat(data.path("createdAt").asText()).isNotEmpty();

        // 流水落库：community_id 来自楼栋，created_by 为当前登录用户
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT community_id, building_id, depositor_name, room_no, amount, deposit_date, voucher_no, created_by "
                        + "FROM fund_deposits WHERE id = ?", id);
        assertThat(((Number) row.get("community_id")).longValue()).isEqualTo(1L);
        assertThat(((Number) row.get("building_id")).longValue()).isEqualTo(2L);
        assertThat(row.get("depositor_name")).isEqualTo("测试缴存人");
        assertThat(row.get("room_no")).isEqualTo("2-999");
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("1234.56");
        assertThat(row.get("deposit_date").toString()).isEqualTo(today);
        assertThat(((Number) row.get("created_by")).longValue()).isEqualTo(2L);
        assertThat(count("SELECT COUNT(*) FROM fund_deposits WHERE building_id = 2")).isEqualTo(3L);

        // 台账：缴存合计 +1234.56，余额同步 +1234.56，支出合计不变
        assertAccount(2L, "151234.56", "40000.00", "111234.56");

        // 公共公示：整体与楼栋均保持 缴存 - 支出 = 余额
        JsonNode all = publicFund();
        assertMoney(all.path("summary").path("depositTotal"), "756234.56");
        assertMoney(all.path("summary").path("expenditureTotal"), "203000.00");
        assertMoney(all.path("summary").path("balance"), "553234.56");
        assertMoney(all.path("summary").path("difference"), "0.00");
        assertThat(all.path("summary").path("balanced").asBoolean()).isTrue();
        assertThat(all.path("summary").path("depositCount").asInt()).isEqualTo(10);
        assertThat(all.path("summary").path("expenditureCount").asInt()).isEqualTo(5);
        assertThat(ids(all.path("deposits"), "id").get(0)).isEqualTo(id);

        JsonNode b2 = all.path("buildings").get(1);
        assertThat(b2.path("buildingId").asLong()).isEqualTo(2L);
        assertMoney(b2.path("depositTotal"), "151234.56");
        assertMoney(b2.path("expenditureTotal"), "40000.00");
        assertMoney(b2.path("balance"), "111234.56");
        assertMoney(b2.path("difference"), "0.00");
        assertThat(b2.path("balanced").asBoolean()).isTrue();
        assertThat(b2.path("depositCount").asInt()).isEqualTo(3);
        assertThat(b2.path("expenditureCount").asInt()).isEqualTo(1);

        // 登记后对账仍平衡
        MvcResult reconcile = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode rec = okData(reconcile);
        assertThat(rec.path("balanced").asBoolean()).isTrue();
        assertMoney(rec.path("differenceTotal"), "0.00");

        // 审计：登记大修基金缴存 / 大修基金，resourceId 为新增流水 id
        JsonNode audit = findAudit("登记大修基金缴存", String.valueOf(id));
        assertThat(audit).isNotNull();
        assertThat(audit.path("action").asText()).isEqualTo("登记大修基金缴存");
        assertThat(audit.path("resourceType").asText()).isEqualTo("大修基金");
        assertThat(audit.path("resourceId").asText()).isEqualTo(String.valueOf(id));
        assertThat(audit.path("username").asText()).isEqualTo("staff1");
        assertThat(audit.path("operatorName").asText()).isEqualTo("张敏");
        assertThat(audit.path("result").asText()).isEqualTo("SUCCESS");
        assertThat(audit.path("method").asText()).isEqualTo("POST");
        assertThat(audit.path("path").asText()).isEqualTo("/api/fund/deposits");
        assertThat(audit.path("detail").asText()).contains("FD-TEST-001");
        assertThat(count("SELECT COUNT(*) FROM audit_logs WHERE action = '登记大修基金缴存' "
                + "AND resource_type = '大修基金' AND resource_id = ? AND username = 'staff1' AND result = 'SUCCESS'",
                String.valueOf(id))).isEqualTo(1L);
    }

    @Test
    void createDepositDerivesCommunityFromBuildingAndIgnoresSpoofedCommunityId() throws Exception {
        Map<String, Object> body = validDepositBody(4);
        // 前端伪造 communityId/communityName：必须被忽略，一律由 buildingId 推导
        body.put("communityId", 1L);
        body.put("communityName", "阳光花园小区");
        body.put("depositorName", "翠湖业主");
        body.put("amount", new BigDecimal("100.00"));
        body.put("voucherNo", "FD-TEST-002");

        MvcResult result = postJson("/api/fund/deposits", bearer("staff1"), body);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = okData(result);
        long id = data.path("id").asLong();
        assertThat(data.path("communityId").asLong()).isEqualTo(2L);
        assertThat(data.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(data.path("buildingId").asLong()).isEqualTo(4L);
        assertThat(data.path("buildingName").asText()).isEqualTo("1号楼");

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT community_id, building_id FROM fund_deposits WHERE id = ?", id);
        assertThat(((Number) row.get("community_id")).longValue()).isEqualTo(2L);
        assertThat(((Number) row.get("building_id")).longValue()).isEqualTo(4L);

        // 台账按楼栋 4（翠湖雅苑）更新：180000 + 100 = 180100，余额 128000 + 100 = 128100
        assertAccount(4L, "180100.00", "52000.00", "128100.00");
        assertThat(count("SELECT COUNT(*) FROM fund_accounts WHERE building_id = 1 AND deposit_total = 270000.00"))
                .isEqualTo(1L);

        JsonNode c2 = publicFund("communityId", "2");
        assertMoney(c2.path("summary").path("depositTotal"), "255100.00");
        assertMoney(c2.path("summary").path("expenditureTotal"), "70000.00");
        assertMoney(c2.path("summary").path("balance"), "185100.00");
        assertMoney(c2.path("summary").path("difference"), "0.00");
        assertThat(c2.path("summary").path("balanced").asBoolean()).isTrue();
    }

    @Test
    void createDepositInitializesMissingLedgerForNewBuilding() throws Exception {
        jdbcTemplate.update("INSERT INTO buildings (community_id, code, name) VALUES (1, 'B9', '9号楼')");
        Long newBuildingId = jdbcTemplate.queryForObject(
                "SELECT id FROM buildings WHERE community_id = 1 AND code = 'B9'", Long.class);
        assertThat(newBuildingId).isNotNull();
        assertThat(count("SELECT COUNT(*) FROM fund_accounts WHERE building_id = ?", newBuildingId)).isZero();

        Map<String, Object> body = validDepositBody(newBuildingId);
        body.put("depositorName", "9号楼业主");
        body.put("amount", new BigDecimal("500.00"));
        body.put("voucherNo", "FD-TEST-009");

        MvcResult result = postJson("/api/fund/deposits", bearer("staff1"), body);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = okData(result);
        assertThat(data.path("buildingId").asLong()).isEqualTo(newBuildingId);
        assertThat(data.path("communityId").asLong()).isEqualTo(1L);

        // 缺失台账被自动初始化并累加
        assertAccount(newBuildingId, "500.00", "0.00", "500.00");
        assertThat(count("SELECT COUNT(*) FROM fund_accounts WHERE building_id = ?", newBuildingId)).isEqualTo(1L);

        JsonNode comm1 = publicFund("communityId", "1");
        assertThat(comm1.path("buildings").size()).isEqualTo(4);
        JsonNode nb = comm1.path("buildings").get(3);
        assertThat(nb.path("buildingId").asLong()).isEqualTo(newBuildingId);
        assertMoney(nb.path("depositTotal"), "500.00");
        assertMoney(nb.path("expenditureTotal"), "0.00");
        assertMoney(nb.path("balance"), "500.00");
        assertMoney(nb.path("difference"), "0.00");
        assertThat(nb.path("balanced").asBoolean()).isTrue();
        assertThat(nb.path("depositCount").asInt()).isEqualTo(1);
        assertThat(nb.path("updatedAt").isNull()).isFalse();

        JsonNode all = publicFund();
        assertMoney(all.path("summary").path("depositTotal"), "755500.00");
        assertMoney(all.path("summary").path("balance"), "552500.00");
        assertThat(all.path("summary").path("depositCount").asInt()).isEqualTo(10);

        MvcResult reconcile = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode rec = okData(reconcile);
        assertThat(rec.path("balanced").asBoolean()).isTrue();
        assertMoney(rec.path("differenceTotal"), "0.00");
    }

    @Test
    void createExpenditureWritesFlowUpdatesLedgerAndKeepsBalanced() throws Exception {
        String today = LocalDate.now().toString();
        Map<String, Object> body = validExpenditureBody(2);
        body.put("projectName", "2号楼电梯维保测试");
        body.put("amount", new BigDecimal("2345.67"));
        body.put("expenseDate", today);
        body.put("supplier", "测试维保公司");
        body.put("description", "集成测试支出说明");
        body.put("voucherNo", "FE-TEST-001");

        MvcResult result = postJson("/api/fund/expenditures", bearer("staff1"), body);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = okData(result);
        long id = data.path("id").asLong();
        assertThat(id).isGreaterThan(5L);

        assertThat(data.path("communityId").asLong()).isEqualTo(1L);
        assertThat(data.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(data.path("buildingId").asLong()).isEqualTo(2L);
        assertThat(data.path("buildingName").asText()).isEqualTo("2号楼");
        assertThat(data.path("projectName").asText()).isEqualTo("2号楼电梯维保测试");
        assertMoney(data.path("amount"), "2345.67");
        assertThat(data.path("expenseDate").asText()).isEqualTo(today);
        assertThat(data.path("supplier").asText()).isEqualTo("测试维保公司");
        assertThat(data.path("description").asText()).isEqualTo("集成测试支出说明");
        assertThat(data.path("voucherNo").asText()).isEqualTo("FE-TEST-001");
        assertThat(data.path("createdByName").asText()).isEqualTo("张敏");
        assertThat(data.path("createdAt").asText()).isNotEmpty();

        // 流水落库
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT community_id, building_id, project_name, amount, expense_date, voucher_no, created_by "
                        + "FROM fund_expenditures WHERE id = ?", id);
        assertThat(((Number) row.get("community_id")).longValue()).isEqualTo(1L);
        assertThat(((Number) row.get("building_id")).longValue()).isEqualTo(2L);
        assertThat(row.get("project_name")).isEqualTo("2号楼电梯维保测试");
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("2345.67");
        assertThat(row.get("expense_date").toString()).isEqualTo(today);
        assertThat(((Number) row.get("created_by")).longValue()).isEqualTo(2L);
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures WHERE building_id = 2")).isEqualTo(2L);

        // 台账：支出合计 +2345.67，余额 -2345.67，缴存合计不变
        assertAccount(2L, "150000.00", "42345.67", "107654.33");

        JsonNode all = publicFund();
        assertMoney(all.path("summary").path("depositTotal"), "755000.00");
        assertMoney(all.path("summary").path("expenditureTotal"), "205345.67");
        assertMoney(all.path("summary").path("balance"), "549654.33");
        assertMoney(all.path("summary").path("difference"), "0.00");
        assertThat(all.path("summary").path("balanced").asBoolean()).isTrue();
        assertThat(all.path("summary").path("depositCount").asInt()).isEqualTo(9);
        assertThat(all.path("summary").path("expenditureCount").asInt()).isEqualTo(6);
        assertThat(ids(all.path("expenditures"), "id").get(0)).isEqualTo(id);

        JsonNode b2 = all.path("buildings").get(1);
        assertMoney(b2.path("depositTotal"), "150000.00");
        assertMoney(b2.path("expenditureTotal"), "42345.67");
        assertMoney(b2.path("balance"), "107654.33");
        assertMoney(b2.path("difference"), "0.00");
        assertThat(b2.path("balanced").asBoolean()).isTrue();
        assertThat(b2.path("expenditureCount").asInt()).isEqualTo(2);

        // 审计：登记大修基金支出
        JsonNode audit = findAudit("登记大修基金支出", String.valueOf(id));
        assertThat(audit).isNotNull();
        assertThat(audit.path("resourceType").asText()).isEqualTo("大修基金");
        assertThat(audit.path("resourceId").asText()).isEqualTo(String.valueOf(id));
        assertThat(audit.path("username").asText()).isEqualTo("staff1");
        assertThat(audit.path("operatorName").asText()).isEqualTo("张敏");
        assertThat(audit.path("result").asText()).isEqualTo("SUCCESS");
        assertThat(audit.path("method").asText()).isEqualTo("POST");
        assertThat(audit.path("path").asText()).isEqualTo("/api/fund/expenditures");
        assertThat(audit.path("detail").asText()).contains("FE-TEST-001");
    }

    @Test
    void expenditureExceedingBalanceReturns409AndWritesNothing() throws Exception {
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures")).isEqualTo(5L);
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures WHERE building_id = 3")).isZero();
        assertAccount(3L, "80000.00", "0.00", "80000.00");

        Map<String, Object> body = validExpenditureBody(3);
        body.put("projectName", "超支测试项目");
        body.put("amount", new BigDecimal("80000.01"));
        body.put("voucherNo", "FE-TEST-OVER");

        MvcResult result = postJson("/api/fund/expenditures", bearer("staff1"), body);
        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        JsonNode root = body(result);
        assertThat(root.path("code").asInt()).isEqualTo(409);
        assertThat(root.path("message").asText()).isEqualTo("大修基金余额不足");

        // 409 后无支出流水、台账与汇总不变
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures")).isEqualTo(5L);
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures WHERE building_id = 3")).isZero();
        assertThat(count("SELECT COUNT(*) FROM fund_deposits")).isEqualTo(9L);
        assertAccount(3L, "80000.00", "0.00", "80000.00");

        JsonNode all = publicFund();
        assertMoney(all.path("summary").path("depositTotal"), "755000.00");
        assertMoney(all.path("summary").path("expenditureTotal"), "203000.00");
        assertMoney(all.path("summary").path("balance"), "552000.00");
        assertThat(all.path("summary").path("balanced").asBoolean()).isTrue();

        // 失败同样写入审计（result=FAILURE），便于追踪被拒绝的超支登记
        List<Map<String, Object>> failures = jdbcTemplate.queryForList(
                "SELECT summary, detail FROM audit_logs WHERE action = '登记大修基金支出' "
                        + "AND resource_type = '大修基金' AND username = 'staff1' AND result = 'FAILURE' "
                        + "ORDER BY id DESC LIMIT 1");
        assertThat(failures).hasSize(1);
        assertThat((String) failures.get(0).get("detail")).contains("大修基金余额不足");
        assertThat((String) failures.get(0).get("detail")).contains("FE-TEST-OVER");
    }

    @Test
    void expenditureEqualToBalanceIsAllowedAndThenBalanceCannotGoNegative() throws Exception {
        // 楼栋 3 余额 80000，恰好全部支出应成功，余额归零且仍平衡
        Map<String, Object> body = validExpenditureBody(3);
        body.put("projectName", "余额清零测试项目");
        body.put("amount", new BigDecimal("80000.00"));
        body.put("voucherNo", "FE-TEST-EXACT");

        MvcResult result = postJson("/api/fund/expenditures", bearer("staff1"), body);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = okData(result);
        long id = data.path("id").asLong();
        assertMoney(data.path("amount"), "80000.00");

        assertAccount(3L, "80000.00", "80000.00", "0.00");
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures WHERE building_id = 3")).isEqualTo(1L);

        JsonNode all = publicFund();
        assertMoney(all.path("summary").path("depositTotal"), "755000.00");
        assertMoney(all.path("summary").path("expenditureTotal"), "283000.00");
        assertMoney(all.path("summary").path("balance"), "472000.00");
        assertMoney(all.path("summary").path("difference"), "0.00");
        assertThat(all.path("summary").path("balanced").asBoolean()).isTrue();
        JsonNode b3 = all.path("buildings").get(2);
        assertMoney(b3.path("balance"), "0.00");
        assertMoney(b3.path("difference"), "0.00");
        assertThat(b3.path("balanced").asBoolean()).isTrue();

        // 余额为 0 后，再支出 0.01 必须 409，且不产生第二条流水
        Map<String, Object> over = validExpenditureBody(3);
        over.put("projectName", "余额为零再支出");
        over.put("amount", new BigDecimal("0.01"));
        over.put("voucherNo", "FE-TEST-ZERO");
        MvcResult rejected = postJson("/api/fund/expenditures", bearer("staff1"), over);
        assertThat(rejected.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(rejected).path("message").asText()).isEqualTo("大修基金余额不足");
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures WHERE building_id = 3")).isEqualTo(1L);
        assertAccount(3L, "80000.00", "80000.00", "0.00");
        assertThat(count("SELECT COUNT(*) FROM audit_logs WHERE action = '登记大修基金支出' "
                + "AND resource_id = ? AND result = 'SUCCESS'", String.valueOf(id))).isEqualTo(1L);
    }

    @Test
    void invalidDepositRequestsAreRejectedWith400() throws Exception {
        Map<String, Object> b = validDepositBody(1);
        b.put("amount", BigDecimal.ZERO);
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b), "缴存金额必须大于 0");

        b = validDepositBody(1);
        b.put("amount", new BigDecimal("-10.00"));
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b), "缴存金额必须大于 0");

        b = validDepositBody(1);
        b.put("amount", new BigDecimal("1.234"));
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b),
                "缴存金额最多 2 位小数且整数部分不超过 12 位");

        b = validDepositBody(1);
        b.remove("amount");
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b), "缴存金额不能为空");

        b = validDepositBody(1);
        b.remove("depositDate");
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b), "缴存日期不能为空");

        b = validDepositBody(1);
        b.put("depositDate", "2026/12/01");
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b), "请求体格式不正确");

        b = validDepositBody(1);
        b.remove("depositorName");
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b), "缴存人不能为空");

        b = validDepositBody(1);
        b.put("depositorName", "   ");
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b), "缴存人不能为空");

        b = validDepositBody(1);
        b.remove("buildingId");
        assertBadRequest(postJson("/api/fund/deposits", bearer("staff1"), b), "楼栋不能为空");

        // 非法 JSON
        MvcResult malformed = mockMvc.perform(post("/api/fund/deposits")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not-json"))
                .andReturn();
        assertBadRequest(malformed, "请求体格式不正确");

        // 全部校验失败均不得落库
        assertThat(count("SELECT COUNT(*) FROM fund_deposits")).isEqualTo(9L);
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures")).isEqualTo(5L);
        assertAccount(1L, "270000.00", "93000.00", "177000.00");
    }

    @Test
    void invalidExpenditureRequestsAreRejectedWith400() throws Exception {
        Map<String, Object> b = validExpenditureBody(1);
        b.put("amount", BigDecimal.ZERO);
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b), "支出金额必须大于 0");

        b = validExpenditureBody(1);
        b.put("amount", new BigDecimal("-0.01"));
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b), "支出金额必须大于 0");

        b = validExpenditureBody(1);
        b.put("amount", new BigDecimal("2.345"));
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b),
                "支出金额最多 2 位小数且整数部分不超过 12 位");

        b = validExpenditureBody(1);
        b.remove("amount");
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b), "支出金额不能为空");

        b = validExpenditureBody(1);
        b.remove("projectName");
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b), "项目名称不能为空");

        b = validExpenditureBody(1);
        b.put("projectName", "  ");
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b), "项目名称不能为空");

        b = validExpenditureBody(1);
        b.remove("expenseDate");
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b), "支出日期不能为空");

        b = validExpenditureBody(1);
        b.put("expenseDate", "2026/12/01");
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b), "请求体格式不正确");

        b = validExpenditureBody(1);
        b.remove("buildingId");
        assertBadRequest(postJson("/api/fund/expenditures", bearer("staff1"), b), "楼栋不能为空");

        assertThat(count("SELECT COUNT(*) FROM fund_deposits")).isEqualTo(9L);
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures")).isEqualTo(5L);
        assertAccount(1L, "270000.00", "93000.00", "177000.00");
    }

    @Test
    void unknownBuildingIsRejectedWith404() throws Exception {
        Map<String, Object> deposit = validDepositBody(999999L);
        MvcResult depositResult = postJson("/api/fund/deposits", bearer("staff1"), deposit);
        assertThat(depositResult.getResponse().getStatus()).isEqualTo(404);
        assertThat(body(depositResult).path("code").asInt()).isEqualTo(404);
        assertThat(body(depositResult).path("message").asText()).isEqualTo("楼栋不存在");

        Map<String, Object> expenditure = validExpenditureBody(999999L);
        MvcResult expenditureResult = postJson("/api/fund/expenditures", bearer("staff1"), expenditure);
        assertThat(expenditureResult.getResponse().getStatus()).isEqualTo(404);
        assertThat(body(expenditureResult).path("code").asInt()).isEqualTo(404);
        assertThat(body(expenditureResult).path("message").asText()).isEqualTo("楼栋不存在");

        assertThat(count("SELECT COUNT(*) FROM fund_deposits")).isEqualTo(9L);
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures")).isEqualTo(5L);
        assertThat(count("SELECT COUNT(*) FROM fund_accounts")).isEqualTo(5L);
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode findAudit(String action, String resourceId) throws Exception {
        JsonNode page = getOk("/api/admin/audit-logs", "admin", "action", action, "size", "100");
        for (JsonNode log : page.path("list")) {
            if (resourceId.equals(log.path("resourceId").asText())
                    && "staff1".equals(log.path("username").asText())
                    && "SUCCESS".equals(log.path("result").asText())) {
                return log;
            }
        }
        return null;
    }

    private void assertBadRequest(MvcResult result, String expectedMessage) throws Exception {
        assertThat(result.getResponse().getStatus()).as("HTTP status").isEqualTo(400);
        JsonNode root = body(result);
        assertThat(root.path("code").asInt()).isEqualTo(400);
        assertThat(root.path("message").asText()).isEqualTo(expectedMessage);
    }
}
