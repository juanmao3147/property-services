package com.community.property.billing;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 账单查询：分页/过滤/关键字、OWNER 数据归属、BillVO 全部字段与关联 payment。
 */
@Transactional
class BillQueryIntegrationTest extends BillingTestSupport {

    private static final YearMonth CURRENT = YearMonth.now(ZoneId.of("Asia/Shanghai"));
    private static final YearMonth PREVIOUS = CURRENT.minusMonths(1);
    private static final String CURRENT_PERIOD = CURRENT.toString();
    private static final String PREVIOUS_PERIOD = PREVIOUS.toString();

    @Test
    void ownerOnlySeesOwnBillsWhileStaffAndAdminSeeAll() throws Exception {
        JsonNode owner1 = dataOf(getAs("owner1", "/api/bills", 200));
        assertThat(owner1.path("total").asLong()).isEqualTo(8L);
        assertThat(owner1.path("page").asInt()).isEqualTo(1);
        assertThat(owner1.path("size").asInt()).isEqualTo(10);
        assertThat(owner1.path("pages").asInt()).isEqualTo(1);
        assertThat(owner1.path("list").size()).isEqualTo(8);
        for (JsonNode item : owner1.path("list")) {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(4L);
            assertThat(item.path("ownerName").asText()).isEqualTo("陈晨");
        }

        // OWNER 传入他人 ownerUserId 被强制忽略，仍仅返回本人
        JsonNode forced = dataOf(getAs("owner1", "/api/bills", 200, "ownerUserId", "5", "size", "100"));
        assertThat(forced.path("total").asLong()).isEqualTo(8L);
        for (JsonNode item : forced.path("list")) {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(4L);
        }

        JsonNode owner2 = dataOf(getAs("owner2", "/api/bills", 200, "size", "100"));
        assertThat(owner2.path("total").asLong()).isEqualTo(6L);
        for (JsonNode item : owner2.path("list")) {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(5L);
        }

        // STAFF / ADMIN 可看全部，且可用 ownerUserId 过滤
        assertThat(dataOf(getAs("staff1", "/api/bills", 200)).path("total").asLong()).isEqualTo(20L);
        assertThat(dataOf(getAs("staff2", "/api/bills", 200)).path("total").asLong()).isEqualTo(20L);
        assertThat(dataOf(getAs("admin", "/api/bills", 200)).path("total").asLong()).isEqualTo(20L);
        JsonNode filteredByOwner = dataOf(getAs("staff1", "/api/bills", 200, "ownerUserId", "4"));
        assertThat(filteredByOwner.path("total").asLong()).isEqualTo(8L);
        for (JsonNode item : filteredByOwner.path("list")) {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(4L);
        }
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "ownerUserId", "999999")).path("total").asLong())
                .isZero();

        getAs(null, "/api/bills", 401);
    }

    @Test
    void filtersKeywordAndPaginationWork() throws Exception {
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "communityId", "2")).path("total").asLong()).isEqualTo(6L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "feeType", "PROPERTY")).path("total").asLong())
                .isEqualTo(14L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "feeType", "PARKING")).path("total").asLong())
                .isEqualTo(6L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "period", CURRENT_PERIOD)).path("total").asLong())
                .isEqualTo(10L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "period", PREVIOUS_PERIOD)).path("total").asLong())
                .isEqualTo(10L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "status", "PAID")).path("total").asLong()).isEqualTo(9L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "status", "OVERDUE")).path("total").asLong())
                .isEqualTo(3L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "status", "UNPAID")).path("total").asLong())
                .isEqualTo(8L);

        // 组合过滤：communityId=1 的当前月停车费（已缴 1 + 未缴 1）
        JsonNode combined = dataOf(getAs("staff1", "/api/bills", 200,
                "communityId", "1", "feeType", "PARKING", "period", CURRENT_PERIOD));
        assertThat(combined.path("total").asLong()).isEqualTo(2L);
        for (JsonNode item : combined.path("list")) {
            assertThat(item.path("communityId").asLong()).isEqualTo(1L);
            assertThat(item.path("feeType").asText()).isEqualTo("PARKING");
            assertThat(item.path("period").asText()).isEqualTo(CURRENT_PERIOD);
        }

        // keyword 匹配 billNo / 业主姓名 / 房号 / 车位号
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "keyword", "陈晨")).path("total").asLong()).isEqualTo(8L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "keyword", "1-101")).path("total").asLong()).isEqualTo(4L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "keyword", "B1-001")).path("total").asLong()).isEqualTo(2L);
        String currentBillNo = "BL" + CURRENT_PERIOD.replace("-", "") + "P0001";
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "keyword", currentBillNo)).path("total").asLong())
                .isEqualTo(1L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "keyword", "不存在xyz")).path("total").asLong()).isZero();
        // keyword + 其他条件组合
        assertThat(dataOf(getAs("staff1", "/api/bills", 200,
                "keyword", "陈晨", "status", "PAID")).path("total").asLong()).isEqualTo(6L);
        assertThat(dataOf(getAs("staff1", "/api/bills", 200,
                "keyword", "B1-001", "feeType", "PARKING")).path("total").asLong()).isEqualTo(2L);

        // 分页
        JsonNode page1 = dataOf(getAs("staff1", "/api/bills", 200, "page", "1", "size", "5"));
        assertThat(page1.path("list").size()).isEqualTo(5);
        assertThat(page1.path("total").asLong()).isEqualTo(20L);
        assertThat(page1.path("page").asInt()).isEqualTo(1);
        assertThat(page1.path("size").asInt()).isEqualTo(5);
        assertThat(page1.path("pages").asInt()).isEqualTo(4);

        JsonNode page4 = dataOf(getAs("staff1", "/api/bills", 200, "page", "4", "size", "5"));
        assertThat(page4.path("list").size()).isEqualTo(5);
        assertThat(page4.path("page").asInt()).isEqualTo(4);
        JsonNode page5 = dataOf(getAs("staff1", "/api/bills", 200, "page", "5", "size", "5"));
        assertThat(page5.path("list").size()).isZero();
        assertThat(page5.path("total").asLong()).isEqualTo(20L);

        // size 超过 100 被限制；page/size 非法值归一化
        JsonNode capped = dataOf(getAs("staff1", "/api/bills", 200, "size", "1000"));
        assertThat(capped.path("size").asInt()).isEqualTo(100);
        assertThat(capped.path("list").size()).isEqualTo(20);
        JsonNode normalized = dataOf(getAs("staff1", "/api/bills", 200, "page", "0", "size", "0"));
        assertThat(normalized.path("page").asInt()).isEqualTo(1);
        assertThat(normalized.path("size").asInt()).isEqualTo(10);
        assertThat(normalized.path("list").size()).isEqualTo(10);

        // 不存在的 communityId → 空结果
        assertThat(dataOf(getAs("staff1", "/api/bills", 200, "communityId", "999999")).path("total").asLong())
                .isZero();
    }

    @Test
    void invalidFiltersReturn400() throws Exception {
        assertThat(messageOf(getAs("staff1", "/api/bills", 400, "status", "UNKNOWN"))).contains("账单状态");
        assertThat(messageOf(getAs("staff1", "/api/bills", 400, "feeType", "WATER"))).contains("收费类型");
        assertThat(messageOf(getAs("staff1", "/api/bills", 400, "period", "2026-13"))).contains("账期");
        assertThat(messageOf(getAs("staff1", "/api/bills", 400, "period", "2026-1"))).contains("账期");
        assertThat(messageOf(getAs("staff1", "/api/bills", 400, "period", "abc"))).contains("账期");
    }

    @Test
    void billVoContainsJoinedFieldsAndPayment() throws Exception {
        // 已缴清物业费：id=7（owner1 当前月 1-101），含 payment 与房屋/楼栋 join
        JsonNode paidProperty = dataOf(getAs("owner1", "/api/bills/7", 200));
        assertThat(paidProperty.path("id").asLong()).isEqualTo(7L);
        assertThat(paidProperty.path("billNo").asText())
                .isEqualTo("BL" + CURRENT_PERIOD.replace("-", "") + "P0001");
        assertThat(paidProperty.path("communityId").asLong()).isEqualTo(1L);
        assertThat(paidProperty.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(paidProperty.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(paidProperty.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(paidProperty.path("roomId").asLong()).isEqualTo(1L);
        assertThat(paidProperty.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(paidProperty.path("roomNo").asText()).isEqualTo("1-101");
        assertThat(paidProperty.path("parkingSpaceId").isNull()).isTrue();
        assertThat(paidProperty.path("spaceNo").isNull()).isTrue();
        assertThat(paidProperty.path("plateNumber").isNull()).isTrue();
        assertThat(paidProperty.path("feeType").asText()).isEqualTo("PROPERTY");
        assertThat(paidProperty.path("feeTypeLabel").asText()).isEqualTo("物业费");
        assertThat(paidProperty.path("period").asText()).isEqualTo(CURRENT_PERIOD);
        assertThat(paidProperty.path("amount").decimalValue()).isEqualByComparingTo("250.60");
        assertThat(paidProperty.path("dueDate").asText()).isEqualTo(CURRENT.atEndOfMonth().toString());
        assertThat(paidProperty.path("status").asText()).isEqualTo("PAID");
        assertThat(paidProperty.path("statusLabel").asText()).isEqualTo("已缴清");
        assertThat(paidProperty.path("paidAt").asText()).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(paidProperty.path("generatedAt").asText()).isNotBlank();
        assertThat(paidProperty.path("createdAt").asText()).isNotBlank();
        assertThat(paidProperty.path("updatedAt").asText()).isNotBlank();

        JsonNode payment = paidProperty.path("payment");
        assertThat(payment.isObject()).isTrue();
        assertThat(payment.path("id").asLong()).isEqualTo(1L);
        assertThat(payment.path("paymentNo").asText())
                .isEqualTo("PAY" + CURRENT_PERIOD.replace("-", "") + "P0001");
        assertThat(payment.path("billId").asLong()).isEqualTo(7L);
        assertThat(payment.path("billNo").asText()).isEqualTo(paidProperty.path("billNo").asText());
        assertThat(payment.path("communityId").asLong()).isEqualTo(1L);
        assertThat(payment.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(payment.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(payment.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(payment.path("feeType").asText()).isEqualTo("PROPERTY");
        assertThat(payment.path("feeTypeLabel").asText()).isEqualTo("物业费");
        assertThat(payment.path("period").asText()).isEqualTo(CURRENT_PERIOD);
        assertThat(payment.path("amount").decimalValue()).isEqualByComparingTo("250.60");
        assertThat(payment.path("payMethod").asText()).isEqualTo("ALIPAY");
        assertThat(payment.path("payMethodLabel").asText()).isEqualTo("支付宝");
        assertThat(payment.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(payment.path("paidAt").asText()).isNotBlank();
        assertThat(payment.path("remark").asText()).isEqualTo("演示种子缴费记录");
        assertThat(payment.path("createdAt").asText()).isNotBlank();

        // 已缴清停车费：id=21（owner1 上月 B1-001），含车位/车牌 join
        JsonNode paidParking = dataOf(getAs("owner1", "/api/bills/21", 200));
        assertThat(paidParking.path("feeType").asText()).isEqualTo("PARKING");
        assertThat(paidParking.path("feeTypeLabel").asText()).isEqualTo("停车费");
        assertThat(paidParking.path("period").asText()).isEqualTo(PREVIOUS_PERIOD);
        assertThat(paidParking.path("amount").decimalValue()).isEqualByComparingTo("150.00");
        assertThat(paidParking.path("parkingSpaceId").asLong()).isEqualTo(1L);
        assertThat(paidParking.path("spaceNo").asText()).isEqualTo("B1-001");
        assertThat(paidParking.path("plateNumber").asText()).isEqualTo("沪A·D12345");
        assertThat(paidParking.path("roomId").isNull()).isTrue();
        assertThat(paidParking.path("buildingName").isNull()).isTrue();
        assertThat(paidParking.path("roomNo").isNull()).isTrue();
        assertThat(paidParking.path("status").asText()).isEqualTo("PAID");
        assertThat(paidParking.path("payment").path("payMethod").asText()).isEqualTo("WECHAT");
        assertThat(paidParking.path("payment").path("payMethodLabel").asText()).isEqualTo("微信支付");
        assertThat(paidParking.path("payment").path("billNo").asText())
                .isEqualTo("BL" + PREVIOUS_PERIOD.replace("-", "") + "K0001");

        // 未缴清：payment=null、paidAt=null
        JsonNode unpaid = dataOf(getAs("owner1", "/api/bills/3", 200));
        assertThat(unpaid.path("status").asText()).isEqualTo("UNPAID");
        assertThat(unpaid.path("statusLabel").asText()).isEqualTo("待缴费");
        assertThat(unpaid.path("paidAt").isNull()).isTrue();
        assertThat(unpaid.path("payment").isNull()).isTrue();
        assertThat(unpaid.path("roomNo").asText()).isEqualTo("2-102");
        assertThat(unpaid.path("buildingName").asText()).isEqualTo("2号楼");

        // 逾期：label 与 payment=null
        JsonNode overdue = dataOf(getAs("owner2", "/api/bills/11", 200));
        assertThat(overdue.path("status").asText()).isEqualTo("OVERDUE");
        assertThat(overdue.path("statusLabel").asText()).isEqualTo("已逾期");
        assertThat(overdue.path("payment").isNull()).isTrue();
        assertThat(overdue.path("ownerName").asText()).isEqualTo("林悦");
        assertThat(overdue.path("roomNo").asText()).isEqualTo("2-101");
        assertThat(overdue.path("buildingName").asText()).isEqualTo("2号楼");
    }

    @Test
    void billDetailRespectsOwnershipAndListConsistency() throws Exception {
        // 本人可看；STAFF/ADMIN 可看任意；非本人 OWNER 403
        getAs("owner2", "/api/bills/4", 200);
        getAs("staff1", "/api/bills/4", 200);
        getAs("staff2", "/api/bills/4", 200);
        getAs("admin", "/api/bills/4", 200);
        MvcResult forbidden = getAs("owner1", "/api/bills/4", 403);
        assertThat(messageOf(forbidden)).contains("无权");
        getAs("owner1", "/api/bills/999999", 404);
        getAs("staff1", "/api/bills/999999", 404);
        getAs(null, "/api/bills/4", 401);

        // 列表按创建时间倒序（种子同秒，按 id 倒序兜底），且含 payment 关联
        JsonNode all = dataOf(getAs("staff1", "/api/bills", 200, "size", "100"));
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : all.path("list")) {
            ids.add(item.path("id").asLong());
        }
        assertThat(ids).hasSize(20).doesNotContain(15L);
        assertThat(ids.get(0)).isEqualTo(21L);
        assertThat(ids.get(ids.size() - 1)).isEqualTo(1L);
        for (int i = 1; i < ids.size(); i++) {
            assertThat(ids.get(i)).isLessThan(ids.get(i - 1));
        }

        JsonNode ownerList = dataOf(getAs("owner1", "/api/bills", 200, "size", "100"));
        long paidWithPayment = 0;
        long unpaidWithNullPayment = 0;
        for (JsonNode item : ownerList.path("list")) {
            if ("PAID".equals(item.path("status").asText())) {
                assertThat(item.path("payment").isObject()).isTrue();
                assertThat(item.path("payment").path("billId").asLong()).isEqualTo(item.path("id").asLong());
                assertThat(item.path("payment").path("billNo").asText()).isEqualTo(item.path("billNo").asText());
                paidWithPayment++;
            } else {
                assertThat(item.path("payment").isNull()).isTrue();
                unpaidWithNullPayment++;
            }
        }
        assertThat(paidWithPayment).isEqualTo(6L);
        assertThat(unpaidWithNullPayment).isEqualTo(2L);
    }
}
