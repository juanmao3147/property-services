package com.community.property.appeal;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 诉求督办：未办结各状态均可督办、重复督办累计、督办记录/事件/次数同事务、通知与审计、越权与已办结冲突。
 */
@Transactional
class AppealSupervisionIntegrationTest extends AppealTestSupport {

    @Test
    void superviseCanRepeatAcrossNonCompletedStatesAndAccumulates() throws Exception {
        JsonNode created = createAppeal("owner1", 1L);
        long id = created.path("id").asLong();
        assertThat(created.path("superviseCount").asInt()).isZero();
        assertThat(created.path("supervisions").size()).isZero();

        // 1. PENDING 状态督办（带原因）
        String reason = "请尽快处理，已影响居民日常出行。";
        JsonNode first = okData(postAction("owner1", id, "supervise", Map.of("reason", reason)));
        assertThat(first.path("status").asText()).isEqualTo("PENDING");
        assertThat(first.path("superviseCount").asInt()).isEqualTo(1);
        assertThat(first.path("lastSupervisedAt").isNull()).isFalse();
        assertThat(first.path("supervisions").size()).isEqualTo(1);
        JsonNode supervision1 = first.path("supervisions").get(0);
        assertThat(supervision1.path("userId").asLong()).isEqualTo(4L);
        assertThat(supervision1.path("userName").asText()).isEqualTo("陈晨");
        assertThat(supervision1.path("userRole").asText()).isEqualTo("OWNER");
        assertThat(supervision1.path("reason").asText()).isEqualTo(reason);
        assertThat(supervision1.path("createdAt").asText()).isNotBlank();
        assertThat(first.path("events").size()).isEqualTo(2);
        JsonNode supervisionEvent = lastEvent(first);
        assertThat(supervisionEvent.path("eventType").asText()).isEqualTo("SUPERVISED");
        assertThat(supervisionEvent.path("description").asText())
                .isEqualTo("业主发起督办：" + reason);
        assertThat(supervisionEvent.path("operatorId").asLong()).isEqualTo(4L);
        assertThat(supervisionEvent.path("operatorName").asText()).isEqualTo("陈晨");
        assertThat(supervisionEvent.path("operatorRole").asText()).isEqualTo("OWNER");

        // 2. 重复督办（仅空白原因 → 视为未填写）
        JsonNode second = okData(postAction("owner1", id, "supervise", Map.of("reason", "   ")));
        assertThat(second.path("superviseCount").asInt()).isEqualTo(2);
        assertThat(second.path("supervisions").size()).isEqualTo(2);
        assertThat(second.path("supervisions").get(1).path("reason").isNull()).isTrue();
        assertThat(lastEvent(second).path("description").asText()).isEqualTo("业主发起督办。");

        // 3. ACCEPTED 状态督办（不带请求体，reason 可选）
        JsonNode accepted = okData(postAction("staff1", id, "accept"));
        assertThat(accepted.path("superviseCount").asInt()).isEqualTo(2);
        JsonNode third = okData(postAction("owner1", id, "supervise"));
        assertThat(third.path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(third.path("superviseCount").asInt()).isEqualTo(3);

        // 4. PROCESSING 状态督办
        okData(postAction("staff1", id, "process"));
        JsonNode fourth = okData(postAction("owner1", id, "supervise", Map.of("reason", "维修进度请及时同步。")));
        assertThat(fourth.path("status").asText()).isEqualTo("PROCESSING");
        assertThat(fourth.path("superviseCount").asInt()).isEqualTo(4);

        // 5. REPLIED 状态督办
        okData(postAction("staff1", id, "reply", Map.of("result", "已安排维修，预计明日完成。")));
        JsonNode fifth = okData(postAction("owner1", id, "supervise", Map.of("reason", "仍未修好，请跟进。")));
        assertThat(fifth.path("status").asText()).isEqualTo("REPLIED");
        assertThat(fifth.path("superviseCount").asInt()).isEqualTo(5);
        assertThat(fifth.path("supervisions").size()).isEqualTo(5);
        assertThat(fifth.path("events").size()).isEqualTo(9);

        // 6. 办结后不可督办；次数/记录保持不变
        okData(postAction("owner1", id, "complete"));
        MvcResult rejected = postAction("owner1", id, "supervise", Map.of("reason", "办结后不应成功"));
        expectError(rejected, 409);

        JsonNode detail = okData(getAppeal("owner1", id));
        assertThat(detail.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(detail.path("superviseCount").asInt()).isEqualTo(5);
        assertThat(detail.path("lastSupervisedAt").isNull()).isFalse();
        assertThat(detail.path("supervisions").size()).isEqualTo(5);
        assertThat(detail.path("events").size()).isEqualTo(10);
        assertThat(eventTypes(detail)).containsExactly(
                "SUBMITTED", "SUPERVISED", "SUPERVISED", "ACCEPTED", "SUPERVISED",
                "PROCESSING", "SUPERVISED", "REPLIED", "SUPERVISED", "COMPLETED");
        assertThat(detail.path("supervisions").get(0).path("userRole").asText()).isEqualTo("OWNER");
        assertThat(detail.path("supervisions").get(2).path("reason").isNull()).isTrue();

        // 数据库：次数、督办记录、事件均一致
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT supervise_count, last_supervised_at, status FROM appeals WHERE id = ?", id);
        assertThat(number(row, "supervise_count")).isEqualTo(5L);
        assertThat(row.get("last_supervised_at")).isNotNull();
        assertThat(row.get("status")).isEqualTo("COMPLETED");
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions WHERE appeal_id = ?", id)).isEqualTo(5);
        assertThat(countRows("SELECT COUNT(*) FROM appeal_events WHERE appeal_id = ? AND event_type = 'SUPERVISED'", id))
                .isEqualTo(5);

        // 通知：提交 2 条（admin+staff1）；每次督办 2 条（admin+staff1）；受理/处理/反馈/办结各 1 条给业主
        List<Map<String, Object>> allNotifications = notificationsOf(id);
        assertThat(allNotifications).hasSize(16);
        assertThat(notificationsOf(id, 1L)).hasSize(6);
        assertThat(notificationsOf(id, 2L)).hasSize(6);
        assertThat(notificationsOf(id, 4L)).hasSize(4);
        assertThat(allNotifications.stream()
                .filter(n -> ((String) n.get("title")).contains("督办")).count()).isEqualTo(10);
        assertThat(allNotifications.stream()
                .filter(n -> ((String) n.get("title")).contains("督办"))
                .allMatch(n -> ((Number) n.get("user_id")).longValue() == 1L
                        || ((Number) n.get("user_id")).longValue() == 2L)).isTrue();

        // 审计：5 次成功督办（成功记录带 resourceId）；失败记录由基础平台 AuditAspect 写入 FAILURE，但不回填 resourceId
        List<Map<String, Object>> audits = auditLogsOf(id);
        assertThat(audits.stream().filter(a -> "督办诉求".equals(a.get("action"))
                && "SUCCESS".equals(a.get("result"))).count()).isEqualTo(5);
        assertThat(audits.stream().filter(a -> "督办诉求".equals(a.get("action")))
                .allMatch(a -> "owner1".equals(a.get("username")))).isTrue();
        assertThat(audits).hasSize(10);
        assertThat(countRows("SELECT COUNT(*) FROM audit_logs WHERE resource_type = '便民诉求' "
                        + "AND action = '督办诉求' AND result = 'FAILURE' AND path = ?",
                "/api/appeals/" + id + "/supervise")).isEqualTo(1);
        Map<String, Object> failedAudit = jdbcTemplate.queryForMap(
                "SELECT username, summary, method FROM audit_logs WHERE resource_type = '便民诉求' "
                        + "AND action = '督办诉求' AND result = 'FAILURE' AND path = ? ORDER BY id DESC LIMIT 1",
                "/api/appeals/" + id + "/supervise");
        assertThat(failedAudit.get("username")).isEqualTo("owner1");
        assertThat((String) failedAudit.get("summary")).contains("失败");
    }

    @Test
    void adminCanSuperviseAnyAppealAndNotifiesStaffAdminsAndOwner() throws Exception {
        // 种子 id=4 为 PENDING（业主周舟 id=6，翠湖雅苑 community=2，superviseCount=0）
        String reason = "请物业尽快核实处理。";
        JsonNode supervised = okData(postAction("admin", 4L, "supervise", Map.of("reason", reason)));
        assertThat(supervised.path("status").asText()).isEqualTo("PENDING");
        assertThat(supervised.path("superviseCount").asInt()).isEqualTo(1);
        assertThat(supervised.path("lastSupervisedAt").isNull()).isFalse();
        assertThat(supervised.path("supervisions").size()).isEqualTo(1);
        JsonNode supervision = supervised.path("supervisions").get(0);
        assertThat(supervision.path("userId").asLong()).isEqualTo(1L);
        assertThat(supervision.path("userName").asText()).isEqualTo("系统管理员");
        assertThat(supervision.path("userRole").asText()).isEqualTo("ADMIN");
        assertThat(supervision.path("reason").asText()).isEqualTo(reason);
        JsonNode event = lastEvent(supervised);
        assertThat(event.path("eventType").asText()).isEqualTo("SUPERVISED");
        assertThat(event.path("description").asText()).isEqualTo("管理员发起督办：" + reason);
        assertThat(event.path("operatorId").asLong()).isEqualTo(1L);
        assertThat(event.path("operatorName").asText()).isEqualTo("系统管理员");
        assertThat(event.path("operatorRole").asText()).isEqualTo("ADMIN");
        assertThat(eventTypes(supervised)).containsExactly("SUBMITTED", "SUPERVISED");

        // 通知：社区 2 的 staff2(id=3) + admin(id=1)，并可选通知业主(owner3,id=6)
        List<Map<String, Object>> notifications = notificationsOf(4L);
        assertThat(notifications.stream().map(n -> number(n, "user_id")).toList())
                .containsExactlyInAnyOrder(1L, 3L, 6L);
        assertThat(notificationsOf(4L, 1L).get(0).get("title")).isEqualTo("投诉督办提醒");
        assertThat(notificationsOf(4L, 3L).get(0).get("title")).isEqualTo("投诉督办提醒");
        Map<String, Object> ownerNotice = notificationsOf(4L, 6L).get(0);
        assertThat((String) ownerNotice.get("title")).contains("被督办");
        assertThat((String) ownerNotice.get("content")).contains("发起督办");
        for (Map<String, Object> n : notifications) {
            assertThat(n.get("type")).isEqualTo("APPEAL");
            assertThat(n.get("biz_type")).isEqualTo("APPEAL");
            assertThat(number(n, "biz_id")).isEqualTo(4L);
            assertThat(n.get("link")).isEqualTo("/pages/appeals/detail?id=4");
        }

        // 审计
        List<Map<String, Object>> audits = auditLogsOf(4L);
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).get("action")).isEqualTo("督办诉求");
        assertThat(audits.get(0).get("username")).isEqualTo("admin");
        assertThat(audits.get(0).get("result")).isEqualTo("SUCCESS");
        assertThat(audits.get(0).get("resource_type")).isEqualTo("便民诉求");
    }

    @Test
    void supervisePermissionAndCompletedAppealConflict() throws Exception {
        // STAFF 不可督办（@PreAuthorize 403）
        expectError(postAction("staff1", 4L, "supervise", Map.of("reason", "越权督办")), 403);
        // 非本人 OWNER 不可督办
        expectError(postAction("owner1", 4L, "supervise", Map.of("reason", "越权督办")), 403);
        expectError(postAction("owner2", 1L, "supervise", Map.of("reason", "越权督办")), 403);
        // 未登录 401
        expectError(postAction(null, 4L, "supervise", Map.of("reason", "未登录督办")), 401);

        // 已办结（种子 id=1，业主本人与 ADMIN）不可督办
        expectError(postAction("admin", 1L, "supervise", Map.of("reason", "已办结督办")), 409);
        expectError(postAction("owner1", 1L, "supervise", Map.of("reason", "已办结督办")), 409);
        // 不存在的诉求 404
        expectError(postAction("admin", 999999L, "supervise", Map.of("reason", "不存在")), 404);

        // 越权/非法督办均不得改动数据
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions WHERE appeal_id = 4")).isZero();
        assertThat(countRows("SELECT supervise_count FROM appeals WHERE id = 4")).isZero();
        assertThat(countRows("SELECT COUNT(*) FROM appeal_events WHERE appeal_id = 4")).isEqualTo(1);
        assertThat(countRows("SELECT supervise_count FROM appeals WHERE id = 1")).isEqualTo(1);
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions WHERE appeal_id = 1")).isEqualTo(1);
        assertThat(countRows("SELECT COUNT(*) FROM appeal_events WHERE appeal_id = 1 AND event_type = 'SUPERVISED'"))
                .isEqualTo(1);
    }
}
