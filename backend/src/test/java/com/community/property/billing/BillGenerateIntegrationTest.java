package com.community.property.billing;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 月度账单生成：金额正确（物业费=面积×单价、停车费=标准价）、到期日、账单号、
 * 幂等（同账期重复 created=0）、未来账期 400、社区过滤、仅 ACTIVE 标准/车位、
 * 聚合通知与审计。
 */
@Transactional
class BillGenerateIntegrationTest extends BillingTestSupport {

    private static final YearMonth CURRENT = YearMonth.now(ZoneId.of("Asia/Shanghai"));
    private static final YearMonth TARGET = CURRENT.minusMonths(2);
    private static final String TARGET_PERIOD = TARGET.toString();
    private static final String TARGET_YM = TARGET_PERIOD.replace("-", "");
    private static final String TARGET_DUE = TARGET.atEndOfMonth().toString();

    @Test
    void generateCreatesBillsWithCorrectAmountsAndIsIdempotent() throws Exception {
        assertThat(count("SELECT COUNT(*) FROM bills")).isEqualTo(20);
        int notifBefore = notificationCountByTitle("新的费用账单已生成");
        int auditBefore = auditCount("生成月度账单", "费用账单");

        JsonNode result = dataOf(postAs("staff1", "/api/bills/generate", map("period", TARGET_PERIOD), 200));
        assertThat(result.path("period").asText()).isEqualTo(TARGET_PERIOD);
        assertThat(result.path("created").asInt()).isEqualTo(10);
        assertThat(result.path("skipped").asInt()).isZero();
        assertThat(result.path("totalAmount").decimalValue()).isEqualByComparingTo("2676.20");

        assertThat(count("SELECT COUNT(*) FROM bills")).isEqualTo(30);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ?", TARGET_PERIOD)).isEqualTo(10);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND status = 'UNPAID'", TARGET_PERIOD))
                .isEqualTo(10);
        assertThat(count("SELECT COUNT(DISTINCT source_key) FROM bills WHERE period = ?", TARGET_PERIOD))
                .isEqualTo(10);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ROUND(SUM(amount), 2) FROM bills WHERE period = ?", BigDecimal.class, TARGET_PERIOD))
                .isEqualByComparingTo("2676.20");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ROUND(SUM(amount), 2) FROM bills WHERE period = ? AND fee_type = 'PROPERTY'",
                BigDecimal.class, TARGET_PERIOD)).isEqualByComparingTo("2196.20");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ROUND(SUM(amount), 2) FROM bills WHERE period = ? AND fee_type = 'PARKING'",
                BigDecimal.class, TARGET_PERIOD)).isEqualByComparingTo("480.00");

        // 物业费 = ROUND(面积 × 单价, 2)；停车费 = 标准单价；到期日 = 账期最后一天；账单号/幂等键
        assertGeneratedBill("PROPERTY:1:" + TARGET_PERIOD, "BL" + TARGET_YM + "P0001", "250.60", 4, 1, 1L, null);
        assertGeneratedBill("PROPERTY:2:" + TARGET_PERIOD, "BL" + TARGET_YM + "P0002", "313.60", 5, 1, 2L, null);
        assertGeneratedBill("PROPERTY:4:" + TARGET_PERIOD, "BL" + TARGET_YM + "P0004", "313.60", 4, 1, 4L, null);
        assertGeneratedBill("PROPERTY:5:" + TARGET_PERIOD, "BL" + TARGET_YM + "P0005", "268.80", 5, 1, 5L, null);
        assertGeneratedBill("PROPERTY:6:" + TARGET_PERIOD, "BL" + TARGET_YM + "P0006", "358.40", 4, 1, 6L, null);
        assertGeneratedBill("PROPERTY:8:" + TARGET_PERIOD, "BL" + TARGET_YM + "P0008", "313.60", 6, 2, 8L, null);
        assertGeneratedBill("PROPERTY:9:" + TARGET_PERIOD, "BL" + TARGET_YM + "P0009", "377.60", 6, 2, 9L, null);
        assertGeneratedBill("PARKING:1:" + TARGET_PERIOD, "BL" + TARGET_YM + "K0001", "150.00", 4, 1, null, 1L);
        assertGeneratedBill("PARKING:2:" + TARGET_PERIOD, "BL" + TARGET_YM + "K0002", "150.00", 5, 1, null, 2L);
        assertGeneratedBill("PARKING:3:" + TARGET_PERIOD, "BL" + TARGET_YM + "K0003", "180.00", 6, 2, null, 3L);

        // 生成后的列表关联字段完整（物业费带楼栋/房号，停车费带车位/车牌）
        JsonNode generated = dataOf(getAs("staff1", "/api/bills", 200, "period", TARGET_PERIOD, "size", "100"));
        assertThat(generated.path("total").asLong()).isEqualTo(10L);
        JsonNode propertyVo = null;
        JsonNode parkingVo = null;
        for (JsonNode item : generated.path("list")) {
            if (item.path("feeType").asText().equals("PROPERTY") && item.path("roomNo").asText().equals("1-101")) {
                propertyVo = item;
            }
            if (item.path("feeType").asText().equals("PARKING") && item.path("spaceNo").asText().equals("B1-001")) {
                parkingVo = item;
            }
            assertThat(item.path("payment").isNull()).isTrue();
            assertThat(item.path("status").asText()).isEqualTo("UNPAID");
            assertThat(item.path("statusLabel").asText()).isEqualTo("待缴费");
            assertThat(item.path("generatedAt").asText()).isNotBlank();
            assertThat(item.path("description").asText()).isNotBlank();
        }
        assertThat(propertyVo).isNotNull();
        assertThat(propertyVo.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(propertyVo.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(propertyVo.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(propertyVo.path("feeTypeLabel").asText()).isEqualTo("物业费");
        assertThat(propertyVo.path("amount").decimalValue()).isEqualByComparingTo("250.60");
        assertThat(propertyVo.path("dueDate").asText()).isEqualTo(TARGET_DUE);
        assertThat(parkingVo).isNotNull();
        assertThat(parkingVo.path("plateNumber").asText()).isEqualTo("沪A·D12345");
        assertThat(parkingVo.path("roomNo").isNull()).isTrue();
        assertThat(parkingVo.path("feeTypeLabel").asText()).isEqualTo("停车费");
        assertThat(parkingVo.path("amount").decimalValue()).isEqualByComparingTo("150.00");

        // 通知：每个有新账单的业主一条聚合 BILL 通知
        assertThat(notificationCountByTitle("新的费用账单已生成")).isEqualTo(notifBefore + 3);
        assertGeneratedNotification(4L, "4", "1072.60");
        assertGeneratedNotification(5L, "3", "732.40");
        assertGeneratedNotification(6L, "3", "871.20");
        assertThat(notificationCount(1L, "BILL", "新的费用账单已生成")).isZero();
        assertThat(notificationCount(2L, "BILL", "新的费用账单已生成")).isZero();

        // 审计：生成月度账单（手动接口 @Audit，仅一条）
        assertThat(auditCount("生成月度账单", "费用账单")).isEqualTo(auditBefore + 1);
        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT method, path, username, result FROM audit_logs WHERE action = '生成月度账单' ORDER BY id DESC LIMIT 1");
        assertThat(audit.get("method")).isEqualTo("POST");
        assertThat(audit.get("path")).isEqualTo("/api/bills/generate");
        assertThat(audit.get("username")).isEqualTo("staff1");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");

        // 幂等：同账期重复生成 created=0、skipped=10，不重复通知、不新增账单
        JsonNode second = dataOf(postAs("staff1", "/api/bills/generate", map("period", TARGET_PERIOD), 200));
        assertThat(second.path("period").asText()).isEqualTo(TARGET_PERIOD);
        assertThat(second.path("created").asInt()).isZero();
        assertThat(second.path("skipped").asInt()).isEqualTo(10);
        assertThat(second.path("totalAmount").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(count("SELECT COUNT(*) FROM bills")).isEqualTo(30);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ?", TARGET_PERIOD)).isEqualTo(10);
        assertThat(notificationCountByTitle("新的费用账单已生成")).isEqualTo(notifBefore + 3);
        assertThat(auditCount("生成月度账单", "费用账单")).isEqualTo(auditBefore + 2);

        // 第三次仍幂等
        JsonNode third = dataOf(postAs("admin", "/api/bills/generate", map("period", TARGET_PERIOD), 200));
        assertThat(third.path("created").asInt()).isZero();
        assertThat(third.path("skipped").asInt()).isEqualTo(10);
        assertThat(notificationCountByTitle("新的费用账单已生成")).isEqualTo(notifBefore + 3);
    }

    @Test
    void generateSupportsCommunityFilterAndPartialIdempotency() throws Exception {
        int notifBefore = notificationCountByTitle("新的费用账单已生成");

        JsonNode community2 = dataOf(postAs("staff2", "/api/bills/generate", map(
                "period", TARGET_PERIOD, "communityId", 2), 200));
        assertThat(community2.path("created").asInt()).isEqualTo(3);
        assertThat(community2.path("skipped").asInt()).isZero();
        assertThat(community2.path("totalAmount").decimalValue()).isEqualByComparingTo("871.20");
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ?", TARGET_PERIOD)).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND community_id = 2", TARGET_PERIOD))
                .isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND community_id = 1", TARGET_PERIOD)).isZero();
        assertGeneratedNotification(6L, "3", "871.20");
        assertThat(notificationCount(4L, "BILL", "新的费用账单已生成")).isZero();
        assertThat(notificationCount(5L, "BILL", "新的费用账单已生成")).isZero();
        assertThat(notificationCountByTitle("新的费用账单已生成")).isEqualTo(notifBefore + 1);

        // 同社区重复生成：created=0 skipped=3，不再通知
        JsonNode community2Again = dataOf(postAs("staff2", "/api/bills/generate", map(
                "period", TARGET_PERIOD, "communityId", 2), 200));
        assertThat(community2Again.path("created").asInt()).isZero();
        assertThat(community2Again.path("skipped").asInt()).isEqualTo(3);
        assertThat(notificationCountByTitle("新的费用账单已生成")).isEqualTo(notifBefore + 1);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ?", TARGET_PERIOD)).isEqualTo(3);

        // 再生成全部社区：仅补建社区 1 的 7 张，社区 2 的 3 张计入 skipped
        JsonNode all = dataOf(postAs("staff1", "/api/bills/generate", map("period", TARGET_PERIOD), 200));
        assertThat(all.path("created").asInt()).isEqualTo(7);
        assertThat(all.path("skipped").asInt()).isEqualTo(3);
        assertThat(all.path("totalAmount").decimalValue()).isEqualByComparingTo("1805.00");
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ?", TARGET_PERIOD)).isEqualTo(10);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND community_id = 1", TARGET_PERIOD))
                .isEqualTo(7);
        assertThat(notificationCountByTitle("新的费用账单已生成")).isEqualTo(notifBefore + 3);
        assertGeneratedNotification(4L, "4", "1072.60");
        assertGeneratedNotification(5L, "3", "732.40");
        // 社区 2 已通知过，不再重复通知；owner3 仍只有一条
        assertThat(notificationCount(6L, "BILL", "新的费用账单已生成")).isEqualTo(1);

        // 不存在的社区 → 400
        MvcResult badCommunity = postAs("staff1", "/api/bills/generate", map(
                "period", TARGET_PERIOD, "communityId", 999999), 400);
        assertThat(messageOf(badCommunity)).contains("小区不存在");

        // 权限：OWNER 403、未登录 401
        postAs("owner1", "/api/bills/generate", map("period", TARGET_PERIOD), 403);
        postAs(null, "/api/bills/generate", map("period", TARGET_PERIOD), 401);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ?", TARGET_PERIOD)).isEqualTo(10);
    }

    @Test
    void generateRejectsFutureAndInvalidPeriods() throws Exception {
        String future = CURRENT.plusMonths(1).toString();
        MvcResult futureResult = postAs("staff1", "/api/bills/generate", map("period", future), 400);
        assertThat(messageOf(futureResult)).contains("不能晚于当前月份");
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ?", future)).isZero();

        for (String bad : new String[]{"2026-13", "2026-1", "2026/12", "202612", "abc", "2026-00"}) {
            MvcResult result = postAs("staff1", "/api/bills/generate", map("period", bad), 400);
            assertThat(messageOf(result)).as("period=%s", bad).contains("账期格式应为 yyyy-MM");
        }
        MvcResult blank = postAs("staff1", "/api/bills/generate", map("period", " "), 400);
        assertThat(messageOf(blank)).contains("账期不能为空");
        MvcResult missing = postAs("staff1", "/api/bills/generate", map("communityId", 1), 400);
        assertThat(messageOf(missing)).contains("账期不能为空");
        assertThat(count("SELECT COUNT(*) FROM bills")).isEqualTo(20);

        // 当前月（种子已覆盖）：allowed 但 created=0 skipped=10
        JsonNode currentResult = dataOf(postAs("staff1", "/api/bills/generate", map(
                "period", CURRENT.toString()), 200));
        assertThat(currentResult.path("created").asInt()).isZero();
        assertThat(currentResult.path("skipped").asInt()).isEqualTo(10);
        assertThat(currentResult.path("totalAmount").decimalValue()).isEqualByComparingTo("0.00");

        // 上月（种子已覆盖）
        JsonNode previousResult = dataOf(postAs("staff1", "/api/bills/generate", map(
                "period", CURRENT.minusMonths(1).toString()), 200));
        assertThat(previousResult.path("created").asInt()).isZero();
        assertThat(previousResult.path("skipped").asInt()).isEqualTo(10);
        assertThat(previousResult.path("totalAmount").decimalValue()).isEqualByComparingTo("0.00");

        assertThat(count("SELECT COUNT(*) FROM bills")).isEqualTo(20);
        assertThat(notificationCountByTitle("新的费用账单已生成")).isZero();
    }

    @Test
    void generateOnlyUsesActiveStandardsAndActiveOwnedParkingSpaces() throws Exception {
        // 停用社区 2 的停车费标准 → 社区 2 不再生成停车费账单（即使车位 ACTIVE 且有业主）
        Map<String, Object> standard4 = jdbcTemplate.queryForMap(
                "SELECT name, unit_price, unit, effective_date FROM fee_standards WHERE id = 4");
        putAs("staff1", "/api/fee-standards/4", map(
                "name", standard4.get("name"),
                "unitPrice", standard4.get("unit_price"),
                "unit", standard4.get("unit"),
                "effectiveDate", standard4.get("effective_date").toString(),
                "status", "INACTIVE"), 200);

        // 新增：停用且有业主的车位、启用但无业主的车位、社区2启用且有业主的车位（标准已停用）
        JsonNode inactiveSpace = dataOf(postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "buildingId", 1, "spaceNo", "B1-090", "ownerUserId", 4,
                "plateNumber", "沪A·Z00090", "status", "INACTIVE"), 200));
        JsonNode noOwnerSpace = dataOf(postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "spaceNo", "B1-091", "status", "ACTIVE"), 200));
        JsonNode community2Space = dataOf(postAs("staff1", "/api/parking-spaces", map(
                "communityId", 2, "buildingId", 4, "spaceNo", "A-999", "ownerUserId", 6,
                "status", "ACTIVE"), 200));

        JsonNode result = dataOf(postAs("staff1", "/api/bills/generate", map("period", TARGET_PERIOD), 200));
        assertThat(result.path("created").asInt()).isEqualTo(9);
        assertThat(result.path("skipped").asInt()).isZero();
        assertThat(result.path("totalAmount").decimalValue()).isEqualByComparingTo("2496.20");

        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ?", TARGET_PERIOD)).isEqualTo(9);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND fee_type = 'PROPERTY'", TARGET_PERIOD))
                .isEqualTo(7);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND fee_type = 'PARKING'", TARGET_PERIOD))
                .isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND parking_space_id = 3", TARGET_PERIOD))
                .isZero();
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND parking_space_id IN (?, ?, ?)",
                TARGET_PERIOD, inactiveSpace.path("id").asLong(), noOwnerSpace.path("id").asLong(),
                community2Space.path("id").asLong())).isZero();
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND community_id = 2 AND fee_type = 'PARKING'",
                TARGET_PERIOD)).isZero();
        assertThat(count("SELECT COUNT(*) FROM bills WHERE period = ? AND room_id IS NULL", TARGET_PERIOD))
                .isEqualTo(2);

        // 停用/无业主/无有效标准的车位均无 source_key 账单
        assertThat(count("SELECT COUNT(*) FROM bills WHERE source_key = ?", "PARKING:3:" + TARGET_PERIOD)).isZero();
        assertThat(count("SELECT COUNT(*) FROM bills WHERE source_key = ?",
                "PARKING:" + inactiveSpace.path("id").asLong() + ":" + TARGET_PERIOD)).isZero();
        assertThat(count("SELECT COUNT(*) FROM bills WHERE source_key = ?",
                "PARKING:" + noOwnerSpace.path("id").asLong() + ":" + TARGET_PERIOD)).isZero();
        assertThat(count("SELECT COUNT(*) FROM bills WHERE source_key = ?",
                "PARKING:" + community2Space.path("id").asLong() + ":" + TARGET_PERIOD)).isZero();
        // 社区 2 只剩 2 张物业费
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ROUND(SUM(amount), 2) FROM bills WHERE period = ? AND community_id = 2",
                BigDecimal.class, TARGET_PERIOD)).isEqualByComparingTo("691.20");

        // 聚合通知按实际新账单：owner1 4 张、owner2 3 张、owner3 2 张
        assertGeneratedNotification(4L, "4", "1072.60");
        assertGeneratedNotification(5L, "3", "732.40");
        assertGeneratedNotification(6L, "2", "691.20");
        assertThat(notificationCountByTitle("新的费用账单已生成")).isEqualTo(3);
    }

    @Test
    void generateRoundsPropertyAmountToTwoDecimals() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String code = "ROUND_" + suffix;
        jdbcTemplate.update("INSERT INTO communities (code, name, address) VALUES (?, '四舍五入测试小区', '测试路9号')",
                code);
        Long communityId = jdbcTemplate.queryForObject(
                "SELECT id FROM communities WHERE code = ?", Long.class, code);
        jdbcTemplate.update("INSERT INTO buildings (community_id, code, name, floors, total_units) "
                + "VALUES (?, 'B1', '测试楼', 1, 1)", communityId);
        Long buildingId = jdbcTemplate.queryForObject(
                "SELECT id FROM buildings WHERE community_id = ? AND code = 'B1'", Long.class, communityId);
        jdbcTemplate.update("INSERT INTO rooms (community_id, building_id, room_no, area, owner_user_id, occupancy_status) "
                + "VALUES (?, ?, 'R-101', 10.01, 4, 'OCCUPIED')", communityId, buildingId);
        Long roomId = jdbcTemplate.queryForObject(
                "SELECT id FROM rooms WHERE building_id = ? AND room_no = 'R-101'", Long.class, buildingId);

        // 10.01 * 1.50 = 15.015 → ROUND(..., 2) = 15.02
        postAs("staff1", "/api/fee-standards", map(
                "communityId", communityId, "feeType", "PROPERTY", "name", "测试物业费",
                "unitPrice", new BigDecimal("1.50"), "unit", "元/㎡·月",
                "effectiveDate", "2026-01-01"), 200);

        JsonNode result = dataOf(postAs("staff1", "/api/bills/generate", map(
                "period", TARGET_PERIOD, "communityId", communityId), 200));
        assertThat(result.path("created").asInt()).isEqualTo(1);
        assertThat(result.path("skipped").asInt()).isZero();
        assertThat(result.path("totalAmount").decimalValue()).isEqualByComparingTo("15.02");

        String sourceKey = "PROPERTY:" + roomId + ":" + TARGET_PERIOD;
        Map<String, Object> bill = jdbcTemplate.queryForMap(
                "SELECT bill_no, amount, due_date, status, owner_user_id, community_id, room_id "
                        + "FROM bills WHERE source_key = ?", sourceKey);
        assertThat(bill.get("bill_no")).isEqualTo("BL" + TARGET_YM + "P" + String.format("%04d", roomId));
        assertThat((BigDecimal) bill.get("amount")).isEqualByComparingTo("15.02");
        assertThat(bill.get("due_date").toString()).isEqualTo(TARGET_DUE);
        assertThat(bill.get("status")).isEqualTo("UNPAID");
        assertThat(((Number) bill.get("owner_user_id")).longValue()).isEqualTo(4L);
        assertThat(((Number) bill.get("community_id")).longValue()).isEqualTo(communityId);

        JsonNode list = dataOf(getAs("staff1", "/api/bills", 200,
                "communityId", String.valueOf(communityId), "period", TARGET_PERIOD));
        assertThat(list.path("total").asLong()).isEqualTo(1L);
        JsonNode vo = list.path("list").get(0);
        assertThat(vo.path("amount").decimalValue()).isEqualByComparingTo("15.02");
        assertThat(vo.path("buildingName").asText()).isEqualTo("测试楼");
        assertThat(vo.path("roomNo").asText()).isEqualTo("R-101");
        assertThat(vo.path("communityName").asText()).isEqualTo("四舍五入测试小区");

        assertGeneratedNotification(4L, "1", "15.02");
    }

    // ---------- helpers ----------

    private void assertGeneratedBill(String sourceKey, String expectedBillNo, String expectedAmount,
                                     long expectedOwner, long expectedCommunity,
                                     Long expectedRoomId, Long expectedSpaceId) {
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT bill_no, community_id, owner_user_id, room_id, parking_space_id, fee_type, period, "
                        + "amount, due_date, status, source_key, description, generated_at "
                        + "FROM bills WHERE source_key = ?", sourceKey);
        assertThat(row.get("bill_no")).as("sourceKey=%s", sourceKey).isEqualTo(expectedBillNo);
        assertThat(row.get("community_id")).isEqualTo(expectedCommunity);
        assertThat(row.get("owner_user_id")).isEqualTo(expectedOwner);
        if (expectedRoomId == null) {
            assertThat(row.get("room_id")).isNull();
            assertThat(row.get("parking_space_id")).isEqualTo(expectedSpaceId);
        } else {
            assertThat(row.get("room_id")).isEqualTo(expectedRoomId);
            assertThat(row.get("parking_space_id")).isNull();
        }
        assertThat(row.get("fee_type")).isEqualTo(sourceKey.substring(0, sourceKey.indexOf(':')));
        assertThat(row.get("period")).isEqualTo(TARGET_PERIOD);
        assertThat((BigDecimal) row.get("amount")).as("sourceKey=%s", sourceKey)
                .isEqualByComparingTo(expectedAmount);
        assertThat(row.get("due_date").toString()).isEqualTo(TARGET_DUE);
        assertThat(row.get("status")).isEqualTo("UNPAID");
        assertThat(row.get("description")).isNotNull();
        assertThat(row.get("generated_at")).isNotNull();
    }

    private void assertGeneratedNotification(long userId, String billCount, String totalAmount) {
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT type, biz_type, biz_id, link, content FROM notifications "
                        + "WHERE user_id = ? AND title = '新的费用账单已生成' ORDER BY id DESC LIMIT 1", userId);
        assertThat(row.get("type")).isEqualTo("BILL");
        assertThat(row.get("biz_type")).isEqualTo("BILL");
        assertThat(((Number) row.get("biz_id")).longValue()).isZero();
        assertThat(row.get("link")).isEqualTo("/pages/bills/list");
        String content = (String) row.get("content");
        assertThat(content).contains(billCount + " 张").contains(totalAmount);
    }
}
