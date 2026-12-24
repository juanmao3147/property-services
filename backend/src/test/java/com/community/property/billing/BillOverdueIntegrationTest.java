package com.community.property.billing;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 逾期标记：仅 due_date &lt; 今日的 UNPAID 置 OVERDUE、重复执行 affected=0 不重复通知、
 * 按业主聚合 BILL 逾期提醒、审计、权限。
 */
@Transactional
class BillOverdueIntegrationTest extends BillingTestSupport {

    @Test
    void markOverdueIsIdempotentOnSeedDataAndAudited() throws Exception {
        assertThat(count("SELECT COUNT(*) FROM bills WHERE status = 'OVERDUE'")).isEqualTo(3);
        int unreadBefore = notificationCountByTitle("费用逾期提醒");
        int auditBefore = auditCount("标记逾期账单", "费用账单");

        JsonNode first = dataOf(postAs("staff1", "/api/bills/mark-overdue", null, 200));
        assertThat(first.path("affected").asInt()).isZero();

        // 种子中已有 3 张 OVERDUE 不会被重复处理；逾期提醒不重复发送
        assertThat(count("SELECT COUNT(*) FROM bills WHERE status = 'OVERDUE'")).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE status = 'UNPAID'")).isEqualTo(8);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE status = 'PAID'")).isEqualTo(9);
        assertThat(notificationCountByTitle("费用逾期提醒")).isEqualTo(unreadBefore);

        // 审计：标记逾期账单（@Audit 手动接口，每次调用一条）
        assertThat(auditCount("标记逾期账单", "费用账单")).isEqualTo(auditBefore + 1);
        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT method, path, username, result FROM audit_logs WHERE action = '标记逾期账单' ORDER BY id DESC LIMIT 1");
        assertThat(audit.get("method")).isEqualTo("POST");
        assertThat(audit.get("path")).isEqualTo("/api/bills/mark-overdue");
        assertThat(audit.get("username")).isEqualTo("staff1");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");

        // 重复执行 affected=0，不重复通知
        JsonNode second = dataOf(postAs("admin", "/api/bills/mark-overdue", null, 200));
        assertThat(second.path("affected").asInt()).isZero();
        assertThat(notificationCountByTitle("费用逾期提醒")).isEqualTo(unreadBefore);
        assertThat(auditCount("标记逾期账单", "费用账单")).isEqualTo(auditBefore + 2);

        // 权限：OWNER 403、未登录 401
        postAs("owner1", "/api/bills/mark-overdue", null, 403);
        postAs(null, "/api/bills/mark-overdue", null, 401);
        assertThat(auditCount("标记逾期账单", "费用账单")).isEqualTo(auditBefore + 2);
    }

    @Test
    void markOverdueMarksPastDueUnpaidBillsAndNotifiesAggregated() throws Exception {
        // 构造逾期数据：3/4/6/17 到期日为昨天；5 到期日为今天（边界，不应标记）；7 已缴清（即使到期日过去也不处理）
        jdbcTemplate.update("UPDATE bills SET due_date = DATE_SUB(CURDATE(), INTERVAL 1 DAY) WHERE id IN (3, 4, 6, 17)");
        jdbcTemplate.update("UPDATE bills SET due_date = CURDATE() WHERE id = 5");
        jdbcTemplate.update("UPDATE bills SET due_date = DATE_SUB(CURDATE(), INTERVAL 1 DAY) WHERE id = 7");

        int overdueNotifBefore = notificationCountByTitle("费用逾期提醒");
        int owner1NotifBefore = notificationCount(4L, "BILL", "费用逾期提醒");
        int owner2NotifBefore = notificationCount(5L, "BILL", "费用逾期提醒");
        int auditBefore = auditCount("标记逾期账单", "费用账单");
        assertThat(owner1NotifBefore).isZero();
        assertThat(owner2NotifBefore).isEqualTo(1); // 种子逾期提醒

        JsonNode result = dataOf(postAs("staff1", "/api/bills/mark-overdue", null, 200));
        assertThat(result.path("affected").asInt()).isEqualTo(4);

        // 状态迁移正确
        for (long id : new long[]{3L, 4L, 6L, 17L}) {
            assertThat(billStatus(id)).as("bill %s", id).isEqualTo("OVERDUE");
        }
        assertThat(billStatus(5L)).isEqualTo("UNPAID"); // due_date = 今天，不标记
        assertThat(billStatus(7L)).isEqualTo("PAID"); // 已缴清不处理
        assertThat(billStatus(11L)).isEqualTo("OVERDUE"); // 原已逾期不变
        assertThat(count("SELECT COUNT(*) FROM bills WHERE status = 'OVERDUE'")).isEqualTo(7);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE status = 'UNPAID'")).isEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM bills WHERE paid_at IS NOT NULL")).isEqualTo(9);
        // 逾期标记不写 paid_at
        assertThat(count("SELECT COUNT(*) FROM bills WHERE id IN (3,4,6,17) AND paid_at IS NULL")).isEqualTo(4);

        // 通知：每个受影响业主一条聚合提醒（owner1 1 张 358.40；owner2 3 张 732.40）
        assertThat(owner1NotifBefore).isZero();
        assertThat(notificationCount(4L, "BILL", "费用逾期提醒")).isEqualTo(1);
        assertThat(notificationCount(5L, "BILL", "费用逾期提醒")).isEqualTo(2); // 1 seed + 1 new
        assertThat(notificationCountByTitle("费用逾期提醒")).isEqualTo(overdueNotifBefore + 2);

        Map<String, Object> owner1Notif = latestOverdueNotification(4L);
        assertThat(owner1Notif.get("type")).isEqualTo("BILL");
        assertThat(owner1Notif.get("biz_type")).isEqualTo("BILL");
        assertThat(((Number) owner1Notif.get("biz_id")).longValue()).isZero();
        assertThat(owner1Notif.get("link")).isEqualTo("/pages/bills/list");
        assertThat((String) owner1Notif.get("content")).contains("1 张").contains("358.40");

        Map<String, Object> owner2Notif = latestOverdueNotification(5L);
        assertThat((String) owner2Notif.get("content")).contains("3 张").contains("732.40");
        assertThat(owner2Notif.get("link")).isEqualTo("/pages/bills/list");

        // 未受影响业主不收到提醒
        assertThat(notificationCount(6L, "BILL", "费用逾期提醒")).isZero();

        // 审计
        assertThat(auditCount("标记逾期账单", "费用账单")).isEqualTo(auditBefore + 1);
        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT path, username, result FROM audit_logs WHERE action = '标记逾期账单' ORDER BY id DESC LIMIT 1");
        assertThat(audit.get("path")).isEqualTo("/api/bills/mark-overdue");
        assertThat(audit.get("username")).isEqualTo("staff1");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");

        // 重复执行：affected=0，不再通知、不再改状态
        JsonNode again = dataOf(postAs("staff1", "/api/bills/mark-overdue", null, 200));
        assertThat(again.path("affected").asInt()).isZero();
        assertThat(notificationCountByTitle("费用逾期提醒")).isEqualTo(overdueNotifBefore + 2);
        assertThat(notificationCount(4L, "BILL", "费用逾期提醒")).isEqualTo(1);
        assertThat(notificationCount(5L, "BILL", "费用逾期提醒")).isEqualTo(2);
        assertThat(billStatus(5L)).isEqualTo("UNPAID");
        assertThat(auditCount("标记逾期账单", "费用账单")).isEqualTo(auditBefore + 2);
    }

    @Test
    void markOverdueRequiresStaffOrAdmin() throws Exception {
        int auditBefore = auditCount("标记逾期账单", "费用账单");
        // 用业务写操作确认 OWNER 未造成任何数据变更
        MvcResult forbidden = postAs("owner1", "/api/bills/mark-overdue", null, 403);
        assertThat(messageOf(forbidden)).contains("无权限");
        assertThat(count("SELECT COUNT(*) FROM bills WHERE status = 'OVERDUE'")).isEqualTo(3);
        assertThat(auditCount("标记逾期账单", "费用账单")).isEqualTo(auditBefore);
        postAs("owner2", "/api/bills/mark-overdue", null, 403);
        postAs("staff2", "/api/bills/mark-overdue", null, 200);
        postAs("admin", "/api/bills/mark-overdue", null, 200);
    }

    private Map<String, Object> latestOverdueNotification(long userId) {
        return jdbcTemplate.queryForMap(
                "SELECT type, biz_type, biz_id, link, content FROM notifications "
                        + "WHERE user_id = ? AND title = '费用逾期提醒' ORDER BY id DESC LIMIT 1", userId);
    }
}
