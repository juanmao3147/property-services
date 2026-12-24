package com.community.property.dashboard;

import com.community.property.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 统计看板接口（docs/API.md 第 10 节）集成测试。
 *
 * <p>种子数据日期均为相对 @now 生成，所有日期边界都基于运行时的 Asia/Shanghai “今天” 推导，
 * 涉及当天/上月的计数用 JdbcTemplate 按同一口径对账，避免跨时区/跨日导致断言漂移。
 * 测试使用 @Transactional 回滚，不污染数据库。</p>
 */
@Transactional
class DashboardIntegrationTest extends IntegrationTestSupport {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ==================== 1. 默认最近 30 天：概览与 seed 口径 ====================

    @Test
    void defaultRangeReturnsLast30DaysAndSeedOverview() throws Exception {
        LocalDate today = today();
        LocalDate expectedStart = today.minusDays(29);

        MvcResult result = mockMvc.perform(get("/api/admin/dashboard").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.filters.communityId").value(nullValue()))
                .andExpect(jsonPath("$.data.filters.startDate").value(expectedStart.toString()))
                .andExpect(jsonPath("$.data.filters.endDate").value(today.toString()))
                .andExpect(jsonPath("$.data.overview.communityCount").value(2))
                .andExpect(jsonPath("$.data.overview.buildingCount").value(5))
                .andExpect(jsonPath("$.data.overview.roomCount").value(10))
                .andExpect(jsonPath("$.data.overview.ownerCount").value(3))
                .andExpect(jsonPath("$.data.overview.repairTotal").value(9))
                .andExpect(jsonPath("$.data.overview.repairOpen").value(7))
                .andExpect(jsonPath("$.data.overview.repairOverdue").value(1))
                .andExpect(jsonPath("$.data.overview.repairEvaluated").value(2))
                .andExpect(jsonPath("$.data.overview.avgEvaluationScore").value(4.50))
                .andExpect(jsonPath("$.data.overview.appealTotal").value(6))
                .andExpect(jsonPath("$.data.overview.appealOpen").value(5))
                .andExpect(jsonPath("$.data.overview.appealCompleted").value(1))
                .andExpect(jsonPath("$.data.overview.appealSuperviseTotal").value(2))
                .andExpect(jsonPath("$.data.overview.announcementTotal").value(7))
                .andExpect(jsonPath("$.data.overview.announcementPublished").value(6))
                .andExpect(jsonPath("$.data.overview.announcementViewTotal").value(266))
                .andExpect(jsonPath("$.data.overview.fundDepositTotal").value(755000.00))
                .andExpect(jsonPath("$.data.overview.fundExpenditureTotal").value(203000.00))
                .andExpect(jsonPath("$.data.overview.fundBalance").value(552000.00))
                .andExpect(jsonPath("$.data.overview.fundBalanced").value(true))
                .andExpect(jsonPath("$.data.repairTrend.length()").value(30))
                .andExpect(jsonPath("$.data.appealTrend.length()").value(30))
                .andReturn();

        JsonNode data = body(result).path("data");
        JsonNode overview = data.path("overview");
        JsonNode filters = data.path("filters");
        assertThat(filters.path("communityId").isNull()).isTrue();

        // seed 行数核对：社区/楼栋/房屋/业主/报修/诉求/公告
        assertThat(dbLong("SELECT COUNT(*) FROM communities")).isEqualTo(2L);
        assertThat(dbLong("SELECT COUNT(*) FROM buildings")).isEqualTo(5L);
        assertThat(dbLong("SELECT COUNT(*) FROM rooms")).isEqualTo(10L);
        assertThat(dbLong("SELECT COUNT(*) FROM users u JOIN user_roles ur ON ur.user_id = u.id "
                + "JOIN roles r ON r.id = ur.role_id WHERE r.code = 'OWNER' AND u.status = 1")).isEqualTo(3L);
        assertThat(dbLong("SELECT COUNT(*) FROM repair_orders")).isEqualTo(9L);
        assertThat(dbLong("SELECT COUNT(*) FROM appeals")).isEqualTo(6L);
        assertThat(dbLong("SELECT COUNT(*) FROM announcements")).isEqualTo(7L);
        assertThat(dbLong("SELECT COUNT(*) FROM bills")).isEqualTo(20L);

        // 恒等式：open = total - evaluated，未缴 = 应收 - 已缴，rate = paid / total * 100
        assertThat(overview.path("repairOpen").asLong())
                .isEqualTo(overview.path("repairTotal").asLong() - overview.path("repairEvaluated").asLong());
        assertThat(overview.path("appealOpen").asLong())
                .isEqualTo(overview.path("appealTotal").asLong() - overview.path("appealCompleted").asLong());

        // 费用受“账期所在月份”过滤，30 天窗口落在 29~31 日时可能只覆盖当月，因此与数据库同口径对账
        YearMonth startMonth = YearMonth.from(expectedStart);
        YearMonth endMonth = YearMonth.from(today);
        BillAgg bill = dbBillAgg(startMonth, endMonth, null);
        assertThat(overview.path("billTotal").asLong()).isEqualTo(bill.count());
        assertMoney(overview.path("billAmountTotal"), bill.total());
        assertMoney(overview.path("billAmountPaid"), bill.paid());
        assertMoney(overview.path("billAmountUnpaid"), bill.total().subtract(bill.paid()));
        assertMoney(overview.path("collectionRate"), expectedRate(bill.paid(), bill.total()));
        assertThat(overview.path("overdueBillCount").asLong()).isEqualTo(bill.overdueCount());
        assertMoney(overview.path("overdueAmount"), bill.overdueAmount());
        assertThat(overview.path("billAmountPaid").decimalValue().add(overview.path("billAmountUnpaid").decimalValue()))
                .isEqualByComparingTo(overview.path("billAmountTotal").decimalValue());

        // 金额/比率字段在 JSON 中都保留 2 位小数（BigDecimal 原样序列化）
        String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        for (String field : List.of("avgEvaluationScore", "billAmountTotal", "billAmountPaid",
                "billAmountUnpaid", "collectionRate", "overdueAmount", "fundDepositTotal",
                "fundExpenditureTotal", "fundBalance")) {
            assertThat(content).as("overview.%s 应保留 2 位小数", field)
                    .containsPattern("\"" + field + "\":-?\\d+\\.\\d{2}[,}]");
        }
        assertThat(content).contains("\"avgEvaluationScore\":4.50");

        // 所有顶层数组字段存在且非 null
        for (String field : List.of("repairStatusDistribution", "repairTrend", "repairCategoryDistribution",
                "appealStatusDistribution", "appealTypeDistribution", "appealTrend", "feeCollectionByPeriod",
                "feeStatusDistribution", "feeTypeDistribution", "announcementByCommunity", "repairByCommunity",
                "appealByCommunity", "feeByCommunity")) {
            assertThat(data.path(field).isArray()).as("$.data.%s 应为数组", field).isTrue();
        }

        assertTrendCoversRange(data.path("repairTrend"), expectedStart, today);
        assertTrendCoversRange(data.path("appealTrend"), expectedStart, today);
        assertSummaryConsistent(data);
    }

    // ==================== 2. 默认范围：分布与按小区明细 ====================

    @Test
    void defaultRangeDistributionsMatchSeed() throws Exception {
        JsonNode data = dashboardData("admin", null, null, null);

        // 报修状态：7 种状态在 seed 中均出现，仅非零状态返回且按状态机顺序排列
        JsonNode repairStatus = data.path("repairStatusDistribution");
        assertThat(repairStatus.size()).isEqualTo(7);
        assertStatusCount(repairStatus, "PENDING", "待受理", 2);
        assertStatusCount(repairStatus, "ASSIGNED", "已派工", 1);
        assertStatusCount(repairStatus, "PROCESSING", "维修中", 1);
        assertStatusCount(repairStatus, "PENDING_CONFIRM", "待业主确认", 1);
        assertStatusCount(repairStatus, "REWORK", "重新处理中", 1);
        assertStatusCount(repairStatus, "CONFIRMED", "已确认", 1);
        assertStatusCount(repairStatus, "EVALUATED", "已评价", 2);
        assertThat(sumLong(repairStatus, "count")).isEqualTo(9L);
        assertAllCountsPositive(repairStatus);

        // 报修分类：8 类，水电维修 2 单，其余 1 单
        JsonNode category = data.path("repairCategoryDistribution");
        assertThat(category.size()).isEqualTo(8);
        assertThat(categoryCount(category, "水电维修")).isEqualTo(2L);
        assertThat(categoryCount(category, "管道疏通")).isEqualTo(1L);
        assertThat(categoryCount(category, "公共设施")).isEqualTo(1L);
        assertThat(sumLong(category, "count")).isEqualTo(9L);
        assertAllCountsPositive(category);

        // 诉求状态：PENDING 2 / ACCEPTED 1 / PROCESSING 1 / REPLIED 1 / COMPLETED 1
        JsonNode appealStatus = data.path("appealStatusDistribution");
        assertThat(appealStatus.size()).isEqualTo(5);
        assertStatusCount(appealStatus, "PENDING", "待受理", 2);
        assertStatusCount(appealStatus, "ACCEPTED", "已受理", 1);
        assertStatusCount(appealStatus, "PROCESSING", "处理中", 1);
        assertStatusCount(appealStatus, "REPLIED", "待确认办结", 1);
        assertStatusCount(appealStatus, "COMPLETED", "已办结", 1);
        assertThat(sumLong(appealStatus, "count")).isEqualTo(6L);
        assertAllCountsPositive(appealStatus);

        // 诉求类型：APPEAL 4 / COMPLAINT 2
        JsonNode appealType = data.path("appealTypeDistribution");
        assertThat(appealType.size()).isEqualTo(2);
        assertTypeCount(appealType, "APPEAL", "便民诉求", 4);
        assertTypeCount(appealType, "COMPLAINT", "投诉", 2);
        assertThat(sumLong(appealType, "count")).isEqualTo(6L);
        assertAllCountsPositive(appealType);

        // 按小区公告：两个小区都在数组中（无数据补 0 的兜底场景由空范围用例覆盖）
        JsonNode annBy = data.path("announcementByCommunity");
        assertThat(annBy.size()).isEqualTo(2);
        assertAnnouncementCommunity(annBy.get(0), 1L, "阳光花园小区", 4, 3, 182);
        assertAnnouncementCommunity(annBy.get(1), 2L, "翠湖雅苑", 3, 3, 84);
        assertThat(sumLong(annBy, "total")).isEqualTo(7L);
        assertThat(sumLong(annBy, "published")).isEqualTo(6L);
        assertThat(sumLong(annBy, "viewCount")).isEqualTo(266L);

        // 按小区报修：1 区 6 单（4 open / 1 overdue / 2 evaluated），2 区 3 单（3 open）
        JsonNode repairBy = data.path("repairByCommunity");
        assertThat(repairBy.size()).isEqualTo(2);
        assertRepairCommunity(repairBy.get(0), 1L, "阳光花园小区", 6, 4, 1, 2);
        assertRepairCommunity(repairBy.get(1), 2L, "翠湖雅苑", 3, 3, 0, 0);

        // 按小区诉求：1 区 4 单（3 open / 1 completed），2 区 2 单（2 open）
        JsonNode appealBy = data.path("appealByCommunity");
        assertThat(appealBy.size()).isEqualTo(2);
        assertAppealCommunity(appealBy.get(0), 1L, "阳光花园小区", 4, 3, 1);
        assertAppealCommunity(appealBy.get(1), 2L, "翠湖雅苑", 2, 2, 0);

        // 按小区费用：数组包含两个小区，且每个小区内部恒等式成立
        JsonNode feeBy = data.path("feeByCommunity");
        assertThat(feeBy.size()).isEqualTo(2);
        assertThat(feeBy.get(0).path("communityId").asLong()).isEqualTo(1L);
        assertThat(feeBy.get(0).path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(feeBy.get(1).path("communityId").asLong()).isEqualTo(2L);
        assertThat(feeBy.get(1).path("communityName").asText()).isEqualTo("翠湖雅苑");
        for (JsonNode fee : feeBy) {
            assertMoney(fee.path("unpaidAmount"),
                    fee.path("totalAmount").decimalValue().subtract(fee.path("paidAmount").decimalValue()));
            assertMoney(fee.path("collectionRate"),
                    expectedRate(fee.path("paidAmount").decimalValue(), fee.path("totalAmount").decimalValue()));
        }

        // 分布仅含非零状态
        for (JsonNode item : data.path("feeStatusDistribution")) {
            assertThat(item.path("count").asLong()).isPositive();
            assertThat(item.path("label").asText()).isNotBlank();
        }
        assertAllCountsPositive(data.path("feeTypeDistribution"));
    }

    // ==================== 3. 分小区求和与全量 overview 一致 ====================

    @Test
    void allCommunityTotalsReconcileWithOverview() throws Exception {
        // 3.1 默认 30 天：byCommunity 之和与 overview 全字段对账
        JsonNode defaultData = dashboardData("admin", null, null, null);
        assertSummaryConsistent(defaultData);

        // 3.2 明确覆盖上月+本月两个账期的范围：分小区求和 == 全量 => 全量 == c1 + c2
        LocalDate start = YearMonth.now(ZONE).minusMonths(1).atDay(1);
        LocalDate end = today();
        JsonNode full = dashboardData("admin", null, start.toString(), end.toString());
        JsonNode c1 = dashboardData("admin", "1", start.toString(), end.toString());
        JsonNode c2 = dashboardData("admin", "2", start.toString(), end.toString());
        assertSummaryConsistent(full);
        assertSummaryConsistent(c1);
        assertSummaryConsistent(c2);

        assertThat(full.path("feeByCommunity").size()).isEqualTo(2);
        assertThat(c1.path("feeByCommunity").size()).isEqualTo(1);
        assertThat(c2.path("feeByCommunity").size()).isEqualTo(1);

        // 可加指标：c1 + c2 == full
        for (String field : List.of("communityCount", "buildingCount", "roomCount", "ownerCount",
                "repairTotal", "repairOpen", "repairOverdue", "repairEvaluated",
                "appealTotal", "appealOpen", "appealCompleted", "appealSuperviseTotal",
                "billTotal", "overdueBillCount", "announcementTotal", "announcementPublished",
                "announcementViewTotal")) {
            long expected = c1.path("overview").path(field).asLong() + c2.path("overview").path(field).asLong();
            assertThat(full.path("overview").path(field).asLong())
                    .as("overview.%s 应等于 c1 + c2", field).isEqualTo(expected);
        }
        // 金额类：c1 + c2 == full
        for (String field : List.of("billAmountTotal", "billAmountPaid", "billAmountUnpaid",
                "overdueAmount", "fundDepositTotal", "fundExpenditureTotal", "fundBalance")) {
            BigDecimal sum = c1.path("overview").path(field).decimalValue()
                    .add(c2.path("overview").path(field).decimalValue());
            assertThat(sum).as("overview.%s 应等于 c1 + c2", field)
                    .isEqualByComparingTo(full.path("overview").path(field).decimalValue());
        }
        // 非可加指标：全量按合并后的分子/分母重新计算
        BigDecimal total = full.path("overview").path("billAmountTotal").decimalValue();
        BigDecimal paid = full.path("overview").path("billAmountPaid").decimalValue();
        assertMoney(full.path("overview").path("collectionRate"), expectedRate(paid, total));
        assertThat(full.path("overview").path("fundBalanced").asBoolean()).isTrue();
        assertThat(c1.path("overview").path("fundBalanced").asBoolean()).isTrue();
        assertThat(c2.path("overview").path("fundBalanced").asBoolean()).isTrue();

        // 分小区数组逐项对账
        JsonNode fullRepairBy = full.path("repairByCommunity");
        assertRepairCommunity(fullRepairBy.get(0), 1L, "阳光花园小区", 6, 4, 1, 2);
        assertRepairCommunity(fullRepairBy.get(1), 2L, "翠湖雅苑", 3, 3, 0, 0);
        assertRepairCommunity(c1.path("repairByCommunity").get(0), 1L, "阳光花园小区", 6, 4, 1, 2);
        assertRepairCommunity(c2.path("repairByCommunity").get(0), 2L, "翠湖雅苑", 3, 3, 0, 0);

        JsonNode fullFeeBy = full.path("feeByCommunity");
        assertFeeCommunity(fullFeeBy.get(0), 1L, "阳光花园小区", 14, "3610.00", "1473.20", "2136.80", "40.81", 3);
        assertFeeCommunity(fullFeeBy.get(1), 2L, "翠湖雅苑", 6, "1742.40", "871.20", "871.20", "50.00", 0);
        assertFeeCommunity(c1.path("feeByCommunity").get(0), 1L, "阳光花园小区", 14, "3610.00", "1473.20", "2136.80", "40.81", 3);
        assertFeeCommunity(c2.path("feeByCommunity").get(0), 2L, "翠湖雅苑", 6, "1742.40", "871.20", "871.20", "50.00", 0);

        // 分小区公告 / 诉求
        assertAnnouncementCommunity(full.path("announcementByCommunity").get(0), 1L, "阳光花园小区", 4, 3, 182);
        assertAnnouncementCommunity(full.path("announcementByCommunity").get(1), 2L, "翠湖雅苑", 3, 3, 84);
        assertAppealCommunity(full.path("appealByCommunity").get(0), 1L, "阳光花园小区", 4, 3, 1);
        assertAppealCommunity(full.path("appealByCommunity").get(1), 2L, "翠湖雅苑", 2, 2, 0);
    }

    // ==================== 4. communityId = 1 过滤 ====================

    @Test
    void communityFilterRestrictsToCommunityOne() throws Exception {
        LocalDate start = YearMonth.now(ZONE).minusMonths(1).atDay(1);
        LocalDate end = today();
        JsonNode data = dashboardData("admin", "1", start.toString(), end.toString());

        JsonNode filters = data.path("filters");
        assertThat(filters.path("communityId").asLong()).isEqualTo(1L);
        assertThat(filters.path("startDate").asText()).isEqualTo(start.toString());
        assertThat(filters.path("endDate").asText()).isEqualTo(end.toString());

        JsonNode o = data.path("overview");
        assertThat(o.path("communityCount").asLong()).isEqualTo(1L);
        assertThat(o.path("buildingCount").asLong()).isEqualTo(3L);
        assertThat(o.path("roomCount").asLong()).isEqualTo(7L);
        assertThat(o.path("ownerCount").asLong()).isEqualTo(2L);
        assertThat(o.path("repairTotal").asLong()).isEqualTo(6L);
        assertThat(o.path("repairOpen").asLong()).isEqualTo(4L);
        assertThat(o.path("repairOverdue").asLong()).isEqualTo(1L);
        assertThat(o.path("repairEvaluated").asLong()).isEqualTo(2L);
        assertMoney(o.path("avgEvaluationScore"), "4.50");
        assertThat(o.path("appealTotal").asLong()).isEqualTo(4L);
        assertThat(o.path("appealOpen").asLong()).isEqualTo(3L);
        assertThat(o.path("appealCompleted").asLong()).isEqualTo(1L);
        assertThat(o.path("appealSuperviseTotal").asLong()).isEqualTo(2L);
        assertThat(o.path("billTotal").asLong()).isEqualTo(14L);
        assertMoney(o.path("billAmountTotal"), "3610.00");
        assertMoney(o.path("billAmountPaid"), "1473.20");
        assertMoney(o.path("billAmountUnpaid"), "2136.80");
        assertMoney(o.path("collectionRate"), "40.81");
        assertThat(o.path("overdueBillCount").asLong()).isEqualTo(3L);
        assertMoney(o.path("overdueAmount"), "732.40");
        assertThat(o.path("announcementTotal").asLong()).isEqualTo(4L);
        assertThat(o.path("announcementPublished").asLong()).isEqualTo(3L);
        assertThat(o.path("announcementViewTotal").asLong()).isEqualTo(182L);
        assertMoney(o.path("fundDepositTotal"), "500000.00");
        assertMoney(o.path("fundExpenditureTotal"), "133000.00");
        assertMoney(o.path("fundBalance"), "367000.00");
        assertThat(o.path("fundBalanced").asBoolean()).isTrue();

        // 报修状态分布只含 community 1 出现的状态：无 ASSIGNED / REWORK
        JsonNode repairStatus = data.path("repairStatusDistribution");
        assertThat(repairStatus.size()).isEqualTo(5);
        assertStatusCount(repairStatus, "PENDING", "待受理", 1);
        assertStatusCount(repairStatus, "PROCESSING", "维修中", 1);
        assertStatusCount(repairStatus, "PENDING_CONFIRM", "待业主确认", 1);
        assertStatusCount(repairStatus, "CONFIRMED", "已确认", 1);
        assertStatusCount(repairStatus, "EVALUATED", "已评价", 2);
        assertThat(itemBy(repairStatus, "status", "ASSIGNED")).isNull();
        assertThat(itemBy(repairStatus, "status", "REWORK")).isNull();

        // 诉求分布：4 单
        JsonNode appealStatus = data.path("appealStatusDistribution");
        assertThat(appealStatus.size()).isEqualTo(4);
        assertStatusCount(appealStatus, "PENDING", "待受理", 1);
        assertStatusCount(appealStatus, "PROCESSING", "处理中", 1);
        assertStatusCount(appealStatus, "REPLIED", "待确认办结", 1);
        assertStatusCount(appealStatus, "COMPLETED", "已办结", 1);
        JsonNode appealType = data.path("appealTypeDistribution");
        assertThat(appealType.size()).isEqualTo(2);
        assertTypeCount(appealType, "APPEAL", "便民诉求", 3);
        assertTypeCount(appealType, "COMPLAINT", "投诉", 1);

        // 按小区数组只含 1 区，且与 overview 完全一致
        assertThat(data.path("repairByCommunity").size()).isEqualTo(1);
        assertRepairCommunity(data.path("repairByCommunity").get(0), 1L, "阳光花园小区", 6, 4, 1, 2);
        assertThat(data.path("appealByCommunity").size()).isEqualTo(1);
        assertAppealCommunity(data.path("appealByCommunity").get(0), 1L, "阳光花园小区", 4, 3, 1);
        assertThat(data.path("announcementByCommunity").size()).isEqualTo(1);
        assertAnnouncementCommunity(data.path("announcementByCommunity").get(0), 1L, "阳光花园小区", 4, 3, 182);
        assertThat(data.path("feeByCommunity").size()).isEqualTo(1);
        assertFeeCommunity(data.path("feeByCommunity").get(0), 1L, "阳光花园小区", 14, "3610.00", "1473.20",
                "2136.80", "40.81", 3);

        // 费用按账期
        JsonNode periods = data.path("feeCollectionByPeriod");
        assertThat(periods.size()).isEqualTo(2);
        assertFeePeriod(periods.get(0), YearMonth.now(ZONE).minusMonths(1).toString(),
                7, "1805.00", "1072.60", "732.40", "59.42");
        assertFeePeriod(periods.get(1), YearMonth.now(ZONE).toString(), 7, "1805.00", "400.60", "1404.40", "22.19");

        // 费用状态：PAID 6 / OVERDUE 3 / UNPAID 5
        JsonNode feeStatus = data.path("feeStatusDistribution");
        assertThat(feeStatus.size()).isEqualTo(3);
        assertFeeStatus(feeStatus, "UNPAID", "待缴费", 5, "1404.40");
        assertFeeStatus(feeStatus, "PAID", "已缴清", 6, "1473.20");
        assertFeeStatus(feeStatus, "OVERDUE", "已逾期", 3, "732.40");

        // 费用类型：PROPERTY 10 单 3010.00 / PARKING 4 单 600.00
        JsonNode feeType = data.path("feeTypeDistribution");
        assertThat(feeType.size()).isEqualTo(2);
        assertFeeType(feeType, "PROPERTY", "物业费", 10, "3010.00");
        assertFeeType(feeType, "PARKING", "停车费", 4, "600.00");

        assertSummaryConsistent(data);
    }

    // ==================== 5. communityId = 2 过滤 ====================

    @Test
    void communityFilterRestrictsToCommunityTwo() throws Exception {
        LocalDate start = YearMonth.now(ZONE).minusMonths(1).atDay(1);
        LocalDate end = today();
        JsonNode data = dashboardData("staff1", "2", start.toString(), end.toString());

        assertThat(data.path("filters").path("communityId").asLong()).isEqualTo(2L);

        JsonNode o = data.path("overview");
        assertThat(o.path("communityCount").asLong()).isEqualTo(1L);
        assertThat(o.path("buildingCount").asLong()).isEqualTo(2L);
        assertThat(o.path("roomCount").asLong()).isEqualTo(3L);
        assertThat(o.path("ownerCount").asLong()).isEqualTo(1L);
        assertThat(o.path("repairTotal").asLong()).isEqualTo(3L);
        assertThat(o.path("repairOpen").asLong()).isEqualTo(3L);
        assertThat(o.path("repairOverdue").asLong()).isEqualTo(0L);
        assertThat(o.path("repairEvaluated").asLong()).isEqualTo(0L);
        assertMoney(o.path("avgEvaluationScore"), "0.00");
        assertThat(o.path("appealTotal").asLong()).isEqualTo(2L);
        assertThat(o.path("appealOpen").asLong()).isEqualTo(2L);
        assertThat(o.path("appealCompleted").asLong()).isEqualTo(0L);
        assertThat(o.path("appealSuperviseTotal").asLong()).isEqualTo(0L);
        assertThat(o.path("billTotal").asLong()).isEqualTo(6L);
        assertMoney(o.path("billAmountTotal"), "1742.40");
        assertMoney(o.path("billAmountPaid"), "871.20");
        assertMoney(o.path("billAmountUnpaid"), "871.20");
        assertMoney(o.path("collectionRate"), "50.00");
        assertThat(o.path("overdueBillCount").asLong()).isEqualTo(0L);
        assertMoney(o.path("overdueAmount"), "0.00");
        assertThat(o.path("announcementTotal").asLong()).isEqualTo(3L);
        assertThat(o.path("announcementPublished").asLong()).isEqualTo(3L);
        assertThat(o.path("announcementViewTotal").asLong()).isEqualTo(84L);
        assertMoney(o.path("fundDepositTotal"), "255000.00");
        assertMoney(o.path("fundExpenditureTotal"), "70000.00");
        assertMoney(o.path("fundBalance"), "185000.00");
        assertThat(o.path("fundBalanced").asBoolean()).isTrue();

        JsonNode repairStatus = data.path("repairStatusDistribution");
        assertThat(repairStatus.size()).isEqualTo(3);
        assertStatusCount(repairStatus, "PENDING", "待受理", 1);
        assertStatusCount(repairStatus, "ASSIGNED", "已派工", 1);
        assertStatusCount(repairStatus, "REWORK", "重新处理中", 1);
        assertThat(itemBy(repairStatus, "status", "EVALUATED")).isNull();

        JsonNode appealStatus = data.path("appealStatusDistribution");
        assertThat(appealStatus.size()).isEqualTo(2);
        assertStatusCount(appealStatus, "PENDING", "待受理", 1);
        assertStatusCount(appealStatus, "ACCEPTED", "已受理", 1);

        JsonNode appealType = data.path("appealTypeDistribution");
        assertThat(appealType.size()).isEqualTo(2);
        assertTypeCount(appealType, "APPEAL", "便民诉求", 1);
        assertTypeCount(appealType, "COMPLAINT", "投诉", 1);

        assertThat(data.path("repairByCommunity").size()).isEqualTo(1);
        assertRepairCommunity(data.path("repairByCommunity").get(0), 2L, "翠湖雅苑", 3, 3, 0, 0);
        assertThat(data.path("appealByCommunity").size()).isEqualTo(1);
        assertAppealCommunity(data.path("appealByCommunity").get(0), 2L, "翠湖雅苑", 2, 2, 0);
        assertThat(data.path("announcementByCommunity").size()).isEqualTo(1);
        assertAnnouncementCommunity(data.path("announcementByCommunity").get(0), 2L, "翠湖雅苑", 3, 3, 84);
        assertFeeCommunity(data.path("feeByCommunity").get(0), 2L, "翠湖雅苑", 6, "1742.40", "871.20",
                "871.20", "50.00", 0);

        JsonNode periods = data.path("feeCollectionByPeriod");
        assertThat(periods.size()).isEqualTo(2);
        assertFeePeriod(periods.get(0), YearMonth.now(ZONE).minusMonths(1).toString(),
                3, "871.20", "871.20", "0.00", "100.00");
        assertFeePeriod(periods.get(1), YearMonth.now(ZONE).toString(),
                3, "871.20", "0.00", "871.20", "0.00");

        JsonNode feeStatus = data.path("feeStatusDistribution");
        assertThat(feeStatus.size()).isEqualTo(2);
        assertFeeStatus(feeStatus, "UNPAID", "待缴费", 3, "871.20");
        assertFeeStatus(feeStatus, "PAID", "已缴清", 3, "871.20");
        assertThat(itemBy(feeStatus, "status", "OVERDUE")).isNull();

        JsonNode feeType = data.path("feeTypeDistribution");
        assertThat(feeType.size()).isEqualTo(2);
        assertFeeType(feeType, "PROPERTY", "物业费", 4, "1382.40");
        assertFeeType(feeType, "PARKING", "停车费", 2, "360.00");

        assertSummaryConsistent(data);
    }

    // ==================== 6. 仅今天：created_at 过滤 + 当月账期 ====================

    @Test
    void todayOnlyRangeFiltersByCreatedDateAndUsesCurrentMonthPeriod() throws Exception {
        LocalDate day = today();
        LocalDate defaultStart = day.minusDays(29);
        String d = day.toString();

        JsonNode data = dashboardData("admin", null, d, d);
        JsonNode o = data.path("overview");
        assertThat(data.path("filters").path("startDate").asText()).isEqualTo(d);
        assertThat(data.path("filters").path("endDate").asText()).isEqualTo(d);

        // 报修/诉求/公告按 created_at 落在当天过滤（期望值直接按同一日期边界查库）
        long repairCreated = dbCountByDay("repair_orders", "created_at", day, day, null);
        long repairCompleted = dbCountByDay("repair_orders", "completed_at", day, day, null);
        long appealCreated = dbCountByDay("appeals", "created_at", day, day, null);
        long appealCompleted = dbCountByDay("appeals", "completed_at", day, day, null);
        long annTotal = dbAnnouncementCount(day, day, null, null);
        long annPublished = dbAnnouncementCount(day, day, null, "PUBLISHED");
        long annViews = dbAnnouncementViews(day, day, null);

        assertThat(o.path("repairTotal").asLong()).isEqualTo(repairCreated);
        assertThat(o.path("appealTotal").asLong()).isEqualTo(appealCreated);
        assertThat(o.path("announcementTotal").asLong()).isEqualTo(annTotal);
        assertThat(o.path("announcementPublished").asLong()).isEqualTo(annPublished);
        assertThat(o.path("announcementViewTotal").asLong()).isEqualTo(annViews);

        JsonNode repairTrend = data.path("repairTrend");
        JsonNode appealTrend = data.path("appealTrend");
        assertThat(repairTrend.size()).isEqualTo(1);
        assertThat(appealTrend.size()).isEqualTo(1);
        assertThat(repairTrend.get(0).path("date").asText()).isEqualTo(d);
        assertThat(repairTrend.get(0).path("created").asLong()).isEqualTo(repairCreated);
        assertThat(repairTrend.get(0).path("completed").asLong()).isEqualTo(repairCompleted);
        assertThat(appealTrend.get(0).path("date").asText()).isEqualTo(d);
        assertThat(appealTrend.get(0).path("created").asLong()).isEqualTo(appealCreated);
        assertThat(appealTrend.get(0).path("completed").asLong()).isEqualTo(appealCompleted);

        // 日期过滤确实收窄了数据（seed 中并非所有记录都发生在今天）
        JsonNode full = dashboardData("admin", null, defaultStart.toString(), d);
        assertThat(repairCreated).isLessThan(full.path("overview").path("repairTotal").asLong());
        assertThat(appealCreated).isLessThan(full.path("overview").path("appealTotal").asLong());
        assertThat(annTotal).isLessThan(full.path("overview").path("announcementTotal").asLong());

        // 费用按账期：start=end=today => 仅当前月账期（seed 当前月固定 10 张：物业费 7 + 停车费 3）
        YearMonth current = YearMonth.from(day);
        JsonNode periods = data.path("feeCollectionByPeriod");
        assertThat(periods.size()).isEqualTo(1);
        assertFeePeriod(periods.get(0), current.toString(), 10, "2676.20", "400.60", "2275.60", "14.97");
        assertThat(o.path("billTotal").asLong()).isEqualTo(10L);
        assertMoney(o.path("billAmountTotal"), "2676.20");
        assertMoney(o.path("billAmountPaid"), "400.60");
        assertMoney(o.path("billAmountUnpaid"), "2275.60");
        assertMoney(o.path("collectionRate"), "14.97");
        assertThat(o.path("overdueBillCount").asLong()).isEqualTo(0L);
        assertMoney(o.path("overdueAmount"), "0.00");

        JsonNode feeStatus = data.path("feeStatusDistribution");
        assertThat(feeStatus.size()).isEqualTo(2);
        assertFeeStatus(feeStatus, "UNPAID", "待缴费", 8, "2275.60");
        assertFeeStatus(feeStatus, "PAID", "已缴清", 2, "400.60");
        assertThat(itemBy(feeStatus, "status", "OVERDUE")).isNull();

        JsonNode feeType = data.path("feeTypeDistribution");
        assertThat(feeType.size()).isEqualTo(2);
        assertFeeType(feeType, "PROPERTY", "物业费", 7, "2196.20");
        assertFeeType(feeType, "PARKING", "停车费", 3, "480.00");

        // 按小区数组仍包含所有小区（当天无数据的小区补 0）
        assertThat(data.path("repairByCommunity").size()).isEqualTo(2);
        assertThat(data.path("appealByCommunity").size()).isEqualTo(2);
        assertThat(data.path("announcementByCommunity").size()).isEqualTo(2);
        assertThat(data.path("feeByCommunity").size()).isEqualTo(2);
        assertFeeCommunity(data.path("feeByCommunity").get(0), 1L, "阳光花园小区", 7, "1805.00", "400.60",
                "1404.40", "22.19", 0);
        assertFeeCommunity(data.path("feeByCommunity").get(1), 2L, "翠湖雅苑", 3, "871.20", "0.00",
                "871.20", "0.00", 0);

        assertSummaryConsistent(data);
    }

    // ==================== 7. 上一月：账期按月包含首尾，趋势补全每一天 ====================

    @Test
    void previousMonthRangeUsesMonthPeriodAndZeroFillsEveryTrendDay() throws Exception {
        YearMonth prev = YearMonth.now(ZONE).minusMonths(1);
        LocalDate start = prev.atDay(1);
        LocalDate end = prev.atEndOfMonth();
        JsonNode data = dashboardData("admin", null, start.toString(), end.toString());

        assertThat(data.path("filters").path("startDate").asText()).isEqualTo(start.toString());
        assertThat(data.path("filters").path("endDate").asText()).isEqualTo(end.toString());

        // 上一月费用固定口径（seed 对当前月/上月都会生成 10 张账单）
        JsonNode o = data.path("overview");
        assertThat(o.path("billTotal").asLong()).isEqualTo(10L);
        assertMoney(o.path("billAmountTotal"), "2676.20");
        assertMoney(o.path("billAmountPaid"), "1943.80");
        assertMoney(o.path("billAmountUnpaid"), "732.40");
        assertMoney(o.path("collectionRate"), "72.63");
        assertThat(o.path("overdueBillCount").asLong()).isEqualTo(3L);
        assertMoney(o.path("overdueAmount"), "732.40");

        JsonNode periods = data.path("feeCollectionByPeriod");
        assertThat(periods.size()).isEqualTo(1);
        assertFeePeriod(periods.get(0), prev.toString(), 10, "2676.20", "1943.80", "732.40", "72.63");

        // 账期按“所在月份”过滤：月初/月中作为起止日得到相同的费用结果
        JsonNode midMonth = dashboardData("admin", null, prev.atDay(15).toString(), end.toString());
        assertThat(midMonth.path("feeCollectionByPeriod").toString())
                .isEqualTo(data.path("feeCollectionByPeriod").toString());
        assertMoney(midMonth.path("overview").path("billAmountTotal"), "2676.20");

        JsonNode feeStatus = data.path("feeStatusDistribution");
        assertThat(feeStatus.size()).isEqualTo(2);
        assertFeeStatus(feeStatus, "PAID", "已缴清", 7, "1943.80");
        assertFeeStatus(feeStatus, "OVERDUE", "已逾期", 3, "732.40");
        assertThat(itemBy(feeStatus, "status", "UNPAID")).isNull();

        JsonNode feeType = data.path("feeTypeDistribution");
        assertThat(feeType.size()).isEqualTo(2);
        assertFeeType(feeType, "PROPERTY", "物业费", 7, "2196.20");
        assertFeeType(feeType, "PARKING", "停车费", 3, "480.00");

        JsonNode feeBy = data.path("feeByCommunity");
        assertThat(feeBy.size()).isEqualTo(2);
        assertFeeCommunity(feeBy.get(0), 1L, "阳光花园小区", 7, "1805.00", "1072.60", "732.40", "59.42", 3);
        assertFeeCommunity(feeBy.get(1), 2L, "翠湖雅苑", 3, "871.20", "871.20", "0.00", "100.00", 0);

        // 报修/诉求/公告仍按 created_at 落在该月：与数据库同口径对账（不同运行日可能为 0）
        long repairCreated = dbCountByDay("repair_orders", "created_at", start, end, null);
        long appealCreated = dbCountByDay("appeals", "created_at", start, end, null);
        long annTotal = dbAnnouncementCount(start, end, null, null);
        assertThat(o.path("repairTotal").asLong()).isEqualTo(repairCreated);
        assertThat(o.path("appealTotal").asLong()).isEqualTo(appealCreated);
        assertThat(o.path("announcementTotal").asLong()).isEqualTo(annTotal);

        JsonNode repairTrend = data.path("repairTrend");
        JsonNode appealTrend = data.path("appealTrend");
        assertTrendCoversRange(repairTrend, start, end);
        assertTrendCoversRange(appealTrend, start, end);
        assertThat(repairTrend.size()).isEqualTo(prev.lengthOfMonth());
        assertThat(appealTrend.size()).isEqualTo(prev.lengthOfMonth());
        assertThat(sumLong(repairTrend, "created")).isEqualTo(repairCreated);
        assertThat(sumLong(appealTrend, "created")).isEqualTo(appealCreated);
        assertThat(sumLong(repairTrend, "completed"))
                .isEqualTo(dbCountByDay("repair_orders", "completed_at", start, end, null));
        assertThat(sumLong(appealTrend, "completed"))
                .isEqualTo(dbCountByDay("appeals", "completed_at", start, end, null));

        assertSummaryConsistent(data);
    }

    // ==================== 8. 无数据范围：0 填充、空数组、基础量/基金不受日期影响 ====================

    @Test
    void emptyRangeReturnsZeroFilledOverviewAndEmptyDistributions() throws Exception {
        YearMonth emptyMonth = YearMonth.now(ZONE).minusMonths(2);
        LocalDate start = emptyMonth.atDay(1);
        LocalDate end = emptyMonth.atEndOfMonth();
        JsonNode data = dashboardData("admin", null, start.toString(), end.toString());

        JsonNode o = data.path("overview");
        // 基础量与基金仍为“当前时点全量”，不随日期变化
        assertThat(o.path("communityCount").asLong()).isEqualTo(2L);
        assertThat(o.path("buildingCount").asLong()).isEqualTo(5L);
        assertThat(o.path("roomCount").asLong()).isEqualTo(10L);
        assertThat(o.path("ownerCount").asLong()).isEqualTo(3L);
        assertMoney(o.path("fundDepositTotal"), "755000.00");
        assertMoney(o.path("fundExpenditureTotal"), "203000.00");
        assertMoney(o.path("fundBalance"), "552000.00");
        assertThat(o.path("fundBalanced").asBoolean()).isTrue();

        // 日期相关指标全部为 0（金额/比率 2 位小数）
        for (String field : List.of("repairTotal", "repairOpen", "repairOverdue", "repairEvaluated",
                "appealTotal", "appealOpen", "appealCompleted", "appealSuperviseTotal",
                "billTotal", "overdueBillCount", "announcementTotal", "announcementPublished",
                "announcementViewTotal")) {
            assertThat(o.path(field).asLong()).as("overview.%s 应为 0", field).isZero();
        }
        for (String field : List.of("avgEvaluationScore", "billAmountTotal", "billAmountPaid",
                "billAmountUnpaid", "collectionRate", "overdueAmount")) {
            assertMoney(o.path(field), "0.00");
        }

        // 分布类仅非零 -> 空数组（不是 null）
        for (String field : List.of("repairStatusDistribution", "repairCategoryDistribution",
                "appealStatusDistribution", "appealTypeDistribution", "feeCollectionByPeriod",
                "feeStatusDistribution", "feeTypeDistribution")) {
            assertThat(data.path(field).isArray()).as("$.data.%s 应为数组", field).isTrue();
            assertThat(data.path(field).size()).as("$.data.%s 应为空数组", field).isZero();
        }

        // 趋势仍覆盖范围内每一天，全部补 0
        JsonNode repairTrend = data.path("repairTrend");
        JsonNode appealTrend = data.path("appealTrend");
        assertTrendCoversRange(repairTrend, start, end);
        assertTrendCoversRange(appealTrend, start, end);
        assertThat(sumLong(repairTrend, "created")).isZero();
        assertThat(sumLong(repairTrend, "completed")).isZero();
        assertThat(sumLong(appealTrend, "created")).isZero();
        assertThat(sumLong(appealTrend, "completed")).isZero();

        // 按小区数组仍返回所有小区，数值全部补 0
        JsonNode repairBy = data.path("repairByCommunity");
        JsonNode appealBy = data.path("appealByCommunity");
        JsonNode annBy = data.path("announcementByCommunity");
        JsonNode feeBy = data.path("feeByCommunity");
        assertThat(repairBy.size()).isEqualTo(2);
        assertThat(appealBy.size()).isEqualTo(2);
        assertThat(annBy.size()).isEqualTo(2);
        assertThat(feeBy.size()).isEqualTo(2);
        assertRepairCommunity(repairBy.get(0), 1L, "阳光花园小区", 0, 0, 0, 0);
        assertRepairCommunity(repairBy.get(1), 2L, "翠湖雅苑", 0, 0, 0, 0);
        assertAppealCommunity(appealBy.get(0), 1L, "阳光花园小区", 0, 0, 0);
        assertAppealCommunity(appealBy.get(1), 2L, "翠湖雅苑", 0, 0, 0);
        assertAnnouncementCommunity(annBy.get(0), 1L, "阳光花园小区", 0, 0, 0);
        assertAnnouncementCommunity(annBy.get(1), 2L, "翠湖雅苑", 0, 0, 0);
        assertFeeCommunity(feeBy.get(0), 1L, "阳光花园小区", 0, "0.00", "0.00", "0.00", "0.00", 0);
        assertFeeCommunity(feeBy.get(1), 2L, "翠湖雅苑", 0, "0.00", "0.00", "0.00", "0.00", 0);

        assertSummaryConsistent(data);

        // 同一无数据范围 + communityId=1：基础量/基金按小区过滤且不受日期影响，其余仍为 0
        JsonNode c1 = dashboardData("admin", "1", start.toString(), end.toString());
        JsonNode c1o = c1.path("overview");
        assertThat(c1o.path("communityCount").asLong()).isEqualTo(1L);
        assertThat(c1o.path("buildingCount").asLong()).isEqualTo(3L);
        assertThat(c1o.path("roomCount").asLong()).isEqualTo(7L);
        assertThat(c1o.path("ownerCount").asLong()).isEqualTo(2L);
        assertMoney(c1o.path("fundDepositTotal"), "500000.00");
        assertMoney(c1o.path("fundExpenditureTotal"), "133000.00");
        assertMoney(c1o.path("fundBalance"), "367000.00");
        assertThat(c1o.path("fundBalanced").asBoolean()).isTrue();
        assertThat(c1o.path("repairTotal").asLong()).isZero();
        assertThat(c1o.path("billTotal").asLong()).isZero();
        assertThat(c1o.path("announcementTotal").asLong()).isZero();
        assertThat(c1.path("repairByCommunity").size()).isEqualTo(1);
        assertThat(c1.path("announcementByCommunity").size()).isEqualTo(1);
        assertThat(c1.path("feeByCommunity").size()).isEqualTo(1);
        assertThat(c1.path("repairStatusDistribution").size()).isZero();
        assertThat(c1.path("feeCollectionByPeriod").size()).isZero();
    }

    // ==================== 9. 日期边界与非法参数 ====================

    @Test
    void maxSpanBoundaryAndInvalidDateRangesReturn400() throws Exception {
        LocalDate today = today();
        LocalDate maxStart = today.minusDays(365); // 含首尾共 366 个自然日

        // 366 天（含首尾）合法，趋势逐日覆盖
        JsonNode max = dashboardData("admin", null, maxStart.toString(), today.toString());
        assertTrendCoversRange(max.path("repairTrend"), maxStart, today);
        assertTrendCoversRange(max.path("appealTrend"), maxStart, today);
        assertThat(max.path("repairTrend").size()).isEqualTo(366);
        assertThat(max.path("appealTrend").size()).isEqualTo(366);
        assertThat(max.path("overview").path("repairTotal").asLong()).isEqualTo(9L);

        // 367 个自然日（endDate - startDate = 366）超过上限
        expectBadRequest(today.minusDays(366).toString(), today.toString());

        // 严格 yyyy-MM-dd：非两位月日、非法月/日、非闰年 2 月 29、带时间、纯数字均 400
        for (String bad : List.of("2026-2-3", "2026-12-1", "2026-13-01", "2026-02-30",
                "2026-02-29", "20261225", "2026/12/25", "2026-12-25 00:00:00", "abc", "2026-12-25T00:00:00")) {
            expectBadRequest(bad, null);
            expectBadRequest(null, bad);
        }

        // startDate > endDate
        expectBadRequest(today.toString(), today.minusDays(1).toString());

        // 非法 communityId 类型 -> 400
        mockMvc.perform(get("/api/admin/dashboard").param("communityId", "abc")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    // ==================== 10. 缺省/空串参数回退 ====================

    @Test
    void partialAndBlankDateParamsFallBackToDefaults() throws Exception {
        LocalDate today = today();

        // 只传 endDate：start = endDate - 29
        JsonNode onlyEnd = dashboardData("admin", null, null, today.toString());
        assertThat(onlyEnd.path("filters").path("startDate").asText())
                .isEqualTo(today.minusDays(29).toString());
        assertThat(onlyEnd.path("filters").path("endDate").asText()).isEqualTo(today.toString());

        // 只传 startDate：end = 今天
        LocalDate start = today.minusDays(2);
        JsonNode onlyStart = dashboardData("admin", null, start.toString(), null);
        assertThat(onlyStart.path("filters").path("startDate").asText()).isEqualTo(start.toString());
        assertThat(onlyStart.path("filters").path("endDate").asText()).isEqualTo(today.toString());
        assertThat(onlyStart.path("repairTrend").size()).isEqualTo(3);

        // 空串等价于未传（前端表单清空时常见）
        MvcResult blank = mockMvc.perform(get("/api/admin/dashboard")
                        .param("communityId", "").param("startDate", "").param("endDate", "")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode blankData = body(blank).path("data");
        assertThat(blankData.path("filters").path("communityId").isNull()).isTrue();
        assertThat(blankData.path("filters").path("startDate").asText()).isEqualTo(today.minusDays(29).toString());
        assertThat(blankData.path("filters").path("endDate").asText()).isEqualTo(today.toString());

        // 非法的 startDate 即使只传一个也必须报 400
        expectBadRequest("2026-02-30", null);
    }

    // ==================== 11. 权限矩阵 ====================

    @Test
    void permissionsAllowStaffAndAdminButForbidOwner() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.overview.repairTotal").value(9));
        mockMvc.perform(get("/api/admin/dashboard").header("Authorization", bearer("staff2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(get("/api/admin/dashboard").header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // OWNER -> 403（响应为统一错误包装，且不含 data 指标）
        mockMvc.perform(get("/api/admin/dashboard").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.data").value(nullValue()));
        mockMvc.perform(get("/api/admin/dashboard").header("Authorization", bearer("owner3")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 未登录 -> 401
        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    // ==================== 查询与 JSON 断言工具 ====================

    private MvcResult fetch(String username, String communityId, String startDate, String endDate) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/admin/dashboard")
                .header("Authorization", bearer(username));
        if (communityId != null) {
            request.param("communityId", communityId);
        }
        if (startDate != null) {
            request.param("startDate", startDate);
        }
        if (endDate != null) {
            request.param("endDate", endDate);
        }
        return mockMvc.perform(request).andExpect(status().isOk()).andReturn();
    }

    private JsonNode dashboardData(String username, String communityId, String startDate, String endDate)
            throws Exception {
        return body(fetch(username, communityId, startDate, endDate)).path("data");
    }

    private void expectBadRequest(String startDate, String endDate) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/admin/dashboard")
                .header("Authorization", bearer("admin"));
        if (startDate != null) {
            request.param("startDate", startDate);
        }
        if (endDate != null) {
            request.param("endDate", endDate);
        }
        MvcResult result = mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andReturn();
        JsonNode root = body(result);
        assertThat(root.path("message").asText()).isNotBlank();
        assertThat(root.path("data").isNull()).isTrue();
    }

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    // ==================== 数据库同口径对账工具 ====================

    private long dbLong(String sql, Object... args) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    private long dbCountByDay(String table, String column, LocalDate start, LocalDate end, Long communityId) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM ").append(table)
                .append(" WHERE DATE(").append(column).append(") BETWEEN ? AND ?");
        List<Object> args = new ArrayList<>(List.of(start.toString(), end.toString()));
        if (communityId != null) {
            sql.append(" AND community_id = ?");
            args.add(communityId);
        }
        return dbLong(sql.toString(), args.toArray());
    }

    private long dbAnnouncementCount(LocalDate start, LocalDate end, Long communityId, String status) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM announcements WHERE DATE(created_at) BETWEEN ? AND ?");
        List<Object> args = new ArrayList<>(List.of(start.toString(), end.toString()));
        if (communityId != null) {
            sql.append(" AND community_id = ?");
            args.add(communityId);
        }
        if (status != null) {
            sql.append(" AND status = ?");
            args.add(status);
        }
        return dbLong(sql.toString(), args.toArray());
    }

    private long dbAnnouncementViews(LocalDate start, LocalDate end, Long communityId) {
        StringBuilder sql = new StringBuilder(
                "SELECT COALESCE(SUM(view_count), 0) FROM announcements WHERE DATE(created_at) BETWEEN ? AND ?");
        List<Object> args = new ArrayList<>(List.of(start.toString(), end.toString()));
        if (communityId != null) {
            sql.append(" AND community_id = ?");
            args.add(communityId);
        }
        return dbLong(sql.toString(), args.toArray());
    }

    private BillAgg dbBillAgg(YearMonth startMonth, YearMonth endMonth, Long communityId) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) AS c, "
                        + "COALESCE(SUM(amount), 0) AS t, "
                        + "COALESCE(SUM(CASE WHEN status = 'PAID' THEN amount ELSE 0 END), 0) AS p, "
                        + "COUNT(CASE WHEN status = 'OVERDUE' THEN 1 END) AS oc, "
                        + "COALESCE(SUM(CASE WHEN status = 'OVERDUE' THEN amount ELSE 0 END), 0) AS oa "
                        + "FROM bills WHERE period >= ? AND period <= ?");
        List<Object> args = new ArrayList<>(List.of(startMonth.toString(), endMonth.toString()));
        if (communityId != null) {
            sql.append(" AND community_id = ?");
            args.add(communityId);
        }
        return jdbcTemplate.queryForObject(sql.toString(), (rs, rowNum) -> new BillAgg(
                rs.getLong("c"),
                rs.getBigDecimal("t"),
                rs.getBigDecimal("p"),
                rs.getLong("oc"),
                rs.getBigDecimal("oa")), args.toArray());
    }

    private record BillAgg(long count, BigDecimal total, BigDecimal paid, long overdueCount,
                           BigDecimal overdueAmount) {
    }

    // ==================== 汇总一致性断言 ====================

    /** 对任意范围断言：分布/趋势/分小区汇总与 overview 全部自洽。 */
    private void assertSummaryConsistent(JsonNode data) {
        JsonNode o = data.path("overview");
        long repairTotal = o.path("repairTotal").asLong();
        long repairOpen = o.path("repairOpen").asLong();
        long repairEvaluated = o.path("repairEvaluated").asLong();
        long repairOverdue = o.path("repairOverdue").asLong();
        long appealTotal = o.path("appealTotal").asLong();
        long appealOpen = o.path("appealOpen").asLong();
        long appealCompleted = o.path("appealCompleted").asLong();
        long billTotal = o.path("billTotal").asLong();
        BigDecimal amountTotal = o.path("billAmountTotal").decimalValue();
        BigDecimal amountPaid = o.path("billAmountPaid").decimalValue();
        BigDecimal amountUnpaid = o.path("billAmountUnpaid").decimalValue();

        assertThat(repairOpen + repairEvaluated).as("repairOpen + repairEvaluated == repairTotal")
                .isEqualTo(repairTotal);
        assertThat(appealOpen + appealCompleted).as("appealOpen + appealCompleted == appealTotal")
                .isEqualTo(appealTotal);
        assertThat(amountPaid.add(amountUnpaid)).as("billAmountPaid + billAmountUnpaid == billAmountTotal")
                .isEqualByComparingTo(amountTotal);
        assertThat(o.path("collectionRate").decimalValue())
                .isEqualByComparingTo(expectedRate(amountPaid, amountTotal));

        // 报修：状态分布 / 分类分布 / 分小区 均汇总为 total，且各分小区内部自洽
        assertThat(sumLong(data.path("repairStatusDistribution"), "count")).isEqualTo(repairTotal);
        assertThat(sumLong(data.path("repairCategoryDistribution"), "count")).isEqualTo(repairTotal);
        JsonNode repairBy = data.path("repairByCommunity");
        assertThat(sumLong(repairBy, "total")).isEqualTo(repairTotal);
        assertThat(sumLong(repairBy, "open")).isEqualTo(repairOpen);
        assertThat(sumLong(repairBy, "overdue")).isEqualTo(repairOverdue);
        assertThat(sumLong(repairBy, "evaluated")).isEqualTo(repairEvaluated);
        for (JsonNode item : repairBy) {
            assertThat(item.path("open").asLong()).isEqualTo(
                    item.path("total").asLong() - item.path("evaluated").asLong());
        }

        // 诉求
        assertThat(sumLong(data.path("appealStatusDistribution"), "count")).isEqualTo(appealTotal);
        assertThat(sumLong(data.path("appealTypeDistribution"), "count")).isEqualTo(appealTotal);
        JsonNode appealBy = data.path("appealByCommunity");
        assertThat(sumLong(appealBy, "total")).isEqualTo(appealTotal);
        assertThat(sumLong(appealBy, "open")).isEqualTo(appealOpen);
        assertThat(sumLong(appealBy, "completed")).isEqualTo(appealCompleted);
        for (JsonNode item : appealBy) {
            assertThat(item.path("open").asLong()).isEqualTo(
                    item.path("total").asLong() - item.path("completed").asLong());
        }

        // 公告
        JsonNode annBy = data.path("announcementByCommunity");
        assertThat(sumLong(annBy, "total")).isEqualTo(o.path("announcementTotal").asLong());
        assertThat(sumLong(annBy, "published")).isEqualTo(o.path("announcementPublished").asLong());
        assertThat(sumLong(annBy, "viewCount")).isEqualTo(o.path("announcementViewTotal").asLong());

        // 费用：状态分布 / 类型分布 / 账期 / 分小区 的 count 与金额汇总 = overview
        assertThat(sumLong(data.path("feeStatusDistribution"), "count")).isEqualTo(billTotal);
        assertThat(sumDecimal(data.path("feeStatusDistribution"), "amount")).isEqualByComparingTo(amountTotal);
        assertThat(sumLong(data.path("feeTypeDistribution"), "count")).isEqualTo(billTotal);
        assertThat(sumDecimal(data.path("feeTypeDistribution"), "amount")).isEqualByComparingTo(amountTotal);
        JsonNode periods = data.path("feeCollectionByPeriod");
        assertThat(sumLong(periods, "billCount")).isEqualTo(billTotal);
        assertThat(sumDecimal(periods, "totalAmount")).isEqualByComparingTo(amountTotal);
        assertThat(sumDecimal(periods, "paidAmount")).isEqualByComparingTo(amountPaid);
        assertThat(sumDecimal(periods, "unpaidAmount")).isEqualByComparingTo(amountUnpaid);
        JsonNode feeBy = data.path("feeByCommunity");
        assertThat(sumLong(feeBy, "billCount")).isEqualTo(billTotal);
        assertThat(sumDecimal(feeBy, "totalAmount")).isEqualByComparingTo(amountTotal);
        assertThat(sumDecimal(feeBy, "paidAmount")).isEqualByComparingTo(amountPaid);
        assertThat(sumDecimal(feeBy, "unpaidAmount")).isEqualByComparingTo(amountUnpaid);
        assertThat(sumLong(feeBy, "overdueCount")).isEqualTo(o.path("overdueBillCount").asLong());
        for (JsonNode fee : feeBy) {
            assertThat(fee.path("unpaidAmount").decimalValue()).isEqualByComparingTo(
                    fee.path("totalAmount").decimalValue().subtract(fee.path("paidAmount").decimalValue()));
            assertThat(fee.path("collectionRate").decimalValue()).isEqualByComparingTo(
                    expectedRate(fee.path("paidAmount").decimalValue(), fee.path("totalAmount").decimalValue()));
            assertThat(fee.path("overdueCount").isNumber()).isTrue();
        }
        for (JsonNode period : periods) {
            assertThat(period.path("unpaidAmount").decimalValue()).isEqualByComparingTo(
                    period.path("totalAmount").decimalValue().subtract(period.path("paidAmount").decimalValue()));
            assertThat(period.path("collectionRate").decimalValue()).isEqualByComparingTo(
                    expectedRate(period.path("paidAmount").decimalValue(), period.path("totalAmount").decimalValue()));
        }

        // 趋势 created 之和 = 对应总数；每天非负
        assertThat(sumLong(data.path("repairTrend"), "created")).isEqualTo(repairTotal);
        assertThat(sumLong(data.path("appealTrend"), "created")).isEqualTo(appealTotal);
        for (JsonNode point : data.path("repairTrend")) {
            assertThat(point.path("created").asLong()).isNotNegative();
            assertThat(point.path("completed").asLong()).isNotNegative();
        }
        for (JsonNode point : data.path("appealTrend")) {
            assertThat(point.path("created").asLong()).isNotNegative();
            assertThat(point.path("completed").asLong()).isNotNegative();
        }
    }

    private static void assertTrendCoversRange(JsonNode trend, LocalDate start, LocalDate end) {
        int expectedDays = (int) ChronoUnit.DAYS.between(start, end) + 1;
        assertThat(trend.size()).as("趋势应覆盖范围内每一天").isEqualTo(expectedDays);
        LocalDate expectedDate = start;
        for (JsonNode point : trend) {
            assertThat(point.path("date").asText()).isEqualTo(expectedDate.toString());
            assertThat(point.path("created").isNumber()).isTrue();
            assertThat(point.path("completed").isNumber()).isTrue();
            expectedDate = expectedDate.plusDays(1);
        }
        assertThat(expectedDate).isEqualTo(end.plusDays(1));
    }

    // ==================== 条目断言与取值工具 ====================

    private static JsonNode itemBy(JsonNode array, String field, String value) {
        for (JsonNode item : array) {
            if (value.equals(item.path(field).asText())) {
                return item;
            }
        }
        return null;
    }

    private static long sumLong(JsonNode array, String field) {
        long sum = 0;
        for (JsonNode item : array) {
            JsonNode value = item.path(field);
            assertThat(value.isNumber()).as("字段 %s 应为数字: %s", field, item).isTrue();
            sum += value.asLong();
        }
        return sum;
    }

    private static BigDecimal sumDecimal(JsonNode array, String field) {
        BigDecimal sum = BigDecimal.ZERO;
        for (JsonNode item : array) {
            JsonNode value = item.path(field);
            assertThat(value.isNumber()).as("字段 %s 应为数字: %s", field, item).isTrue();
            sum = sum.add(value.decimalValue());
        }
        return sum;
    }

    private static void assertAllCountsPositive(JsonNode array) {
        for (JsonNode item : array) {
            assertThat(item.path("count").asLong()).as("分布条目 count 应 > 0: %s", item).isPositive();
        }
    }

    private static void assertStatusCount(JsonNode array, String status, String label, long count) {
        JsonNode item = itemBy(array, "status", status);
        assertThat(item).as("缺少状态 %s", status).isNotNull();
        assertThat(item.path("label").asText()).isEqualTo(label);
        assertThat(item.path("count").asLong()).isEqualTo(count);
    }

    private static void assertTypeCount(JsonNode array, String type, String label, long count) {
        JsonNode item = itemBy(array, "type", type);
        assertThat(item).as("缺少类型 %s", type).isNotNull();
        assertThat(item.path("label").asText()).isEqualTo(label);
        assertThat(item.path("count").asLong()).isEqualTo(count);
    }

    private static long categoryCount(JsonNode array, String category) {
        JsonNode item = itemBy(array, "category", category);
        assertThat(item).as("缺少分类 %s", category).isNotNull();
        return item.path("count").asLong();
    }

    private static void assertFeeStatus(JsonNode array, String status, String label, long count, String amount) {
        JsonNode item = itemBy(array, "status", status);
        assertThat(item).as("缺少费用状态 %s", status).isNotNull();
        assertThat(item.path("label").asText()).isEqualTo(label);
        assertThat(item.path("count").asLong()).isEqualTo(count);
        assertMoney(item.path("amount"), amount);
    }

    private static void assertFeeType(JsonNode array, String feeType, String label, long count, String amount) {
        JsonNode item = itemBy(array, "feeType", feeType);
        assertThat(item).as("缺少费用类型 %s", feeType).isNotNull();
        assertThat(item.path("label").asText()).isEqualTo(label);
        assertThat(item.path("count").asLong()).isEqualTo(count);
        assertMoney(item.path("amount"), amount);
    }

    private static void assertFeePeriod(JsonNode item, String period, long billCount, String totalAmount,
                                        String paidAmount, String unpaidAmount, String collectionRate) {
        assertThat(item.path("period").asText()).isEqualTo(period);
        assertThat(item.path("billCount").asLong()).isEqualTo(billCount);
        assertMoney(item.path("totalAmount"), totalAmount);
        assertMoney(item.path("paidAmount"), paidAmount);
        assertMoney(item.path("unpaidAmount"), unpaidAmount);
        assertMoney(item.path("collectionRate"), collectionRate);
    }

    private static void assertAnnouncementCommunity(JsonNode item, long communityId, String name,
                                                    long total, long published, long viewCount) {
        assertThat(item.path("communityId").asLong()).isEqualTo(communityId);
        assertThat(item.path("communityName").asText()).isEqualTo(name);
        assertThat(item.path("total").asLong()).isEqualTo(total);
        assertThat(item.path("published").asLong()).isEqualTo(published);
        assertThat(item.path("viewCount").asLong()).isEqualTo(viewCount);
    }

    private static void assertRepairCommunity(JsonNode item, long communityId, String name,
                                             long total, long open, long overdue, long evaluated) {
        assertThat(item.path("communityId").asLong()).isEqualTo(communityId);
        assertThat(item.path("communityName").asText()).isEqualTo(name);
        assertThat(item.path("total").asLong()).isEqualTo(total);
        assertThat(item.path("open").asLong()).isEqualTo(open);
        assertThat(item.path("overdue").asLong()).isEqualTo(overdue);
        assertThat(item.path("evaluated").asLong()).isEqualTo(evaluated);
    }

    private static void assertAppealCommunity(JsonNode item, long communityId, String name,
                                             long total, long open, long completed) {
        assertThat(item.path("communityId").asLong()).isEqualTo(communityId);
        assertThat(item.path("communityName").asText()).isEqualTo(name);
        assertThat(item.path("total").asLong()).isEqualTo(total);
        assertThat(item.path("open").asLong()).isEqualTo(open);
        assertThat(item.path("completed").asLong()).isEqualTo(completed);
    }

    private static void assertFeeCommunity(JsonNode item, long communityId, String name, long billCount,
                                          String totalAmount, String paidAmount, String unpaidAmount,
                                          String collectionRate, long overdueCount) {
        assertThat(item.path("communityId").asLong()).isEqualTo(communityId);
        assertThat(item.path("communityName").asText()).isEqualTo(name);
        assertThat(item.path("billCount").asLong()).isEqualTo(billCount);
        assertMoney(item.path("totalAmount"), totalAmount);
        assertMoney(item.path("paidAmount"), paidAmount);
        assertMoney(item.path("unpaidAmount"), unpaidAmount);
        assertMoney(item.path("collectionRate"), collectionRate);
        assertThat(item.path("overdueCount").asLong()).isEqualTo(overdueCount);
    }

    private static void assertMoney(JsonNode node, String expected) {
        assertThat(node.isNumber()).as("应为数字，实际: %s", node).isTrue();
        assertThat(node.decimalValue()).isEqualByComparingTo(expected);
    }

    private static void assertMoney(JsonNode node, BigDecimal expected) {
        assertThat(node.isNumber()).as("应为数字，实际: %s", node).isTrue();
        assertThat(node.decimalValue()).isEqualByComparingTo(expected);
    }

    private static BigDecimal expectedRate(BigDecimal paid, BigDecimal total) {
        if (total == null || total.signum() == 0) {
            return new BigDecimal("0.00");
        }
        return paid.multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_UP);
    }
}
