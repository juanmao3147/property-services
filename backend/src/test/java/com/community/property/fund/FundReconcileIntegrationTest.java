package com.community.property.fund;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 大修基金对账：重新汇总流水与台账比对；人为篡改 fund_accounts.balance 必须被发现，且不自动改账。
 */
@Transactional
class FundReconcileIntegrationTest extends FundTestSupport {

    @Test
    void reconcileSeedIsBalancedAndDoesNotRewriteLedger() throws Exception {
        List<Map<String, Object>> before = jdbcTemplate.queryForList(
                "SELECT building_id, deposit_total, expenditure_total, balance, updated_at "
                        + "FROM fund_accounts ORDER BY building_id");

        MvcResult result = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = okData(result);
        assertThat(data.path("balanced").asBoolean()).isTrue();
        assertMoney(data.path("differenceTotal"), "0.00");
        assertDateTime(data.path("checkedAt").asText());

        JsonNode buildings = data.path("buildings");
        assertThat(buildings.size()).isEqualTo(5);
        assertThat(ids(buildings, "buildingId")).containsExactly(1L, 2L, 3L, 4L, 5L);
        for (JsonNode b : buildings) {
            assertThat(b.path("balanced").asBoolean()).isTrue();
            assertMoney(b.path("difference"), "0.00");
            assertThat(b.path("depositTotal").decimalValue()
                    .subtract(b.path("expenditureTotal").decimalValue()))
                    .isEqualByComparingTo(b.path("balance").decimalValue());
            assertThat(b.path("depositCount").isInt()).isTrue();
            assertThat(b.path("expenditureCount").isInt()).isTrue();
            assertThat(b.path("communityName").asText()).isNotBlank();
            assertThat(b.path("buildingName").asText()).isNotBlank();
            assertThat(b.path("updatedAt").asText()).isNotBlank();
        }
        JsonNode b1 = buildings.get(0);
        assertMoney(b1.path("depositTotal"), "270000.00");
        assertMoney(b1.path("expenditureTotal"), "93000.00");
        assertMoney(b1.path("balance"), "177000.00");
        assertThat(b1.path("depositCount").asInt()).isEqualTo(3);
        assertThat(b1.path("expenditureCount").asInt()).isEqualTo(2);

        // 对账只读：台账所有字段（含 updated_at）完全未被改写
        List<Map<String, Object>> after = jdbcTemplate.queryForList(
                "SELECT building_id, deposit_total, expenditure_total, balance, updated_at "
                        + "FROM fund_accounts ORDER BY building_id");
        assertThat(after).isEqualTo(before);

        // 审计：校验大修基金账目 / 大修基金
        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT action, resource_type, username, user_name, result, method, path "
                        + "FROM audit_logs WHERE action = '校验大修基金账目' AND username = 'staff1' "
                        + "ORDER BY id DESC LIMIT 1");
        assertThat(audit.get("action")).isEqualTo("校验大修基金账目");
        assertThat(audit.get("resource_type")).isEqualTo("大修基金");
        assertThat(audit.get("user_name")).isEqualTo("张敏");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");
        assertThat(audit.get("method")).isEqualTo("POST");
        assertThat(audit.get("path")).isEqualTo("/api/fund/reconcile");

        // 管理员也可对账
        MvcResult adminResult = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(okData(adminResult).path("balanced").asBoolean()).isTrue();
    }

    @Test
    void reconcileDetectsTamperedLedgerBalance() throws Exception {
        jdbcTemplate.update("UPDATE fund_accounts SET balance = balance + 100.00 WHERE building_id = 1");
        assertAccount(1L, "270000.00", "93000.00", "177100.00");

        MvcResult result = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = okData(result);

        // 270000 - 93000 - 177100 = -100.00
        assertThat(data.path("balanced").asBoolean()).isFalse();
        assertMoney(data.path("differenceTotal"), "-100.00");
        assertDateTime(data.path("checkedAt").asText());

        JsonNode buildings = data.path("buildings");
        assertThat(buildings.size()).isEqualTo(5);
        JsonNode b1 = buildings.get(0);
        assertThat(b1.path("buildingId").asLong()).isEqualTo(1L);
        assertMoney(b1.path("depositTotal"), "270000.00");
        assertMoney(b1.path("expenditureTotal"), "93000.00");
        assertMoney(b1.path("balance"), "177100.00");
        assertMoney(b1.path("difference"), "-100.00");
        assertThat(b1.path("balanced").asBoolean()).isFalse();
        for (int i = 1; i < buildings.size(); i++) {
            assertMoney(buildings.get(i).path("difference"), "0.00");
            assertThat(buildings.get(i).path("balanced").asBoolean()).isTrue();
        }

        // 不自动改账：余额仍是 177100.00，再次对账仍是不平衡
        assertAccount(1L, "270000.00", "93000.00", "177100.00");
        MvcResult again = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(okData(again).path("balanced").asBoolean()).isFalse();
        assertMoney(okData(again).path("differenceTotal"), "-100.00");
        assertAccount(1L, "270000.00", "93000.00", "177100.00");

        // 公共公示同口径暴露不平衡：difference = -100.00，balanced = false
        JsonNode publicData = publicFund();
        JsonNode summary = publicData.path("summary");
        assertMoney(summary.path("depositTotal"), "755000.00");
        assertMoney(summary.path("expenditureTotal"), "203000.00");
        assertMoney(summary.path("balance"), "552100.00");
        assertMoney(summary.path("difference"), "-100.00");
        assertThat(summary.path("balanced").asBoolean()).isFalse();
        JsonNode publicB1 = publicData.path("buildings").get(0);
        assertMoney(publicB1.path("balance"), "177100.00");
        assertMoney(publicB1.path("difference"), "-100.00");
        assertThat(publicB1.path("balanced").asBoolean()).isFalse();
    }

    @Test
    void reconcileAggregatesDifferenceTotalAcrossBuildings() throws Exception {
        jdbcTemplate.update("UPDATE fund_accounts SET balance = balance + 100.00 WHERE building_id = 1");
        jdbcTemplate.update("UPDATE fund_accounts SET balance = balance - 50.00 WHERE building_id = 2");
        assertAccount(2L, "150000.00", "40000.00", "109950.00");

        MvcResult result = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = okData(result);

        // 1 号楼 -100.00，2 号楼 +50.00，合计 -50.00；一栋不平衡即整体不平衡
        assertThat(data.path("balanced").asBoolean()).isFalse();
        assertMoney(data.path("differenceTotal"), "-50.00");
        JsonNode b1 = data.path("buildings").get(0);
        JsonNode b2 = data.path("buildings").get(1);
        assertMoney(b1.path("difference"), "-100.00");
        assertThat(b1.path("balanced").asBoolean()).isFalse();
        assertMoney(b2.path("difference"), "50.00");
        assertThat(b2.path("balanced").asBoolean()).isFalse();
        for (int i = 2; i < data.path("buildings").size(); i++) {
            assertThat(data.path("buildings").get(i).path("balanced").asBoolean()).isTrue();
        }

        assertAccount(1L, "270000.00", "93000.00", "177100.00");
        assertAccount(2L, "150000.00", "40000.00", "109950.00");

        JsonNode publicData = publicFund();
        assertMoney(publicData.path("summary").path("difference"), "-50.00");
        assertThat(publicData.path("summary").path("balanced").asBoolean()).isFalse();
    }

    @Test
    void reconcileDetectsMissingLedgerWhenFlowsExist() throws Exception {
        jdbcTemplate.update("DELETE FROM fund_accounts WHERE building_id = 3");

        MvcResult result = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = okData(result);

        // 3 号楼有 80000 缴存流水但台账缺失（按 0 取余额）→ difference=80000，发现不平衡
        assertThat(data.path("balanced").asBoolean()).isFalse();
        assertMoney(data.path("differenceTotal"), "80000.00");
        JsonNode b3 = data.path("buildings").get(2);
        assertThat(b3.path("buildingId").asLong()).isEqualTo(3L);
        assertMoney(b3.path("depositTotal"), "80000.00");
        assertMoney(b3.path("expenditureTotal"), "0.00");
        assertMoney(b3.path("balance"), "0.00");
        assertMoney(b3.path("difference"), "80000.00");
        assertThat(b3.path("balanced").asBoolean()).isFalse();
        assertThat(b3.path("updatedAt").isNull()).isTrue();
        assertThat(b3.path("depositCount").asInt()).isEqualTo(1);
        assertThat(b3.path("expenditureCount").asInt()).isZero();

        // 对账不自动补建台账
        assertThat(count("SELECT COUNT(*) FROM fund_accounts")).isEqualTo(4L);
        assertThat(count("SELECT COUNT(*) FROM fund_accounts WHERE building_id = 3")).isZero();

        JsonNode publicData = publicFund();
        assertMoney(publicData.path("summary").path("balance"), "472000.00");
        assertMoney(publicData.path("summary").path("difference"), "80000.00");
        assertThat(publicData.path("summary").path("balanced").asBoolean()).isFalse();
    }

    @Test
    void reconcileCanBeScopedToCommunity() throws Exception {
        // 篡改 2 号小区 4 号楼台账 +100
        jdbcTemplate.update("UPDATE fund_accounts SET balance = balance + 100.00 WHERE building_id = 4");

        MvcResult scoped = mockMvc.perform(post("/api/fund/reconcile")
                        .param("communityId", "1")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode scopedData = okData(scoped);
        assertThat(scopedData.path("buildings").size()).isEqualTo(3);
        assertThat(ids(scopedData.path("buildings"), "buildingId")).containsExactly(1L, 2L, 3L);
        assertThat(scopedData.path("balanced").asBoolean()).isTrue();
        assertMoney(scopedData.path("differenceTotal"), "0.00");

        // 全量对账则能发现 2 号小区的不平衡
        MvcResult all = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode allData = okData(all);
        assertThat(allData.path("buildings").size()).isEqualTo(5);
        assertThat(allData.path("balanced").asBoolean()).isFalse();
        assertMoney(allData.path("differenceTotal"), "-100.00");
        JsonNode b4 = allData.path("buildings").get(3);
        assertThat(b4.path("buildingId").asLong()).isEqualTo(4L);
        assertMoney(b4.path("difference"), "-100.00");
        assertThat(b4.path("balanced").asBoolean()).isFalse();
    }
}
