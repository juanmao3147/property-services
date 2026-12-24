package com.community.property.billing;

import com.community.property.billing.dto.PayRequest;
import com.community.property.billing.dto.PaymentVO;
import com.community.property.billing.service.BillService;
import com.community.property.common.exception.BusinessException;
import com.community.property.security.LoginUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * 缴费登记：成功 + payment 字段、重复 409、归属越权、STAFF 代登记、逾期账单缴费、
 * 缴费记录过滤/排序、并发只成功一次。
 */
@Transactional
class BillPaymentIntegrationTest extends BillingTestSupport {

    private static final YearMonth CURRENT = YearMonth.now(ZoneId.of("Asia/Shanghai"));
    private static final YearMonth PREVIOUS = CURRENT.minusMonths(1);
    private static final String CURRENT_PERIOD = CURRENT.toString();
    private static final String PREVIOUS_PERIOD = PREVIOUS.toString();

    @Autowired
    private BillService billService;

    @Test
    void ownerPaysOwnUnpaidBillAndReceivesNotificationAndAudit() throws Exception {
        int auditBefore = auditCount("登记缴费", "费用账单");
        int notifBefore = notificationCount(4L, "BILL", "缴费成功");

        MvcResult result = postAs("owner1", "/api/bills/3/pay", map(
                "payMethod", "WECHAT", "remark", "12月物业费"), 200);
        JsonNode payment = dataOf(result);
        assertThat(payment.path("id").asLong()).isPositive();
        assertThat(payment.path("paymentNo").asText())
                .isEqualTo("PAY" + CURRENT_PERIOD.replace("-", "") + "P0006");
        assertThat(payment.path("billId").asLong()).isEqualTo(3L);
        assertThat(payment.path("billNo").asText())
                .isEqualTo("BL" + CURRENT_PERIOD.replace("-", "") + "P0006");
        assertThat(payment.path("communityId").asLong()).isEqualTo(1L);
        assertThat(payment.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(payment.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(payment.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(payment.path("feeType").asText()).isEqualTo("PROPERTY");
        assertThat(payment.path("feeTypeLabel").asText()).isEqualTo("物业费");
        assertThat(payment.path("period").asText()).isEqualTo(CURRENT_PERIOD);
        assertThat(payment.path("amount").decimalValue()).isEqualByComparingTo("358.40");
        assertThat(payment.path("payMethod").asText()).isEqualTo("WECHAT");
        assertThat(payment.path("payMethodLabel").asText()).isEqualTo("微信支付");
        assertThat(payment.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(payment.path("paidAt").asText()).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(payment.path("remark").asText()).isEqualTo("12月物业费");
        assertThat(payment.path("createdAt").asText()).isNotBlank();

        // 账单状态与 payment 关联
        JsonNode bill = dataOf(getAs("owner1", "/api/bills/3", 200));
        assertThat(bill.path("status").asText()).isEqualTo("PAID");
        assertThat(bill.path("statusLabel").asText()).isEqualTo("已缴清");
        assertThat(bill.path("paidAt").asText()).isNotBlank();
        assertThat(bill.path("payment").path("id").asLong()).isEqualTo(payment.path("id").asLong());
        assertThat(bill.path("payment").path("paymentNo").asText()).isEqualTo(payment.path("paymentNo").asText());
        assertThat(bill.path("payment").path("payMethodLabel").asText()).isEqualTo("微信支付");

        // 数据库落库
        assertThat(billStatus(3L)).isEqualTo("PAID");
        assertThat(count("SELECT COUNT(*) FROM payments WHERE bill_id = 3")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE id = 3 AND paid_at IS NOT NULL")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT owner_user_id FROM payments WHERE bill_id = 3", Long.class)).isEqualTo(4L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT amount FROM payments WHERE bill_id = 3", BigDecimal.class)).isEqualByComparingTo("358.40");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT pay_method FROM payments WHERE bill_id = 3", String.class)).isEqualTo("WECHAT");

        // 通知：业主一条 BILL「缴费成功」，带详情 link，bizId=账单 id
        assertThat(notificationCount(4L, "BILL", "缴费成功")).isEqualTo(notifBefore + 1);
        var notification = jdbcTemplate.queryForMap(
                "SELECT type, biz_type, biz_id, link, content FROM notifications "
                        + "WHERE user_id = 4 AND title = '缴费成功' ORDER BY id DESC LIMIT 1");
        assertThat(notification.get("type")).isEqualTo("BILL");
        assertThat(notification.get("biz_type")).isEqualTo("BILL");
        assertThat(((Number) notification.get("biz_id")).longValue()).isEqualTo(3L);
        assertThat(notification.get("link")).isEqualTo("/pages/bills/detail?id=3");
        assertThat((String) notification.get("content")).contains("物业费").contains("358.40").contains("微信支付");

        // 审计：登记缴费（@Audit），resourceId 为路径账单 id
        assertThat(auditCount("登记缴费", "费用账单")).isEqualTo(auditBefore + 1);
        assertThat(auditCountByResource("登记缴费", "费用账单", "3")).isEqualTo(1);
        var audit = jdbcTemplate.queryForMap(
                "SELECT method, path, username, result FROM audit_logs WHERE action = '登记缴费' AND resource_id = '3' ORDER BY id DESC LIMIT 1");
        assertThat(audit.get("method")).isEqualTo("POST");
        assertThat(audit.get("path")).isEqualTo("/api/bills/3/pay");
        assertThat(audit.get("username")).isEqualTo("owner1");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");
    }

    @Test
    void duplicatePaymentAndAlreadyPaidReturn409() throws Exception {
        assertThat(dataOf(postAs("owner1", "/api/bills/3/pay", map("payMethod", "WECHAT"), 200))
                .path("paymentNo").asText()).isNotBlank();
        int paymentsAfterFirst = count("SELECT COUNT(*) FROM payments WHERE bill_id = 3");
        int notifAfterFirst = notificationCount(4L, "BILL", "缴费成功");
        int auditSuccessBefore = auditCount("登记缴费", "费用账单", "SUCCESS");
        int auditFailureBefore = auditCount("登记缴费", "费用账单", "FAILURE");

        // 重复缴同一账单 → 409，不产生第二条 payment/通知
        MvcResult duplicate = postAs("owner1", "/api/bills/3/pay", map("payMethod", "ALIPAY"), 409);
        assertThat(messageOf(duplicate)).contains("已缴清");
        assertThat(count("SELECT COUNT(*) FROM payments WHERE bill_id = 3")).isEqualTo(paymentsAfterFirst);
        assertThat(notificationCount(4L, "BILL", "缴费成功")).isEqualTo(notifAfterFirst);
        assertThat(billStatus(3L)).isEqualTo("PAID");
        assertThat(auditCount("登记缴费", "费用账单", "SUCCESS")).isEqualTo(auditSuccessBefore);
        assertThat(auditCount("登记缴费", "费用账单", "FAILURE")).isEqualTo(auditFailureBefore + 1);
        // 失败审计不解析路径 resourceId（AuditAspect 仅成功时填充），成功审计带账单 id=3
        assertThat(auditCountByResource("登记缴费", "费用账单", "3")).isEqualTo(1);

        // 直接对种子已缴清账单缴费 → 409，不新增 payment
        MvcResult alreadyPaid = postAs("owner1", "/api/bills/7/pay", map("payMethod", "WECHAT"), 409);
        assertThat(messageOf(alreadyPaid)).contains("已缴清");
        assertThat(count("SELECT COUNT(*) FROM payments WHERE bill_id = 7")).isEqualTo(1);

        // STAFF 重复缴也 409
        postAs("staff1", "/api/bills/7/pay", map("payMethod", "BANK"), 409);
    }

    @Test
    void payRespectsOwnershipAndNotFound() throws Exception {
        // 业主不能缴他人账单 → 403，状态与缴费记录不变
        MvcResult forbidden = postAs("owner1", "/api/bills/4/pay", map("payMethod", "WECHAT"), 403);
        assertThat(messageOf(forbidden)).contains("无权");
        assertThat(billStatus(4L)).isEqualTo("UNPAID");
        assertThat(count("SELECT COUNT(*) FROM payments WHERE bill_id = 4")).isZero();
        assertThat(notificationCount(5L, "BILL", "缴费成功")).isZero();

        // 他人账单的详情同样 403
        getAs("owner1", "/api/bills/4", 403);

        // 不存在账单 → 404
        postAs("owner1", "/api/bills/999999/pay", map("payMethod", "WECHAT"), 404);
        postAs("staff1", "/api/bills/999999/pay", map("payMethod", "WECHAT"), 404);

        // 未登录不能缴费
        postAs(null, "/api/bills/3/pay", map("payMethod", "WECHAT"), 401);
        assertThat(billStatus(3L)).isEqualTo("UNPAID");
    }

    @Test
    void staffCanRegisterPaymentForOwnerAndNotificationGoesToOwner() throws Exception {
        int notifOwner1Before = notificationCount(4L, "BILL", "缴费成功");
        int notifOwner2Before = notificationCount(5L, "BILL", "缴费成功");

        JsonNode payment = dataOf(postAs("staff1", "/api/bills/4/pay", map(
                "payMethod", "BANK", "remark", "物业前台代收"), 200));
        assertThat(payment.path("billId").asLong()).isEqualTo(4L);
        assertThat(payment.path("ownerUserId").asLong()).isEqualTo(5L);
        assertThat(payment.path("ownerName").asText()).isEqualTo("林悦");
        assertThat(payment.path("communityId").asLong()).isEqualTo(1L);
        assertThat(payment.path("amount").decimalValue()).isEqualByComparingTo("268.80");
        assertThat(payment.path("payMethod").asText()).isEqualTo("BANK");
        assertThat(payment.path("payMethodLabel").asText()).isEqualTo("银行卡");
        assertThat(payment.path("remark").asText()).isEqualTo("物业前台代收");
        assertThat(payment.path("status").asText()).isEqualTo("SUCCESS");

        // payment.owner_user_id 仍为账单业主，而不是操作人
        assertThat(jdbcTemplate.queryForObject(
                "SELECT owner_user_id FROM payments WHERE bill_id = 4", Long.class)).isEqualTo(5L);
        assertThat(billStatus(4L)).isEqualTo("PAID");

        // 通知发业主（owner2），不发操作人（staff1 的计数不变）
        assertThat(notificationCount(5L, "BILL", "缴费成功")).isEqualTo(notifOwner2Before + 1);
        assertThat(notificationCount(4L, "BILL", "缴费成功")).isEqualTo(notifOwner1Before);
        var notification = jdbcTemplate.queryForMap(
                "SELECT biz_id, link FROM notifications WHERE user_id = 5 AND title = '缴费成功' ORDER BY id DESC LIMIT 1");
        assertThat(((Number) notification.get("biz_id")).longValue()).isEqualTo(4L);
        assertThat(notification.get("link")).isEqualTo("/pages/bills/detail?id=4");

        // 操作人为 staff1
        var audit = jdbcTemplate.queryForMap(
                "SELECT username, user_name, result FROM audit_logs WHERE action = '登记缴费' AND resource_id = '4' ORDER BY id DESC LIMIT 1");
        assertThat(audit.get("username")).isEqualTo("staff1");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");

        // 业主本人能看到新的缴费记录
        JsonNode payments = dataOf(getAs("owner2", "/api/payments", 200));
        assertThat(payments.path("total").asLong()).isEqualTo(1L);
        assertThat(payments.path("list").get(0).path("billId").asLong()).isEqualTo(4L);

        // ADMIN 也可代登记
        JsonNode adminPayment = dataOf(postAs("admin", "/api/bills/3/pay", map("payMethod", "ALIPAY"), 200));
        assertThat(adminPayment.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(billStatus(3L)).isEqualTo("PAID");
    }

    @Test
    void ownerCanPayOverdueBill() throws Exception {
        assertThat(billStatus(13L)).isEqualTo("OVERDUE");
        JsonNode payment = dataOf(postAs("owner2", "/api/bills/13/pay", map(
                "payMethod", "ALIPAY", "remark", "补缴上月物业费"), 200));
        assertThat(payment.path("billId").asLong()).isEqualTo(13L);
        assertThat(payment.path("period").asText()).isEqualTo(PREVIOUS_PERIOD);
        assertThat(payment.path("amount").decimalValue()).isEqualByComparingTo("313.60");
        assertThat(payment.path("payMethod").asText()).isEqualTo("ALIPAY");
        assertThat(payment.path("payMethodLabel").asText()).isEqualTo("支付宝");
        assertThat(payment.path("paymentNo").asText())
                .isEqualTo("PAY" + PREVIOUS_PERIOD.replace("-", "") + "P0002");

        assertThat(billStatus(13L)).isEqualTo("PAID");
        JsonNode bill = dataOf(getAs("owner2", "/api/bills/13", 200));
        assertThat(bill.path("status").asText()).isEqualTo("PAID");
        assertThat(bill.path("statusLabel").asText()).isEqualTo("已缴清");
        assertThat(bill.path("paidAt").asText()).isNotBlank();
        assertThat(bill.path("payment").path("id").asLong()).isEqualTo(payment.path("id").asLong());
        assertThat(notificationCount(5L, "BILL", "缴费成功")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payments WHERE bill_id = 13")).isEqualTo(1);
    }

    @Test
    void invalidPayRequestsReturn400AndLeaveBillUnpaid() throws Exception {
        // 缺缴费方式
        MvcResult missing = postAs("owner1", "/api/bills/3/pay", map("remark", "无方式"), 400);
        assertThat(messageOf(missing)).contains("缴费方式");
        MvcResult blank = postAs("owner1", "/api/bills/3/pay", map("payMethod", " "), 400);
        assertThat(messageOf(blank)).contains("缴费方式");
        // 非法缴费方式
        MvcResult invalid = postAs("owner1", "/api/bills/3/pay", map("payMethod", "CASH"), 400);
        assertThat(messageOf(invalid)).contains("缴费方式");
        // 备注超长
        String longRemark = "x".repeat(256);
        MvcResult longRemarkResult = postAs("owner1", "/api/bills/3/pay", map(
                "payMethod", "WECHAT", "remark", longRemark), 400);
        assertThat(messageOf(longRemarkResult)).contains("备注");
        // 请求体非法
        postAs("owner1", "/api/bills/3/pay", null, 400);

        // 校验失败不产生任何缴费/状态变化/通知
        assertThat(billStatus(3L)).isEqualTo("UNPAID");
        assertThat(count("SELECT COUNT(*) FROM payments WHERE bill_id = 3")).isZero();
        assertThat(notificationCount(4L, "BILL", "缴费成功")).isZero();
    }

    @Test
    void paymentListSupportsOwnerScopeFiltersOrderingAndPagination() throws Exception {
        JsonNode owner1 = dataOf(getAs("owner1", "/api/payments", 200, "size", "100"));
        assertThat(owner1.path("total").asLong()).isEqualTo(6L);
        for (JsonNode item : owner1.path("list")) {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(4L);
            assertThat(item.path("ownerName").asText()).isEqualTo("陈晨");
        }
        // OWNER 传他人 ownerUserId 仍强制本人
        JsonNode forced = dataOf(getAs("owner1", "/api/payments", 200, "ownerUserId", "5", "size", "100"));
        assertThat(forced.path("total").asLong()).isEqualTo(6L);
        for (JsonNode item : forced.path("list")) {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(4L);
        }

        assertThat(dataOf(getAs("owner2", "/api/payments", 200)).path("total").asLong()).isZero();
        assertThat(dataOf(getAs("owner3", "/api/payments", 200)).path("total").asLong()).isEqualTo(3L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "size", "100")).path("total").asLong()).isEqualTo(9L);
        assertThat(dataOf(getAs("staff2", "/api/payments", 200)).path("total").asLong()).isEqualTo(9L);
        assertThat(dataOf(getAs("admin", "/api/payments", 200)).path("total").asLong()).isEqualTo(9L);

        // STAFF 过滤
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "communityId", "2")).path("total").asLong())
                .isEqualTo(3L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "feeType", "PROPERTY")).path("total").asLong())
                .isEqualTo(6L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "feeType", "PARKING")).path("total").asLong())
                .isEqualTo(3L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "period", CURRENT_PERIOD)).path("total").asLong())
                .isEqualTo(2L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "period", PREVIOUS_PERIOD)).path("total").asLong())
                .isEqualTo(7L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200,
                "communityId", "1", "feeType", "PROPERTY")).path("total").asLong()).isEqualTo(4L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "ownerUserId", "4")).path("total").asLong())
                .isEqualTo(6L);

        // keyword 匹配 paymentNo / billNo / 业主姓名 / 房号 / 车位号
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "keyword", "陈晨")).path("total").asLong())
                .isEqualTo(6L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "keyword", "B1-001")).path("total").asLong())
                .isEqualTo(2L);
        String paymentNo = "PAY" + CURRENT_PERIOD.replace("-", "") + "P0001";
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "keyword", paymentNo)).path("total").asLong())
                .isEqualTo(1L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "keyword", "周舟")).path("total").asLong())
                .isEqualTo(3L);
        assertThat(dataOf(getAs("staff1", "/api/payments", 200, "keyword", "不存在xyz")).path("total").asLong())
                .isZero();

        // 排序：paidAt 倒序（同秒按 id 倒序兜底）；当前月 2 笔在前，上月 7 笔在后
        JsonNode all = dataOf(getAs("staff1", "/api/payments", 200, "size", "100"));
        List<String> paidAts = new ArrayList<>();
        for (JsonNode item : all.path("list")) {
            paidAts.add(item.path("paidAt").asText());
        }
        assertThat(paidAts).hasSize(9);
        for (int i = 1; i < paidAts.size(); i++) {
            assertThat(paidAts.get(i - 1).compareTo(paidAts.get(i))).isGreaterThanOrEqualTo(0);
        }
        assertThat(all.path("list").get(0).path("period").asText()).isEqualTo(CURRENT_PERIOD);
        assertThat(all.path("list").get(1).path("period").asText()).isEqualTo(CURRENT_PERIOD);
        for (int i = 2; i < all.path("list").size(); i++) {
            assertThat(all.path("list").get(i).path("period").asText()).isEqualTo(PREVIOUS_PERIOD);
        }

        // PaymentVO 字段完整（取当前月停车费缴费记录 id=7）
        JsonNode payment7 = null;
        for (JsonNode item : all.path("list")) {
            if (item.path("id").asLong() == 7L) {
                payment7 = item;
            }
        }
        assertThat(payment7).isNotNull();
        assertThat(payment7.path("paymentNo").asText()).isEqualTo("PAY" + CURRENT_PERIOD.replace("-", "") + "K0001");
        assertThat(payment7.path("billId").asLong()).isEqualTo(18L);
        assertThat(payment7.path("billNo").asText())
                .isEqualTo("BL" + CURRENT_PERIOD.replace("-", "") + "K0001");
        assertThat(payment7.path("communityId").asLong()).isEqualTo(1L);
        assertThat(payment7.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(payment7.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(payment7.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(payment7.path("feeType").asText()).isEqualTo("PARKING");
        assertThat(payment7.path("feeTypeLabel").asText()).isEqualTo("停车费");
        assertThat(payment7.path("period").asText()).isEqualTo(CURRENT_PERIOD);
        assertThat(payment7.path("amount").decimalValue()).isEqualByComparingTo("150.00");
        assertThat(payment7.path("payMethod").asText()).isEqualTo("WECHAT");
        assertThat(payment7.path("payMethodLabel").asText()).isEqualTo("微信支付");
        assertThat(payment7.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(payment7.path("paidAt").asText()).isNotBlank();
        assertThat(payment7.path("remark").asText()).isEqualTo("演示种子缴费记录");
        assertThat(payment7.path("createdAt").asText()).isNotBlank();

        // 分页
        JsonNode page2 = dataOf(getAs("staff1", "/api/payments", 200, "page", "2", "size", "4"));
        assertThat(page2.path("list").size()).isEqualTo(4);
        assertThat(page2.path("total").asLong()).isEqualTo(9L);
        assertThat(page2.path("pages").asInt()).isEqualTo(3);
        JsonNode page3 = dataOf(getAs("staff1", "/api/payments", 200, "page", "3", "size", "4"));
        assertThat(page3.path("list").size()).isEqualTo(1);

        // 非法过滤参数
        assertThat(messageOf(getAs("staff1", "/api/payments", 400, "feeType", "WATER"))).contains("收费类型");
        assertThat(messageOf(getAs("staff1", "/api/payments", 400, "period", "2026-13"))).contains("账期");
        getAs(null, "/api/payments", 401);
    }

    /**
     * 并发缴费：两个线程同时缴同一账单，条件 UPDATE + uk_payments_bill 保证仅一次成功。
     * 该用例不走测试事务，使用独立提交事务，结束后清理自建账单/缴费/通知，避免污染其他测试。
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentPaymentOnlySucceedsOnce() throws Exception {
        String suffix = String.valueOf(System.nanoTime());
        String billNo = "BLCT" + suffix;
        String sourceKey = "CONCURRENT:" + suffix;
        jdbcTemplate.update("INSERT INTO bills (bill_no, community_id, owner_user_id, room_id, fee_type, period, "
                        + "amount, due_date, status, source_key, generated_at, created_at, updated_at) "
                        + "VALUES (?, 1, 5, 2, 'PROPERTY', ?, 313.60, "
                        + "LAST_DAY(STR_TO_DATE(CONCAT(?, '-01'), '%Y-%m-%d')), 'UNPAID', ?, NOW(), NOW(), NOW())",
                billNo, CURRENT_PERIOD, CURRENT_PERIOD, sourceKey);
        Long billId = jdbcTemplate.queryForObject(
                "SELECT id FROM bills WHERE source_key = ?", Long.class, sourceKey);
        assertThat(billId).isNotNull();

        int notifBefore = notificationCount(5L, "BILL", "缴费成功");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                final String payMethod = i == 0 ? "WECHAT" : "ALIPAY";
                futures.add(pool.submit(() -> {
                    LoginUser actor = LoginUser.builder()
                            .id(1L).username("admin").realName("系统管理员")
                            .roles(List.of("ADMIN", "STAFF")).build();
                    SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(actor, null,
                                    List.of(new SimpleGrantedAuthority("ROLE_ADMIN"),
                                            new SimpleGrantedAuthority("ROLE_STAFF"))));
                    try {
                        ready.countDown();
                        go.await(10, TimeUnit.SECONDS);
                        PayRequest request = new PayRequest();
                        request.setPayMethod(payMethod);
                        return (Object) billService.pay(billId, request);
                    } catch (Exception e) {
                        return (Object) e;
                    } finally {
                        SecurityContextHolder.clearContext();
                    }
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            int success = 0;
            int conflict = 0;
            for (Future<Object> future : futures) {
                Object outcome = future.get(30, TimeUnit.SECONDS);
                if (outcome instanceof PaymentVO) {
                    success++;
                } else if (outcome instanceof BusinessException be && be.getStatus() == 409) {
                    conflict++;
                } else {
                    fail("unexpected payment outcome: " + outcome);
                }
            }
            assertThat(success).isEqualTo(1);
            assertThat(conflict).isEqualTo(1);
            assertThat(count("SELECT COUNT(*) FROM payments WHERE bill_id = ?", billId)).isEqualTo(1);
            assertThat(billStatus(billId)).isEqualTo("PAID");
            assertThat(notificationCount(5L, "BILL", "缴费成功")).isEqualTo(notifBefore + 1);
        } finally {
            pool.shutdownNow();
            jdbcTemplate.update("DELETE FROM payments WHERE bill_id = ?", billId);
            jdbcTemplate.update("DELETE FROM notifications WHERE user_id = 5 AND biz_type = 'BILL' AND biz_id = ?",
                    billId);
            jdbcTemplate.update("DELETE FROM bills WHERE id = ?", billId);
        }
    }
}
