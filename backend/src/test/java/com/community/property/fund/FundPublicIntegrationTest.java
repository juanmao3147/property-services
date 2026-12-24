package com.community.property.fund;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 大修基金公共公示（无需登录）：seed 平衡口径、community/building 过滤、无台账楼栋按 0 处理、排序。
 */
@Transactional
class FundPublicIntegrationTest extends FundTestSupport {

    @Test
    void publicEndpointIsAnonymousAndSeedLedgerIsBalanced() throws Exception {
        JsonNode data = publicFund();
        JsonNode summary = data.path("summary");

        // seed：缴存 755000.00 - 支出 203000.00 = 台账余额 552000.00
        assertMoney(summary.path("depositTotal"), "755000.00");
        assertMoney(summary.path("expenditureTotal"), "203000.00");
        assertMoney(summary.path("balance"), "552000.00");
        assertMoney(summary.path("difference"), "0.00");
        assertThat(summary.path("balanced").asBoolean()).isTrue();
        assertThat(summary.path("depositCount").asInt()).isEqualTo(9);
        assertThat(summary.path("expenditureCount").asInt()).isEqualTo(5);
        assertThat(summary.path("depositTotal").decimalValue()
                .subtract(summary.path("expenditureTotal").decimalValue()))
                .isEqualByComparingTo(summary.path("balance").decimalValue());
        assertDateTime(data.path("checkedAt").asText());

        // buildings：communityId, buildingId 升序，共 5 栋
        JsonNode buildings = data.path("buildings");
        assertThat(buildings.size()).isEqualTo(5);
        assertThat(ids(buildings, "buildingId")).containsExactly(1L, 2L, 3L, 4L, 5L);
        assertThat(ids(buildings, "communityId")).containsExactly(1L, 1L, 1L, 2L, 2L);

        JsonNode b1 = buildings.get(0);
        assertThat(b1.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(b1.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertMoney(b1.path("depositTotal"), "270000.00");
        assertMoney(b1.path("expenditureTotal"), "93000.00");
        assertMoney(b1.path("balance"), "177000.00");
        assertMoney(b1.path("difference"), "0.00");
        assertThat(b1.path("balanced").asBoolean()).isTrue();
        assertThat(b1.path("depositCount").asInt()).isEqualTo(3);
        assertThat(b1.path("expenditureCount").asInt()).isEqualTo(2);
        assertDateTime(b1.path("updatedAt").asText());

        JsonNode b5 = buildings.get(4);
        assertThat(b5.path("buildingName").asText()).isEqualTo("2号楼");
        assertThat(b5.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertMoney(b5.path("depositTotal"), "75000.00");
        assertMoney(b5.path("expenditureTotal"), "18000.00");
        assertMoney(b5.path("balance"), "57000.00");
        assertThat(b5.path("depositCount").asInt()).isEqualTo(1);
        assertThat(b5.path("expenditureCount").asInt()).isEqualTo(1);

        for (JsonNode building : buildings) {
            assertThat(building.path("balanced").asBoolean()).isTrue();
            assertMoney(building.path("difference"), "0.00");
            assertThat(building.path("depositTotal").decimalValue()
                    .subtract(building.path("expenditureTotal").decimalValue()))
                    .isEqualByComparingTo(building.path("balance").decimalValue());
        }
        assertSummaryMatchesBuildings(data);

        // deposits：depositDate DESC, id DESC；共 9 条
        JsonNode deposits = data.path("deposits");
        assertThat(deposits.size()).isEqualTo(9);
        assertThat(ids(deposits, "id")).containsExactly(8L, 3L, 9L, 5L, 6L, 2L, 4L, 1L, 7L);
        assertDateOrder(deposits, "depositDate");
        JsonNode d0 = deposits.get(0);
        assertThat(d0.path("communityId").asLong()).isEqualTo(2L);
        assertThat(d0.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(d0.path("buildingId").asLong()).isEqualTo(4L);
        assertThat(d0.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(d0.path("depositorName").asText()).isEqualTo("周舟");
        assertThat(d0.path("roomNo").asText()).isEqualTo("1-102");
        assertMoney(d0.path("amount"), "70000.00");
        assertDate(d0.path("depositDate").asText());
        assertThat(d0.path("voucherNo").asText()).isEqualTo("FD-2026-008");
        assertThat(d0.path("remark").asText()).isEqualTo("住宅专项维修资金续缴");
        assertThat(d0.path("createdByName").asText()).isEqualTo("李强");
        assertThat(d0.path("createdAt").asText()).isNotEmpty();
        // 张敏登记的缴存（id=1）也带出真实姓名
        JsonNode zhangminDeposit = findById(deposits, 1L);
        assertThat(zhangminDeposit.path("createdByName").asText()).isEqualTo("张敏");

        // expenditures：expenseDate DESC, id DESC；共 5 条
        JsonNode expenditures = data.path("expenditures");
        assertThat(expenditures.size()).isEqualTo(5);
        assertThat(ids(expenditures, "id")).containsExactly(5L, 2L, 4L, 3L, 1L);
        assertDateOrder(expenditures, "expenseDate");
        JsonNode e0 = expenditures.get(0);
        assertThat(e0.path("communityId").asLong()).isEqualTo(2L);
        assertThat(e0.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(e0.path("buildingId").asLong()).isEqualTo(5L);
        assertThat(e0.path("buildingName").asText()).isEqualTo("2号楼");
        assertThat(e0.path("projectName").asText()).isEqualTo("2号楼楼道照明节能改造");
        assertMoney(e0.path("amount"), "18000.00");
        assertDate(e0.path("expenseDate").asText());
        assertThat(e0.path("supplier").asText()).isEqualTo("杭州亮景照明有限公司");
        assertThat(e0.path("description").asText()).contains("雷达感应");
        assertThat(e0.path("voucherNo").asText()).isEqualTo("FE-2026-005");
        assertThat(e0.path("createdByName").asText()).isEqualTo("李强");
        assertThat(e0.path("createdAt").asText()).isNotEmpty();
    }

    @Test
    void publicFilterByCommunityNarrowsSummaryBuildingsAndFlows() throws Exception {
        // 阳光花园小区：缴存 500000 - 支出 133000 = 余额 367000
        JsonNode c1 = publicFund("communityId", "1");
        JsonNode s1 = c1.path("summary");
        assertMoney(s1.path("depositTotal"), "500000.00");
        assertMoney(s1.path("expenditureTotal"), "133000.00");
        assertMoney(s1.path("balance"), "367000.00");
        assertMoney(s1.path("difference"), "0.00");
        assertThat(s1.path("balanced").asBoolean()).isTrue();
        assertThat(s1.path("depositCount").asInt()).isEqualTo(6);
        assertThat(s1.path("expenditureCount").asInt()).isEqualTo(3);

        assertThat(ids(c1.path("buildings"), "buildingId")).containsExactly(1L, 2L, 3L);
        assertThat(ids(c1.path("deposits"), "id")).containsExactly(3L, 5L, 6L, 2L, 4L, 1L);
        assertThat(ids(c1.path("expenditures"), "id")).containsExactly(2L, 3L, 1L);
        c1.path("deposits").forEach(d -> assertThat(d.path("communityId").asLong()).isEqualTo(1L));
        c1.path("expenditures").forEach(e -> assertThat(e.path("communityId").asLong()).isEqualTo(1L));
        assertSummaryMatchesBuildings(c1);

        // 翠湖雅苑：缴存 255000 - 支出 70000 = 余额 185000
        JsonNode c2 = publicFund("communityId", "2");
        JsonNode s2 = c2.path("summary");
        assertMoney(s2.path("depositTotal"), "255000.00");
        assertMoney(s2.path("expenditureTotal"), "70000.00");
        assertMoney(s2.path("balance"), "185000.00");
        assertMoney(s2.path("difference"), "0.00");
        assertThat(s2.path("balanced").asBoolean()).isTrue();
        assertThat(s2.path("depositCount").asInt()).isEqualTo(3);
        assertThat(s2.path("expenditureCount").asInt()).isEqualTo(2);
        assertThat(ids(c2.path("buildings"), "buildingId")).containsExactly(4L, 5L);
        assertThat(ids(c2.path("deposits"), "id")).containsExactly(8L, 9L, 7L);
        assertThat(ids(c2.path("expenditures"), "id")).containsExactly(5L, 4L);
        assertSummaryMatchesBuildings(c2);

        // 不存在的小区：全部按 0 处理，balanced=true
        JsonNode empty = publicFund("communityId", "999");
        assertMoney(empty.path("summary").path("depositTotal"), "0.00");
        assertMoney(empty.path("summary").path("expenditureTotal"), "0.00");
        assertMoney(empty.path("summary").path("balance"), "0.00");
        assertMoney(empty.path("summary").path("difference"), "0.00");
        assertThat(empty.path("summary").path("balanced").asBoolean()).isTrue();
        assertThat(empty.path("summary").path("depositCount").asInt()).isZero();
        assertThat(empty.path("summary").path("expenditureCount").asInt()).isZero();
        assertThat(empty.path("buildings").size()).isZero();
        assertThat(empty.path("deposits").size()).isZero();
        assertThat(empty.path("expenditures").size()).isZero();

        // 前端常传空字符串参数：按未传处理，回退到全量口径
        JsonNode blankParams = publicFund("communityId", "", "buildingId", "");
        assertMoney(blankParams.path("summary").path("depositTotal"), "755000.00");
        assertMoney(blankParams.path("summary").path("balance"), "552000.00");
        assertThat(blankParams.path("buildings").size()).isEqualTo(5);
        assertThat(blankParams.path("deposits").size()).isEqualTo(9);
        assertThat(blankParams.path("expenditures").size()).isEqualTo(5);
    }

    @Test
    void publicFilterByBuildingNarrowsSummaryAndFlowsButNotBuildings() throws Exception {
        // 传 buildingId 时 summary 仅该楼栋，buildings 仍为 communityId 范围内全部楼栋
        JsonNode b1 = publicFund("communityId", "1", "buildingId", "1");
        JsonNode s1 = b1.path("summary");
        assertMoney(s1.path("depositTotal"), "270000.00");
        assertMoney(s1.path("expenditureTotal"), "93000.00");
        assertMoney(s1.path("balance"), "177000.00");
        assertMoney(s1.path("difference"), "0.00");
        assertThat(s1.path("balanced").asBoolean()).isTrue();
        assertThat(s1.path("depositCount").asInt()).isEqualTo(3);
        assertThat(s1.path("expenditureCount").asInt()).isEqualTo(2);
        assertThat(ids(b1.path("buildings"), "buildingId")).containsExactly(1L, 2L, 3L);
        assertThat(ids(b1.path("deposits"), "id")).containsExactly(3L, 2L, 1L);
        assertThat(ids(b1.path("expenditures"), "id")).containsExactly(2L, 1L);
        b1.path("deposits").forEach(d -> assertThat(d.path("buildingId").asLong()).isEqualTo(1L));
        b1.path("expenditures").forEach(e -> assertThat(e.path("buildingId").asLong()).isEqualTo(1L));

        // 只传 buildingId：summary/流水仅该楼栋，buildings 为全部 5 栋
        JsonNode onlyBuilding = publicFund("buildingId", "1");
        assertMoney(onlyBuilding.path("summary").path("depositTotal"), "270000.00");
        assertMoney(onlyBuilding.path("summary").path("expenditureTotal"), "93000.00");
        assertMoney(onlyBuilding.path("summary").path("balance"), "177000.00");
        assertThat(onlyBuilding.path("summary").path("depositCount").asInt()).isEqualTo(3);
        assertThat(onlyBuilding.path("summary").path("expenditureCount").asInt()).isEqualTo(2);
        assertThat(onlyBuilding.path("buildings").size()).isEqualTo(5);
        assertThat(ids(onlyBuilding.path("deposits"), "id")).containsExactly(3L, 2L, 1L);
        assertThat(ids(onlyBuilding.path("expenditures"), "id")).containsExactly(2L, 1L);

        // buildingId=2：缴存 150000 - 支出 40000 = 余额 110000
        JsonNode b2 = publicFund("buildingId", "2");
        assertMoney(b2.path("summary").path("depositTotal"), "150000.00");
        assertMoney(b2.path("summary").path("expenditureTotal"), "40000.00");
        assertMoney(b2.path("summary").path("balance"), "110000.00");
        assertThat(b2.path("summary").path("depositCount").asInt()).isEqualTo(2);
        assertThat(b2.path("summary").path("expenditureCount").asInt()).isEqualTo(1);
        assertThat(ids(b2.path("deposits"), "id")).containsExactly(5L, 4L);
        assertThat(ids(b2.path("expenditures"), "id")).containsExactly(3L);

        // buildingId=3：仅缴存 80000，无支出
        JsonNode b3 = publicFund("buildingId", "3");
        assertMoney(b3.path("summary").path("depositTotal"), "80000.00");
        assertMoney(b3.path("summary").path("expenditureTotal"), "0.00");
        assertMoney(b3.path("summary").path("balance"), "80000.00");
        assertMoney(b3.path("summary").path("difference"), "0.00");
        assertThat(b3.path("summary").path("balanced").asBoolean()).isTrue();
        assertThat(b3.path("summary").path("depositCount").asInt()).isEqualTo(1);
        assertThat(b3.path("summary").path("expenditureCount").asInt()).isZero();
        assertThat(ids(b3.path("deposits"), "id")).containsExactly(6L);
        assertThat(b3.path("expenditures").size()).isZero();

        // buildingId 不属于 communityId 时，summary/流水为空，buildings 仍为该小区全部楼栋
        JsonNode mismatch = publicFund("communityId", "1", "buildingId", "4");
        assertMoney(mismatch.path("summary").path("depositTotal"), "0.00");
        assertMoney(mismatch.path("summary").path("balance"), "0.00");
        assertThat(mismatch.path("summary").path("balanced").asBoolean()).isTrue();
        assertThat(mismatch.path("summary").path("depositCount").asInt()).isZero();
        assertThat(mismatch.path("buildings").size()).isEqualTo(3);
        assertThat(mismatch.path("deposits").size()).isZero();
        assertThat(mismatch.path("expenditures").size()).isZero();
    }

    @Test
    void buildingsWithoutLedgerOrFlowsAreZeroAndBalanced() throws Exception {
        jdbcTemplate.update("INSERT INTO buildings (community_id, code, name) VALUES (1, 'B9', '9号楼')");
        Long newBuildingId = jdbcTemplate.queryForObject(
                "SELECT id FROM buildings WHERE community_id = 1 AND code = 'B9'", Long.class);
        assertThat(newBuildingId).isNotNull();

        JsonNode data = publicFund("communityId", "1");
        assertThat(data.path("buildings").size()).isEqualTo(4);
        JsonNode newBuilding = data.path("buildings").get(3);
        assertThat(newBuilding.path("buildingId").asLong()).isEqualTo(newBuildingId);
        assertThat(newBuilding.path("buildingName").asText()).isEqualTo("9号楼");
        assertThat(newBuilding.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertMoney(newBuilding.path("depositTotal"), "0.00");
        assertMoney(newBuilding.path("expenditureTotal"), "0.00");
        assertMoney(newBuilding.path("balance"), "0.00");
        assertMoney(newBuilding.path("difference"), "0.00");
        assertThat(newBuilding.path("balanced").asBoolean()).isTrue();
        assertThat(newBuilding.path("depositCount").asInt()).isZero();
        assertThat(newBuilding.path("expenditureCount").asInt()).isZero();
        assertThat(newBuilding.path("updatedAt").isNull()).isTrue();

        // 新增空楼栋不改变既有汇总
        assertMoney(data.path("summary").path("depositTotal"), "500000.00");
        assertMoney(data.path("summary").path("expenditureTotal"), "133000.00");
        assertMoney(data.path("summary").path("balance"), "367000.00");
        assertThat(data.path("summary").path("depositCount").asInt()).isEqualTo(6);
        assertThat(data.path("summary").path("expenditureCount").asInt()).isEqualTo(3);

        // 对账同样把无流水/无台账楼栋按 0 处理并判定 balanced=true
        MvcResult reconcile = mockMvc.perform(post("/api/fund/reconcile")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode rec = okData(reconcile);
        assertThat(rec.path("balanced").asBoolean()).isTrue();
        assertMoney(rec.path("differenceTotal"), "0.00");
        // 对账不传 communityId 时覆盖全部楼栋：5 栋种子 + 新增 1 栋
        assertThat(rec.path("buildings").size()).isEqualTo(6);
        JsonNode recNew = rec.path("buildings").get(3);
        assertThat(recNew.path("buildingId").asLong()).isEqualTo(newBuildingId);
        assertMoney(recNew.path("difference"), "0.00");
        assertThat(recNew.path("balanced").asBoolean()).isTrue();
    }

    @Test
    void amountsAndDatesAreSerializedInContractFormat() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/fund/public"))
                .andExpect(status().isOk())
                .andReturn();
        String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        // 金额必须是 JSON 数字且保留 2 位小数
        assertThat(raw).contains("\"depositTotal\":755000.00");
        assertThat(raw).contains("\"expenditureTotal\":203000.00");
        assertThat(raw).contains("\"balance\":552000.00");
        assertThat(raw).contains("\"difference\":0.00");
        assertThat(raw).contains("\"depositTotal\":270000.00");
        assertThat(raw).contains("\"amount\":120000.00");

        // 日期 yyyy-MM-dd，时间 yyyy-MM-dd HH:mm:ss
        assertThat(raw).containsPattern("\"depositDate\":\"\\d{4}-\\d{2}-\\d{2}\"");
        assertThat(raw).containsPattern("\"expenseDate\":\"\\d{4}-\\d{2}-\\d{2}\"");
        assertThat(raw).containsPattern("\"checkedAt\":\"\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\"");
        assertThat(raw).containsPattern("\"updatedAt\":\"\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\"");
    }

    @Test
    void publicEndpointIsGetOnly() throws Exception {
        mockMvc.perform(post("/api/fund/public"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value(405));
    }

    // ---------------------------------------------------------------- helpers

    private void assertSummaryMatchesBuildings(JsonNode data) {
        JsonNode summary = data.path("summary");
        JsonNode buildings = data.path("buildings");
        BigDecimal deposit = BigDecimal.ZERO;
        BigDecimal expenditure = BigDecimal.ZERO;
        BigDecimal balance = BigDecimal.ZERO;
        int depositCount = 0;
        int expenditureCount = 0;
        for (JsonNode b : buildings) {
            deposit = deposit.add(b.path("depositTotal").decimalValue());
            expenditure = expenditure.add(b.path("expenditureTotal").decimalValue());
            balance = balance.add(b.path("balance").decimalValue());
            depositCount += b.path("depositCount").asInt();
            expenditureCount += b.path("expenditureCount").asInt();
        }
        assertThat(summary.path("depositTotal").decimalValue()).isEqualByComparingTo(deposit);
        assertThat(summary.path("expenditureTotal").decimalValue()).isEqualByComparingTo(expenditure);
        assertThat(summary.path("balance").decimalValue()).isEqualByComparingTo(balance);
        assertThat(summary.path("depositCount").asInt()).isEqualTo(depositCount);
        assertThat(summary.path("expenditureCount").asInt()).isEqualTo(expenditureCount);
    }

    private static void assertDateOrder(JsonNode array, String field) {
        LocalDate previous = null;
        for (JsonNode node : array) {
            LocalDate current = LocalDate.parse(node.path(field).asText());
            if (previous != null) {
                assertThat(current).isBeforeOrEqualTo(previous);
            }
            previous = current;
        }
    }

    private static JsonNode findById(JsonNode array, long id) {
        for (JsonNode node : array) {
            if (node.path("id").asLong() == id) {
                return node;
            }
        }
        throw new AssertionError("id " + id + " not found in " + array);
    }
}
