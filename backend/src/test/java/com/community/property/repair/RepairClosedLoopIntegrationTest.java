package com.community.property.repair;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 报修闭环主流程：提交→接单→开始→完工→确认→评价，以及退回重办全流程。
 */
@Transactional
class RepairClosedLoopIntegrationTest extends RepairIntegrationTestBase {

    @Test
    void fullClosedLoopFromSubmitToEvaluation() throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("roomId", 1);
        payload.put("category", "水电维修");
        payload.put("title", "厨房水龙头漏水-闭环测试");
        payload.put("description", "厨房水槽下方持续滴水，请尽快上门处理。");
        payload.put("contactName", "陈晨");
        payload.put("contactPhone", "13800000011");
        payload.put("urgency", "URGENT");
        payload.put("images", List.of("https://img.example.com/repair-1.jpg", "https://img.example.com/repair-2.jpg"));

        JsonNode submitted = postOk("/api/repairs", bearer("owner1"), payload);
        long id = submitted.path("id").asLong();
        String orderNo = submitted.path("orderNo").asText();

        // 提交结果与 VO 字段
        assertThat(id).isGreaterThanOrEqualTo(10L);
        assertThat(orderNo).matches("RP\\d{8}-\\d{4}");
        assertThat(submitted.path("status").asText()).isEqualTo("PENDING");
        assertThat(submitted.path("statusLabel").asText()).isEqualTo("待受理");
        assertThat(submitted.path("urgency").asText()).isEqualTo("URGENT");
        assertThat(submitted.path("urgencyLabel").asText()).isEqualTo("紧急");
        assertThat(submitted.path("communityId").asLong()).isEqualTo(1L);
        assertThat(submitted.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(submitted.path("buildingId").asLong()).isEqualTo(1L);
        assertThat(submitted.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(submitted.path("roomId").asLong()).isEqualTo(1L);
        assertThat(submitted.path("roomNo").asText()).isEqualTo("1-101");
        assertThat(submitted.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(submitted.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(submitted.path("ownerPhone").asText()).isEqualTo("13800000011");
        assertThat(submitted.path("contactName").asText()).isEqualTo("陈晨");
        assertThat(submitted.path("contactPhone").asText()).isEqualTo("13800000011");
        assertThat(submitted.path("images").size()).isEqualTo(2);
        assertThat(submitted.path("images").get(0).asText()).isEqualTo("https://img.example.com/repair-1.jpg");
        assertThat(submitted.path("completeImages").size()).isZero();
        assertThat(submitted.path("reworkCount").asInt()).isZero();
        assertThat(submitted.path("reminderCount").asInt()).isZero();
        assertThat(submitted.path("escalated").asBoolean()).isFalse();
        assertThat(submitted.path("escalationLevel").asInt()).isZero();
        assertThat(submitted.path("overdue").asBoolean()).isFalse();
        assertThat(submitted.path("acceptDeadline").asText()).isNotBlank();
        assertThat(submitted.path("createdAt").asText()).isNotBlank();
        assertThat(eventTypes(submitted)).containsExactly("SUBMITTED");
        JsonNode submittedEvent = submitted.path("events").get(0);
        assertThat(submittedEvent.path("operatorId").asLong()).isEqualTo(4L);
        assertThat(submittedEvent.path("operatorName").asText()).isEqualTo("陈晨");
        assertThat(submittedEvent.path("operatorRole").asText()).isEqualTo("OWNER");
        assertThat(submittedEvent.path("description").asText()).contains("提交报修");

        // 工单号唯一，受理截止时间约为 now + 120 分钟
        Integer orderNoCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM repair_orders WHERE order_no = ?", Integer.class, orderNo);
        assertThat(orderNoCount).isEqualTo(1);
        assertThat(readDeadline(id, "accept_deadline"))
                .isAfter(LocalDateTime.now().plusMinutes(110))
                .isBefore(LocalDateTime.now().plusMinutes(130));

        // 提交后通知本小区 STAFF + ADMIN（admin=1, staff1=2），不通知其他小区 staff2 与业主
        assertThat(notificationRecipients(id, "新的报修工单待受理")).containsExactlyInAnyOrder(1L, 2L);
        List<Map<String, Object>> submitNotifications = notificationsOfRepair(id);
        assertThat(submitNotifications).isNotEmpty();
        for (Map<String, Object> notification : submitNotifications) {
            assertThat(notification.get("type")).isEqualTo("REPAIR");
            assertThat(notification.get("biz_type")).isEqualTo("REPAIR");
            assertThat(String.valueOf(notification.get("link"))).isEqualTo("/pages/repairs/detail?id=" + id);
            assertThat(String.valueOf(notification.get("content"))).contains("厨房水龙头漏水-闭环测试");
        }

        // 详情（业主本人）含完整时间线
        JsonNode detail = getOk("/api/repairs/" + id, bearer("owner1"));
        assertThat(detail.path("events").size()).isEqualTo(1);
        assertThat(detail.path("description").asText()).isEqualTo(payload.get("description"));

        // 接单：可自定义 workerName
        JsonNode accepted = postOk("/api/repairs/" + id + "/accept", bearer("staff1"), Map.of("workerName", "王师傅"));
        assertThat(accepted.path("status").asText()).isEqualTo("ASSIGNED");
        assertThat(accepted.path("statusLabel").asText()).isEqualTo("已派工");
        assertThat(accepted.path("acceptorId").asLong()).isEqualTo(2L);
        assertThat(accepted.path("acceptorName").asText()).isEqualTo("张敏");
        assertThat(accepted.path("workerName").asText()).isEqualTo("王师傅");
        assertThat(accepted.path("assignedAt").asText()).isNotBlank();
        assertThat(accepted.path("acceptedAt").asText()).isNotBlank();
        assertThat(accepted.path("assignedAt").asText()).isEqualTo(accepted.path("acceptedAt").asText());
        assertThat(accepted.path("processDeadline").asText()).isNotBlank();
        assertThat(eventTypes(accepted)).containsExactly("SUBMITTED", "ACCEPTED");
        JsonNode acceptedEvent = accepted.path("events").get(1);
        assertThat(acceptedEvent.path("operatorRole").asText()).isEqualTo("STAFF");
        assertThat(acceptedEvent.path("description").asText()).contains("王师傅");
        assertThat(readDeadline(id, "process_deadline"))
                .isAfter(LocalDateTime.now().plusMinutes(700))
                .isBefore(LocalDateTime.now().plusMinutes(730));
        assertThat(notificationRecipients(id, "报修已受理")).containsExactly(4L);
        assertThat(notificationCount(id, "报修已受理")).isEqualTo(1);

        // 开始维修
        JsonNode started = postOk("/api/repairs/" + id + "/start", bearer("staff1"), null);
        assertThat(started.path("status").asText()).isEqualTo("PROCESSING");
        assertThat(started.path("statusLabel").asText()).isEqualTo("维修中");
        assertThat(started.path("startedAt").asText()).isNotBlank();
        assertThat(eventTypes(started)).containsExactly("SUBMITTED", "ACCEPTED", "STARTED");
        assertThat(notificationRecipients(id, "维修已开始")).containsExactly(4L);

        // 提交维修完成
        JsonNode completed = postOk("/api/repairs/" + id + "/complete", bearer("staff1"), Map.of(
                "repairResult", "已更换水龙头阀芯并重新缠绕生料带，试水 10 分钟无渗漏。",
                "completeImages", List.of("https://img.example.com/done-1.jpg", "https://img.example.com/done-2.jpg")));
        assertThat(completed.path("status").asText()).isEqualTo("PENDING_CONFIRM");
        assertThat(completed.path("statusLabel").asText()).isEqualTo("待业主确认");
        assertThat(completed.path("completedAt").asText()).isNotBlank();
        assertThat(completed.path("repairResult").asText()).contains("更换水龙头阀芯");
        assertThat(completed.path("completeImages").size()).isEqualTo(2);
        assertThat(completed.path("completeImages").get(1).asText()).isEqualTo("https://img.example.com/done-2.jpg");
        assertThat(completed.path("overdue").asBoolean()).isFalse();
        assertThat(eventTypes(completed))
                .containsExactly("SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED");
        assertThat(notificationRecipients(id, "报修已完成，请确认")).containsExactly(4L);

        // 业主确认
        JsonNode confirmed = postOk("/api/repairs/" + id + "/confirm", bearer("owner1"), null);
        assertThat(confirmed.path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(confirmed.path("statusLabel").asText()).isEqualTo("已确认");
        assertThat(confirmed.path("confirmedAt").asText()).isNotBlank();
        assertThat(confirmed.path("overdue").asBoolean()).isFalse();
        assertThat(eventTypes(confirmed))
                .containsExactly("SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED", "CONFIRMED");
        JsonNode confirmedEvent = confirmed.path("events").get(4);
        assertThat(confirmedEvent.path("operatorRole").asText()).isEqualTo("OWNER");
        assertThat(confirmedEvent.path("operatorName").asText()).isEqualTo("陈晨");
        assertThat(notificationRecipients(id, "业主已确认维修完成")).containsExactly(2L);

        // 服务评价，闭环完成
        JsonNode evaluated = postOk("/api/repairs/" + id + "/evaluate", bearer("owner1"),
                Map.of("score", 5, "comment", "响应迅速，维修专业。"));
        assertThat(evaluated.path("status").asText()).isEqualTo("EVALUATED");
        assertThat(evaluated.path("statusLabel").asText()).isEqualTo("已评价");
        assertThat(evaluated.path("evaluationScore").asInt()).isEqualTo(5);
        assertThat(evaluated.path("evaluationComment").asText()).isEqualTo("响应迅速，维修专业。");
        assertThat(evaluated.path("evaluatedAt").asText()).isNotBlank();
        assertThat(eventTypes(evaluated)).containsExactly(
                "SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED", "CONFIRMED", "EVALUATED");
        assertThat(evaluated.path("events").get(5).path("description").asText()).contains("5 星");
        assertThat(notificationRecipients(id, "业主已完成服务评价")).containsExactly(2L);
        assertThat(evaluated.path("overdue").asBoolean()).isFalse();
        assertThat(evaluated.path("acceptDeadline").asText()).isNotBlank();
        assertThat(evaluated.path("reminderCount").asInt()).isZero();
        assertThat(evaluated.path("escalated").asBoolean()).isFalse();

        // 每一步写操作均写入审计（action 与 resourceId 对应）
        assertThat(auditSuccessCount("提交报修工单", id)).isEqualTo(1);
        assertThat(auditSuccessCount("受理并派工报修", id)).isEqualTo(1);
        assertThat(auditSuccessCount("开始维修", id)).isEqualTo(1);
        assertThat(auditSuccessCount("提交维修完成", id)).isEqualTo(1);
        assertThat(auditSuccessCount("确认报修结果", id)).isEqualTo(1);
        assertThat(auditSuccessCount("提交服务评价", id)).isEqualTo(1);

        JsonNode auditPage = getOk("/api/admin/audit-logs", bearer("admin"),
                "action", "提交报修工单", "resourceType", RESOURCE_TYPE, "size", "100");
        boolean foundAudit = false;
        for (JsonNode row : auditPage.path("list")) {
            if (row.path("resourceId").asText().equals(String.valueOf(id))) {
                foundAudit = true;
                assertThat(row.path("result").asText()).isEqualTo("SUCCESS");
                assertThat(row.path("path").asText()).isEqualTo("/api/repairs");
                assertThat(row.path("method").asText()).isEqualTo("POST");
                assertThat(row.path("username").asText()).isEqualTo("owner1");
                assertThat(row.path("operatorName").asText()).isEqualTo("陈晨");
            }
        }
        assertThat(foundAudit).isTrue();
    }

    @Test
    void rejectThenReworkLoopCompletesAndKeepsPreviousResult() throws Exception {
        long id = submitPending("owner2", 2, "卫生间下水道反复堵塞-返工测试").path("id").asLong();
        JsonNode accepted = postOk("/api/repairs/" + id + "/accept", bearer("staff1"), Map.of());
        assertThat(accepted.path("workerName").asText()).isEqualTo("张敏");
        postOk("/api/repairs/" + id + "/start", bearer("staff1"), null);
        JsonNode completed = postOk("/api/repairs/" + id + "/complete", bearer("staff1"), Map.of(
                "repairResult", "首次疏通完成，排水恢复。",
                "completeImages", List.of("https://img.example.com/rework-first.jpg")));
        assertThat(completed.path("status").asText()).isEqualTo("PENDING_CONFIRM");

        // 业主退回：进入 REWORK，保留上次结果/图片，重置处理时限
        JsonNode rejected = postOk("/api/repairs/" + id + "/reject", bearer("owner2"),
                Map.of("reason", "使用一晚后又堵了，请重新检查管道。"));
        assertThat(rejected.path("status").asText()).isEqualTo("REWORK");
        assertThat(rejected.path("statusLabel").asText()).isEqualTo("重新处理中");
        assertThat(rejected.path("reworkCount").asInt()).isEqualTo(1);
        assertThat(rejected.path("reworkReason").asText()).isEqualTo("使用一晚后又堵了，请重新检查管道。");
        assertThat(rejected.path("repairResult").asText()).isEqualTo("首次疏通完成，排水恢复。");
        assertThat(rejected.path("completeImages").size()).isEqualTo(1);
        assertThat(rejected.path("completeImages").get(0).asText()).isEqualTo("https://img.example.com/rework-first.jpg");
        assertThat(rejected.path("completedAt").asText()).isNotBlank();
        assertThat(rejected.path("overdue").asBoolean()).isFalse();
        assertThat(eventTypes(rejected)).containsExactly(
                "SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED", "REJECTED");
        JsonNode rejectedEvent = rejected.path("events").get(4);
        assertThat(rejectedEvent.path("operatorRole").asText()).isEqualTo("OWNER");
        assertThat(rejectedEvent.path("operatorName").asText()).isEqualTo("林悦");
        assertThat(rejected.path("processDeadline").asText()).isNotBlank();
        assertThat(readDeadline(id, "process_deadline"))
                .isAfter(LocalDateTime.now().plusMinutes(700))
                .isBefore(LocalDateTime.now().plusMinutes(730));

        // 退回通知 STAFF+ADMIN 与受理人（受理人为本小区 STAFF，不重复单发）
        assertThat(notificationRecipients(id, "报修被退回，需重新处理")).containsExactlyInAnyOrder(1L, 2L);
        assertThat(notificationCount(id, "报修被退回，需重新处理")).isEqualTo(2);

        // 返工：REWORK → PROCESSING → PENDING_CONFIRM；start 来自 REWORK 时重置处理时限
        setProcessDeadline(id, -5);
        assertThat(getOk("/api/repairs/" + id, bearer("owner2")).path("overdue").asBoolean()).isTrue();
        JsonNode restarted = postOk("/api/repairs/" + id + "/start", bearer("staff1"), null);
        assertThat(restarted.path("status").asText()).isEqualTo("PROCESSING");
        assertThat(restarted.path("overdue").asBoolean()).isFalse();
        assertThat(eventTypes(restarted)).containsExactly(
                "SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED", "REJECTED", "STARTED");
        assertThat(restarted.path("events").get(5).path("description").asText()).contains("返工");
        assertThat(restarted.path("startedAt").asText()).isNotBlank();
        assertThat(readDeadline(id, "process_deadline"))
                .isAfter(LocalDateTime.now().plusMinutes(700))
                .isBefore(LocalDateTime.now().plusMinutes(730));
        assertThat(notificationRecipients(id, "返工维修已开始")).containsExactly(5L);

        JsonNode recompleted = postOk("/api/repairs/" + id + "/complete", bearer("staff1"), Map.of(
                "repairResult", "拆管清理并更换弯头，满水测试 30 分钟无渗漏。",
                "completeImages", List.of("https://img.example.com/rework-second.jpg")));
        assertThat(recompleted.path("status").asText()).isEqualTo("PENDING_CONFIRM");
        assertThat(recompleted.path("repairResult").asText()).contains("更换弯头");
        assertThat(recompleted.path("completeImages").get(0).asText())
                .isEqualTo("https://img.example.com/rework-second.jpg");
        assertThat(eventTypes(recompleted)).containsExactly(
                "SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED", "REJECTED", "STARTED", "COMPLETED");

        JsonNode confirmed = postOk("/api/repairs/" + id + "/confirm", bearer("owner2"), null);
        assertThat(confirmed.path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(confirmed.path("reworkCount").asInt()).isEqualTo(1);
        assertThat(confirmed.path("reworkReason").asText()).isEqualTo("使用一晚后又堵了，请重新检查管道。");

        JsonNode evaluated = postOk("/api/repairs/" + id + "/evaluate", bearer("owner2"),
                Map.of("score", 4, "comment", "返工后问题解决。"));
        assertThat(evaluated.path("status").asText()).isEqualTo("EVALUATED");
        assertThat(evaluated.path("evaluationScore").asInt()).isEqualTo(4);
        assertThat(evaluated.path("reworkCount").asInt()).isEqualTo(1);
        assertThat(eventTypes(evaluated)).containsExactly(
                "SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED", "REJECTED", "STARTED", "COMPLETED",
                "CONFIRMED", "EVALUATED");

        // 写操作审计：退回与返工后的节点同样记录
        assertThat(auditSuccessCount("业主申请重新处理", id)).isEqualTo(1);
        assertThat(auditSuccessCount("开始维修", id)).isEqualTo(2);
        assertThat(auditSuccessCount("提交维修完成", id)).isEqualTo(2);
        assertThat(auditSuccessCount("确认报修结果", id)).isEqualTo(1);
        assertThat(auditSuccessCount("提交服务评价", id)).isEqualTo(1);
    }

    @Test
    void rejectNotifiesCrossCommunityAcceptorSeparately() throws Exception {
        // staff2 属于翠湖雅苑，但 STAFF 可跨小区受理阳光花园的工单
        long id = submitPending("owner1", 1, "跨小区受理人通知测试").path("id").asLong();
        JsonNode accepted = postOk("/api/repairs/" + id + "/accept", bearer("staff2"),
                Map.of("workerName", "李强"));
        assertThat(accepted.path("acceptorId").asLong()).isEqualTo(3L);
        assertThat(accepted.path("acceptorName").asText()).isEqualTo("李强");
        postOk("/api/repairs/" + id + "/start", bearer("staff2"), null);
        postOk("/api/repairs/" + id + "/complete", bearer("staff2"), Map.of("repairResult", "已处理"));

        JsonNode rejected = postOk("/api/repairs/" + id + "/reject", bearer("owner1"), Map.of("reason", "仍有问题"));
        assertThat(rejected.path("status").asText()).isEqualTo("REWORK");

        // 本小区 STAFF+ADMIN 广播（admin=1, staff1=2）+ 跨小区受理人 staff2=3 单独补发，均不重复
        assertThat(notificationRecipients(id, "报修被退回，需重新处理")).containsExactlyInAnyOrder(1L, 2L, 3L);
        assertThat(notificationCount(id, "报修被退回，需重新处理")).isEqualTo(3);
    }
}
