package com.community.property.repair;

import com.community.property.audit.service.AuditService;
import com.community.property.repair.config.RepairSlaProperties;
import com.community.property.repair.dto.RepairSlaScanResult;
import com.community.property.repair.scheduler.RepairSlaScheduler;
import com.community.property.repair.service.RepairService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 报修 SLA：超时提醒、超时升级、幂等、系统审计与手动扫描/升级接口。
 */
@Transactional
class RepairSlaIntegrationTest extends RepairIntegrationTestBase {

    @Autowired
    private RepairService repairService;

    @Autowired
    private AuditService auditService;

    @Autowired
    private RepairSlaProperties slaProperties;

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void scanOnSeedDataRemindsAndEscalatesOverduePendingOrderOnce() throws Exception {
        // 种子 #2：PENDING，accept_deadline 已过 3 小时（> escalateAfter 60 分钟）→ 首次扫描同时提醒并升级
        RepairSlaScanResult first = repairService.scanSlaTimeouts();
        assertThat(first.getReminded()).isEqualTo(1);
        assertThat(first.getEscalated()).isEqualTo(1);
        assertThat(first.getScannedAt()).isNotNull();

        JsonNode detail = getOk("/api/repairs/2", bearer("admin"));
        assertThat(detail.path("status").asText()).isEqualTo("PENDING");
        assertThat(detail.path("reminderCount").asInt()).isEqualTo(1);
        assertThat(detail.path("escalated").asBoolean()).isTrue();
        assertThat(detail.path("escalationLevel").asInt()).isEqualTo(1);
        assertThat(detail.path("escalatedAt").asText()).isNotBlank();
        assertThat(detail.path("overdue").asBoolean()).isTrue();
        assertThat(eventTypes(detail)).containsExactly("SUBMITTED", "REMINDER", "ESCALATED");

        JsonNode reminderEvent = detail.path("events").get(1);
        assertThat(reminderEvent.path("operatorId").isNull()).isTrue();
        assertThat(reminderEvent.path("operatorName").asText()).isEqualTo("系统");
        assertThat(reminderEvent.path("operatorRole").asText()).isEqualTo("SYSTEM");
        assertThat(reminderEvent.path("description").asText()).contains("受理时限");
        assertThat(reminderEvent.path("createdAt").asText()).isNotBlank();

        JsonNode escalatedEvent = detail.path("events").get(2);
        assertThat(escalatedEvent.path("operatorId").isNull()).isTrue();
        assertThat(escalatedEvent.path("operatorName").asText()).isEqualTo("系统");
        assertThat(escalatedEvent.path("description").asText()).contains("自动升级");

        // 只有 #2 被提醒/升级
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM repair_orders WHERE reminder_count = 1", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM repair_orders WHERE escalated = 1", Integer.class)).isEqualTo(1);
        assertThat(getOk("/api/repairs/3", bearer("admin")).path("reminderCount").asInt()).isZero();
        assertThat(getOk("/api/repairs/6", bearer("admin")).path("escalated").asBoolean()).isFalse();

        // 提醒通知 STAFF+ADMIN（本小区 admin=1, staff1=2）；升级通知 STAFF+ADMIN 与业主（owner2=5）
        assertThat(notificationRecipients(2L, "报修工单超时提醒")).containsExactly(1L, 2L);
        assertThat(notificationRecipients(2L, "报修工单超时升级督办")).containsExactly(1L, 2L);
        assertThat(notificationRecipients(2L, "报修工单已升级督办")).containsExactly(5L);
        List<Map<String, Object>> notifications = notificationsOfRepair(2L);
        assertThat(notifications).anyMatch(n -> "报修工单超时提醒".equals(n.get("title"))
                && "REPAIR".equals(n.get("type"))
                && "REPAIR".equals(n.get("biz_type"))
                && "/pages/repairs/detail?id=2".equals(n.get("link")));

        // 扫描 service 自身不写审计（调度器/手动端点负责审计）
        assertThat(auditRows("报修SLA超时扫描")).isEmpty();

        String escalatedAt = detail.path("escalatedAt").asText();
        RepairSlaScanResult second = repairService.scanSlaTimeouts();
        assertThat(second.getReminded()).isZero();
        assertThat(second.getEscalated()).isZero();

        JsonNode after = getOk("/api/repairs/2", bearer("admin"));
        assertThat(after.path("reminderCount").asInt()).isEqualTo(1);
        assertThat(after.path("escalationLevel").asInt()).isEqualTo(1);
        assertThat(after.path("escalatedAt").asText()).isEqualTo(escalatedAt);
        assertThat(eventTypes(after)).containsExactly("SUBMITTED", "REMINDER", "ESCALATED");
        assertThat(notificationCount(2L, "报修工单超时提醒")).isEqualTo(2);
        assertThat(notificationCount(2L, "报修工单超时升级督办")).isEqualTo(2);
        assertThat(notificationCount(2L, "报修工单已升级督办")).isEqualTo(1);
    }

    @Test
    void reminderThenEscalationAreIdempotentAndThresholdsAreRespected() throws Exception {
        neutralizeSeedDeadlines();
        long id = submitPending("owner1", 1, "SLA 提醒升级幂等测试").path("id").asLong();

        // 超时 30 分钟：只提醒，不升级（未超过 escalateAfter=60 分钟）
        setAcceptDeadline(id, -30);
        RepairSlaScanResult first = repairService.scanSlaTimeouts();
        assertThat(first.getReminded()).isEqualTo(1);
        assertThat(first.getEscalated()).isZero();

        JsonNode afterReminder = getOk("/api/repairs/" + id, bearer("owner1"));
        assertThat(afterReminder.path("reminderCount").asInt()).isEqualTo(1);
        assertThat(afterReminder.path("escalated").asBoolean()).isFalse();
        assertThat(afterReminder.path("escalationLevel").asInt()).isZero();
        assertThat(afterReminder.path("escalatedAt").isNull()).isTrue();
        assertThat(afterReminder.path("overdue").asBoolean()).isTrue();
        assertThat(eventTypes(afterReminder)).containsExactly("SUBMITTED", "REMINDER");
        JsonNode reminderEvent = afterReminder.path("events").get(1);
        assertThat(reminderEvent.path("operatorName").asText()).isEqualTo("系统");
        assertThat(reminderEvent.path("operatorRole").asText()).isEqualTo("SYSTEM");
        assertThat(reminderEvent.path("operatorId").isNull()).isTrue();

        assertThat(notificationRecipients(id, "报修工单超时提醒")).containsExactly(1L, 2L);
        assertThat(notificationsOfRepair(id).size()).isEqualTo(4); // 提交 2 + 提醒 2

        // 重复扫描：不重复提醒
        RepairSlaScanResult second = repairService.scanSlaTimeouts();
        assertThat(second.getReminded()).isZero();
        assertThat(second.getEscalated()).isZero();
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("reminderCount").asInt()).isEqualTo(1);
        assertThat(eventTypes(getOk("/api/repairs/" + id, bearer("owner1"))))
                .containsExactly("SUBMITTED", "REMINDER");
        assertThat(notificationCount(id, "报修工单超时提醒")).isEqualTo(2);
        assertThat(notificationsOfRepair(id).size()).isEqualTo(4);

        // 超时 120 分钟：超过 escalateAfter 60 分钟 → 升级（提醒仍只有一次）
        setAcceptDeadline(id, -120);
        RepairSlaScanResult third = repairService.scanSlaTimeouts();
        assertThat(third.getReminded()).isZero();
        assertThat(third.getEscalated()).isEqualTo(1);

        JsonNode afterEscalation = getOk("/api/repairs/" + id, bearer("owner1"));
        assertThat(afterEscalation.path("reminderCount").asInt()).isEqualTo(1);
        assertThat(afterEscalation.path("escalated").asBoolean()).isTrue();
        assertThat(afterEscalation.path("escalationLevel").asInt()).isEqualTo(1);
        assertThat(afterEscalation.path("escalatedAt").asText()).isNotBlank();
        assertThat(afterEscalation.path("overdue").asBoolean()).isTrue();
        assertThat(eventTypes(afterEscalation)).containsExactly("SUBMITTED", "REMINDER", "ESCALATED");
        assertThat(afterEscalation.path("events").get(2).path("description").asText()).contains("自动升级");

        assertThat(notificationRecipients(id, "报修工单超时升级督办")).containsExactly(1L, 2L);
        assertThat(notificationRecipients(id, "报修工单已升级督办")).containsExactly(4L);
        assertThat(notificationsOfRepair(id).size()).isEqualTo(7); // 4 + 2 升级督办 + 1 业主

        // 再次扫描：不重复升级、不重复通知
        String escalatedAt = afterEscalation.path("escalatedAt").asText();
        RepairSlaScanResult fourth = repairService.scanSlaTimeouts();
        assertThat(fourth.getReminded()).isZero();
        assertThat(fourth.getEscalated()).isZero();

        JsonNode finalState = getOk("/api/repairs/" + id, bearer("owner1"));
        assertThat(finalState.path("reminderCount").asInt()).isEqualTo(1);
        assertThat(finalState.path("escalationLevel").asInt()).isEqualTo(1);
        assertThat(finalState.path("escalatedAt").asText()).isEqualTo(escalatedAt);
        assertThat(eventTypes(finalState)).containsExactly("SUBMITTED", "REMINDER", "ESCALATED");
        assertThat(notificationsOfRepair(id).size()).isEqualTo(7);
        assertThat(notificationCount(id, "报修工单已升级督办")).isEqualTo(1);
        assertThat(notificationCount(id, "报修工单超时提醒")).isEqualTo(2);

        // 仅此工单被提醒/升级（种子活跃工单截止时间已推后）
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM repair_orders WHERE reminder_count = 1", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM repair_orders WHERE escalated = 1", Integer.class)).isEqualTo(1);
    }

    @Test
    void processDeadlineOverdueTriggersReminderAndEscalation() throws Exception {
        neutralizeSeedDeadlines();
        long id = submitPending("owner1", 1, "处理时限超时测试").path("id").asLong();
        postOk("/api/repairs/" + id + "/accept", bearer("staff1"), Map.of());

        // ASSIGNED 状态按 process_deadline 判定：超时 30 分钟 → 仅提醒
        setProcessDeadline(id, -30);
        RepairSlaScanResult first = repairService.scanSlaTimeouts();
        assertThat(first.getReminded()).isEqualTo(1);
        assertThat(first.getEscalated()).isZero();

        JsonNode afterReminder = getOk("/api/repairs/" + id, bearer("owner1"));
        assertThat(afterReminder.path("reminderCount").asInt()).isEqualTo(1);
        assertThat(afterReminder.path("escalated").asBoolean()).isFalse();
        assertThat(afterReminder.path("overdue").asBoolean()).isTrue();
        assertThat(eventTypes(afterReminder)).containsExactly("SUBMITTED", "ACCEPTED", "REMINDER");
        assertThat(afterReminder.path("events").get(2).path("description").asText()).contains("维修处理时限");
        assertThat(notificationRecipients(id, "报修工单超时提醒")).containsExactly(1L, 2L);

        // 超过 escalateAfter → 自动升级
        setProcessDeadline(id, -120);
        RepairSlaScanResult second = repairService.scanSlaTimeouts();
        assertThat(second.getReminded()).isZero();
        assertThat(second.getEscalated()).isEqualTo(1);

        JsonNode afterEscalation = getOk("/api/repairs/" + id, bearer("owner1"));
        assertThat(afterEscalation.path("reminderCount").asInt()).isEqualTo(1);
        assertThat(afterEscalation.path("escalated").asBoolean()).isTrue();
        assertThat(afterEscalation.path("escalationLevel").asInt()).isEqualTo(1);
        assertThat(eventTypes(afterEscalation))
                .containsExactly("SUBMITTED", "ACCEPTED", "REMINDER", "ESCALATED");
        assertThat(afterEscalation.path("events").get(3).path("description").asText()).contains("未完成处理");
        assertThat(notificationRecipients(id, "报修工单超时升级督办")).containsExactly(1L, 2L);
        assertThat(notificationRecipients(id, "报修工单已升级督办")).containsExactly(4L);

        // 再次扫描保持幂等
        RepairSlaScanResult third = repairService.scanSlaTimeouts();
        assertThat(third.getReminded()).isZero();
        assertThat(third.getEscalated()).isZero();
        assertThat(eventTypes(getOk("/api/repairs/" + id, bearer("owner1"))))
                .containsExactly("SUBMITTED", "ACCEPTED", "REMINDER", "ESCALATED");
    }

    @Test
    void schedulerWritesSystemAuditOnlyWhenScanChangesSomething() throws Exception {
        neutralizeSeedDeadlines();
        assertThat(auditRows("报修SLA超时扫描")).isEmpty();

        RepairSlaScheduler scheduler = new RepairSlaScheduler(repairService, auditService);

        // 无超时工单：不写系统审计
        scheduler.scanSlaTimeouts();
        assertThat(auditRows("报修SLA超时扫描")).isEmpty();

        long id = submitPending("owner1", 1, "调度器审计测试").path("id").asLong();
        setAcceptDeadline(id, -10);
        scheduler.scanSlaTimeouts();

        List<Map<String, Object>> rows = auditRows("报修SLA超时扫描");
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row.get("username")).isEqualTo("system");
        assertThat(row.get("user_id")).isNull();
        assertThat(row.get("user_name")).isEqualTo("系统任务");
        assertThat(row.get("user_role")).isEqualTo("SYSTEM");
        assertThat(row.get("resource_type")).isEqualTo("报修工单");
        assertThat(row.get("resource_id")).isNull();
        assertThat(row.get("result")).isEqualTo("SUCCESS");
        assertThat(String.valueOf(row.get("summary"))).contains("提醒 1").contains("升级 0");
        assertThat(String.valueOf(row.get("detail"))).contains("\"reminded\":1").contains("\"escalated\":0");

        // 无变化再次执行：不写审计
        scheduler.scanSlaTimeouts();
        assertThat(auditRows("报修SLA超时扫描")).hasSize(1);

        // 超时超过 escalateAfter → 升级，再写一条审计
        setAcceptDeadline(id, -120);
        scheduler.scanSlaTimeouts();
        rows = auditRows("报修SLA超时扫描");
        assertThat(rows).hasSize(2);
        assertThat(String.valueOf(rows.get(1).get("summary"))).contains("提醒 0").contains("升级 1");
        assertThat(String.valueOf(rows.get(1).get("detail"))).contains("\"reminded\":0").contains("\"escalated\":1");

        // 再次执行无变化：不新增
        scheduler.scanSlaTimeouts();
        assertThat(auditRows("报修SLA超时扫描")).hasSize(2);
        assertThat(notificationCount(id, "报修工单超时提醒")).isEqualTo(2);
        assertThat(notificationCount(id, "报修工单超时升级督办")).isEqualTo(2);
    }

    @Test
    void manualScanEndpointIsAuditedByAspectWithoutSystemRecord() throws Exception {
        neutralizeSeedDeadlines();
        long id = submitPending("owner1", 1, "手动扫描审计测试").path("id").asLong();
        setAcceptDeadline(id, -10);

        JsonNode result = postOk("/api/admin/repairs/sla-scan", bearer("admin"), null);
        assertThat(result.path("reminded").asInt()).isEqualTo(1);
        assertThat(result.path("escalated").asInt()).isZero();
        assertThat(result.path("scannedAt").asText()).isNotBlank();

        // 手动端点动作名为「执行报修SLA超时扫描」，与调度器的系统审计「报修SLA超时扫描」区分
        assertThat(auditRows("报修SLA超时扫描")).isEmpty();
        List<Map<String, Object>> rows = auditRows("执行报修SLA超时扫描");
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row.get("username")).isEqualTo("admin");
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(1L);
        assertThat(row.get("user_name")).isEqualTo("系统管理员");
        assertThat(row.get("user_role")).isEqualTo("ADMIN,STAFF");
        assertThat(row.get("resource_type")).isEqualTo("报修工单");
        assertThat(row.get("method")).isEqualTo("POST");
        assertThat(row.get("path")).isEqualTo("/api/admin/repairs/sla-scan");
        assertThat(row.get("result")).isEqualTo("SUCCESS");
        // 手动端点只由 @Audit 记录，不重复写系统审计
        assertThat(rows.stream().noneMatch(r -> "system".equals(r.get("username")))).isTrue();

        // 第二次手动扫描：无新变化，不重复提醒；@Audit 每次调用各记一条
        JsonNode second = postOk("/api/admin/repairs/sla-scan", bearer("admin"), null);
        assertThat(second.path("reminded").asInt()).isZero();
        assertThat(second.path("escalated").asInt()).isZero();

        List<Map<String, Object>> rowsAfter = auditRows("执行报修SLA超时扫描");
        assertThat(rowsAfter).hasSize(2);
        assertThat(rowsAfter.stream().noneMatch(r -> "system".equals(r.get("username")))).isTrue();
        assertThat(auditRows("报修SLA超时扫描")).isEmpty();
        assertThat(notificationCount(id, "报修工单超时提醒")).isEqualTo(2);
        assertThat(getOk("/api/repairs/" + id, bearer("admin")).path("reminderCount").asInt()).isEqualTo(1);
    }

    @Test
    void manualEscalateSetsFieldsNotifiesAndRejectsRepeatOrInactiveOrders() throws Exception {
        neutralizeSeedDeadlines();
        long id = submitPending("owner1", 1, "手动升级测试").path("id").asLong();

        JsonNode escalated = postOk("/api/admin/repairs/" + id + "/escalate", bearer("admin"),
                Map.of("reason", "业主多次催办，要求优先处理"));
        assertThat(escalated.path("status").asText()).isEqualTo("PENDING");
        assertThat(escalated.path("escalated").asBoolean()).isTrue();
        assertThat(escalated.path("escalationLevel").asInt()).isEqualTo(1);
        assertThat(escalated.path("escalatedAt").asText()).isNotBlank();
        assertThat(eventTypes(escalated)).containsExactly("SUBMITTED", "ESCALATED");
        JsonNode event = escalated.path("events").get(1);
        assertThat(event.path("operatorId").asLong()).isEqualTo(1L);
        assertThat(event.path("operatorName").asText()).isEqualTo("系统管理员");
        assertThat(event.path("operatorRole").asText()).isEqualTo("ADMIN");
        assertThat(event.path("description").asText()).contains("业主多次催办");

        // 通知 STAFF+ADMIN 与业主（admin=1, staff1=2, owner1=4）
        assertThat(notificationRecipients(id, "报修工单已升级督办")).containsExactly(1L, 2L, 4L);
        assertThat(notificationCount(id, "报修工单已升级督办")).isEqualTo(3);
        assertThat(auditSuccessCount("升级报修工单", id)).isEqualTo(1);

        // 重复升级 → 409，不改变升级字段/事件/通知
        String escalatedAt = escalated.path("escalatedAt").asText();
        postError("/api/admin/repairs/" + id + "/escalate", bearer("admin"), Map.of("reason", "重复升级"), 409);
        JsonNode afterRepeat = getOk("/api/repairs/" + id, bearer("admin"));
        assertThat(afterRepeat.path("escalated").asBoolean()).isTrue();
        assertThat(afterRepeat.path("escalationLevel").asInt()).isEqualTo(1);
        assertThat(afterRepeat.path("escalatedAt").asText()).isEqualTo(escalatedAt);
        assertThat(eventTypes(afterRepeat)).containsExactly("SUBMITTED", "ESCALATED");
        assertThat(notificationCount(id, "报修工单已升级督办")).isEqualTo(3);
        assertThat(auditSuccessCount("升级报修工单", id)).isEqualTo(1);

        // 非活跃状态不可升级：PENDING_CONFIRM #4 / EVALUATED #1 / CONFIRMED #7
        postError("/api/admin/repairs/4/escalate", bearer("admin"), null, 409);
        postError("/api/admin/repairs/1/escalate", bearer("admin"), null, 409);
        postError("/api/admin/repairs/7/escalate", bearer("admin"), null, 409);
        assertThat(getOk("/api/repairs/4", bearer("admin")).path("escalated").asBoolean()).isFalse();

        // 失败操作同样由 @Audit 记为 FAILURE；成功记录仅一条
        List<Map<String, Object>> rows = auditRows("升级报修工单");
        assertThat(rows.stream().filter(r -> "FAILURE".equals(r.get("result"))).count()).isGreaterThanOrEqualTo(3);
        assertThat(rows.stream().filter(r -> "SUCCESS".equals(r.get("result"))).count()).isEqualTo(1);
    }

    @Test
    void schedulerAndPropertiesMatchConfiguredContract() throws Exception {
        // 测试 profile 下 app.scheduling.enabled=false，不创建调度器 Bean
        assertThat(applicationContext.getBeanNamesForType(RepairSlaScheduler.class)).isEmpty();

        assertThat(slaProperties.getAcceptSlaMinutes()).isEqualTo(120L);
        assertThat(slaProperties.getHandleSlaMinutes()).isEqualTo(720L);
        assertThat(slaProperties.getEscalateAfterMinutes()).isEqualTo(60L);
        assertThat(slaProperties.getScanFixedDelayMs()).isEqualTo(60000L);
        assertThat(slaProperties.getScanInitialDelayMs()).isEqualTo(15000L);

        Method method = RepairSlaScheduler.class.getMethod("scanSlaTimeouts");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.fixedDelayString()).isEqualTo("${app.repair.scan-fixed-delay-ms:60000}");
        assertThat(scheduled.initialDelayString()).isEqualTo("${app.repair.scan-initial-delay-ms:15000}");

        ConditionalOnProperty conditional = RepairSlaScheduler.class.getAnnotation(ConditionalOnProperty.class);
        assertThat(conditional).isNotNull();
        assertThat(conditional.name()).containsExactly("app.scheduling.enabled");
        assertThat(conditional.havingValue()).isEqualTo("true");
        assertThat(conditional.matchIfMissing()).isTrue();
    }
}
