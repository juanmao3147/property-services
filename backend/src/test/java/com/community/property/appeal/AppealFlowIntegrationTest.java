package com.community.property.appeal;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 诉求主流程：提交 → 受理 → 开始处理 → 反馈结果 → 确认办结；以及物业直接办结、管理员处理、投诉标签、
 * 详情轨迹、单号唯一性与消息/审计落库。
 */
@Transactional
class AppealFlowIntegrationTest extends AppealTestSupport {

    private static final String DATE_TIME_PATTERN = "\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}";

    @Test
    void submitAppealCreatesPendingRecordWithEventNotificationAndAudit() throws Exception {
        String title = "1号楼楼道堆放杂物";
        String content = "1号楼1层楼道长期堆放纸箱和旧家具，影响通行并存在消防隐患，请物业尽快清理。";
        JsonNode appeal = createAppeal("owner1", 1L, "APPEAL", "环境卫生", title, content, "13800000011");
        long id = appeal.path("id").asLong();
        String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);

        assertThat(id).isPositive();
        assertThat(appeal.path("appealNo").asText()).matches("^AP" + today + "-\\d{4,}$");
        assertThat(appeal.path("communityId").asLong()).isEqualTo(1L);
        assertThat(appeal.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(appeal.path("buildingId").asLong()).isEqualTo(1L);
        assertThat(appeal.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(appeal.path("roomId").asLong()).isEqualTo(1L);
        assertThat(appeal.path("roomNo").asText()).isEqualTo("1-101");
        assertThat(appeal.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(appeal.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(appeal.path("ownerPhone").asText()).isEqualTo("13800000011");
        assertThat(appeal.path("contactPhone").asText()).isEqualTo("13800000011");
        assertThat(appeal.path("type").asText()).isEqualTo("APPEAL");
        assertThat(appeal.path("typeLabel").asText()).isEqualTo("便民诉求");
        assertThat(appeal.path("category").asText()).isEqualTo("环境卫生");
        assertThat(appeal.path("title").asText()).isEqualTo(title);
        assertThat(appeal.path("content").asText()).isEqualTo(content);
        assertThat(appeal.path("status").asText()).isEqualTo("PENDING");
        assertThat(appeal.path("statusLabel").asText()).isEqualTo("待受理");
        assertThat(appeal.path("handlerId").isNull()).isTrue();
        assertThat(appeal.path("handlerName").isNull()).isTrue();
        assertThat(appeal.path("result").isNull()).isTrue();
        assertThat(appeal.path("repliedAt").isNull()).isTrue();
        assertThat(appeal.path("completedAt").isNull()).isTrue();
        assertThat(appeal.path("superviseCount").asInt()).isZero();
        assertThat(appeal.path("lastSupervisedAt").isNull()).isTrue();
        assertThat(appeal.path("createdAt").asText()).matches(DATE_TIME_PATTERN);
        assertThat(appeal.path("updatedAt").asText()).matches(DATE_TIME_PATTERN);

        // 提交即写入 SUBMITTED 事件
        assertThat(appeal.path("events").size()).isEqualTo(1);
        JsonNode submitted = appeal.path("events").get(0);
        assertThat(submitted.path("eventType").asText()).isEqualTo("SUBMITTED");
        assertThat(submitted.path("description").asText()).contains("提交便民诉求").contains("等待物业受理");
        assertThat(submitted.path("operatorId").asLong()).isEqualTo(4L);
        assertThat(submitted.path("operatorName").asText()).isEqualTo("陈晨");
        assertThat(submitted.path("operatorRole").asText()).isEqualTo("OWNER");
        assertThat(submitted.path("createdAt").asText()).matches(DATE_TIME_PATTERN);
        assertThat(appeal.path("supervisions").size()).isZero();

        // 数据库落库
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT appeal_no, community_id, building_id, room_id, owner_user_id, type, category, title, "
                        + "content, contact_phone, status, handler_id, supervise_count, created_at "
                        + "FROM appeals WHERE id = ?", id);
        assertThat(row.get("appeal_no")).isEqualTo(appeal.path("appealNo").asText());
        assertThat(number(row, "community_id")).isEqualTo(1L);
        assertThat(number(row, "building_id")).isEqualTo(1L);
        assertThat(number(row, "room_id")).isEqualTo(1L);
        assertThat(number(row, "owner_user_id")).isEqualTo(4L);
        assertThat(row.get("type")).isEqualTo("APPEAL");
        assertThat(row.get("category")).isEqualTo("环境卫生");
        assertThat(row.get("title")).isEqualTo(title);
        assertThat(row.get("content")).isEqualTo(content);
        assertThat(row.get("contact_phone")).isEqualTo("13800000011");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("handler_id")).isNull();
        assertThat(number(row, "supervise_count")).isZero();

        // 通知 STAFF+ADMIN：admin(id=1) 与阳光花园 staff1(id=2)；翠湖雅苑 staff2 不通知
        List<Map<String, Object>> notifications = notificationsOf(id);
        assertThat(notifications.stream().map(n -> number(n, "user_id")).toList())
                .containsExactlyInAnyOrder(1L, 2L);
        for (Map<String, Object> n : notifications) {
            assertThat(n.get("type")).isEqualTo("APPEAL");
            assertThat(n.get("biz_type")).isEqualTo("APPEAL");
            assertThat(number(n, "biz_id")).isEqualTo(id);
            assertThat(n.get("link")).isEqualTo("/pages/appeals/detail?id=" + id);
            assertThat((String) n.get("title")).contains("待受理");
            assertThat((String) n.get("content")).contains("陈晨").contains(title);
            assertThat(n.get("push_status")).isEqualTo("MOCK");
        }
        assertThat(notificationsOf(id, 4L)).isEmpty();

        // 审计记录
        List<Map<String, Object>> audits = auditLogsOf(id);
        assertThat(audits).hasSize(1);
        Map<String, Object> audit = audits.get(0);
        assertThat(audit.get("action")).isEqualTo("提交诉求/投诉");
        assertThat(audit.get("resource_type")).isEqualTo("便民诉求");
        assertThat(audit.get("result")).isEqualTo("SUCCESS");
        assertThat(audit.get("username")).isEqualTo("owner1");
        assertThat(audit.get("method")).isEqualTo("POST");
        assertThat(audit.get("path")).isEqualTo("/api/appeals");
    }

    @Test
    void fullOwnerConfirmFlowClosesAppealWithTimelineNotificationsAndAudits() throws Exception {
        JsonNode created = createAppeal("owner1", 1L, "APPEAL", "设施设备", "2号楼单元门禁失灵",
                "2号楼1单元门禁刷卡后无法开门，请尽快维修。", "13800000011");
        long id = created.path("id").asLong();

        // 1. 物业受理
        JsonNode accepted = okData(postAction("staff1", id, "accept"));
        assertThat(accepted.path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(accepted.path("statusLabel").asText()).isEqualTo("已受理");
        assertThat(accepted.path("handlerId").asLong()).isEqualTo(2L);
        assertThat(accepted.path("handlerName").asText()).isEqualTo("张敏");
        assertThat(accepted.path("events").size()).isEqualTo(2);
        JsonNode acceptEvent = lastEvent(accepted);
        assertThat(acceptEvent.path("eventType").asText()).isEqualTo("ACCEPTED");
        assertThat(acceptEvent.path("description").asText()).isEqualTo("物业已受理诉求，处理人：张敏。");
        assertThat(acceptEvent.path("operatorId").asLong()).isEqualTo(2L);
        assertThat(acceptEvent.path("operatorName").asText()).isEqualTo("张敏");
        assertThat(acceptEvent.path("operatorRole").asText()).isEqualTo("STAFF");
        assertThat(notificationsOf(id, 4L)).hasSize(1);
        assertThat((String) notificationsOf(id, 4L).get(0).get("title")).contains("已受理");
        assertThat((String) notificationsOf(id, 4L).get(0).get("content")).contains("张敏");

        // 2. 开始处理
        JsonNode processed = okData(postAction("staff1", id, "process"));
        assertThat(processed.path("status").asText()).isEqualTo("PROCESSING");
        assertThat(processed.path("statusLabel").asText()).isEqualTo("处理中");
        assertThat(processed.path("handlerName").asText()).isEqualTo("张敏");
        assertThat(processed.path("events").size()).isEqualTo(3);
        JsonNode processEvent = lastEvent(processed);
        assertThat(processEvent.path("eventType").asText()).isEqualTo("PROCESSING");
        assertThat(processEvent.path("description").asText()).isEqualTo("物业已开始处理诉求，处理人：张敏。");
        assertThat(processEvent.path("operatorId").asLong()).isEqualTo(2L);
        assertThat(notificationsOf(id, 4L)).hasSize(2);
        assertThat((String) notificationsOf(id, 4L).get(1).get("title")).contains("处理中");

        // 3. 反馈处理结果
        String result = "已联系门禁维保单位更换读卡器主板，门禁已恢复正常，请业主确认。";
        JsonNode replied = okData(postAction("staff1", id, "reply", Map.of("result", result)));
        assertThat(replied.path("status").asText()).isEqualTo("REPLIED");
        assertThat(replied.path("statusLabel").asText()).isEqualTo("待确认办结");
        assertThat(replied.path("result").asText()).isEqualTo(result);
        assertThat(replied.path("repliedAt").isNull()).isFalse();
        assertThat(replied.path("repliedAt").asText()).matches(DATE_TIME_PATTERN);
        assertThat(replied.path("completedAt").isNull()).isTrue();
        assertThat(replied.path("events").size()).isEqualTo(4);
        JsonNode replyEvent = lastEvent(replied);
        assertThat(replyEvent.path("eventType").asText()).isEqualTo("REPLIED");
        assertThat(replyEvent.path("description").asText()).contains(result);
        assertThat(replyEvent.path("operatorId").asLong()).isEqualTo(2L);
        assertThat(notificationsOf(id, 4L)).hasSize(3);
        assertThat((String) notificationsOf(id, 4L).get(2).get("title")).contains("待确认");

        // 4. 业主确认办结
        JsonNode completed = okData(postAction("owner1", id, "complete"));
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(completed.path("statusLabel").asText()).isEqualTo("已办结");
        assertThat(completed.path("completedAt").isNull()).isFalse();
        assertThat(completed.path("completedAt").asText()).matches(DATE_TIME_PATTERN);
        assertThat(completed.path("repliedAt").isNull()).isFalse();
        assertThat(completed.path("result").asText()).isEqualTo(result);
        assertThat(completed.path("handlerName").asText()).isEqualTo("张敏");
        assertThat(completed.path("superviseCount").asInt()).isZero();
        assertThat(completed.path("supervisions").size()).isZero();
        assertThat(eventTypes(completed)).containsExactly(
                "SUBMITTED", "ACCEPTED", "PROCESSING", "REPLIED", "COMPLETED");
        JsonNode completeEvent = lastEvent(completed);
        assertThat(completeEvent.path("description").asText()).isEqualTo("业主确认办结。");
        assertThat(completeEvent.path("operatorId").asLong()).isEqualTo(4L);
        assertThat(completeEvent.path("operatorName").asText()).isEqualTo("陈晨");
        assertThat(completeEvent.path("operatorRole").asText()).isEqualTo("OWNER");
        assertThat(completed.path("events").get(0).path("operatorRole").asText()).isEqualTo("OWNER");
        assertThat(completed.path("events").get(1).path("operatorRole").asText()).isEqualTo("STAFF");

        // 通知：提交 2 条（admin+staff1）+ 业主 4 条（受理/处理/反馈/办结）
        List<Map<String, Object>> allNotifications = notificationsOf(id);
        assertThat(allNotifications).hasSize(6);
        assertThat(notificationsOf(id, 1L)).hasSize(1);
        assertThat(notificationsOf(id, 2L)).hasSize(1);
        assertThat(notificationsOf(id, 4L)).hasSize(4);
        for (Map<String, Object> n : allNotifications) {
            assertThat(n.get("type")).isEqualTo("APPEAL");
            assertThat(n.get("biz_type")).isEqualTo("APPEAL");
            assertThat(number(n, "biz_id")).isEqualTo(id);
            assertThat(n.get("link")).isEqualTo("/pages/appeals/detail?id=" + id);
            assertThat((String) n.get("title")).isNotBlank();
            assertThat((String) n.get("content")).isNotBlank();
        }
        assertThat((String) notificationsOf(id, 4L).get(3).get("content")).contains("您已确认办结");

        // 审计：5 个关键动作齐全，操作人与路径正确
        List<Map<String, Object>> audits = auditLogsOf(id);
        assertThat(audits).hasSize(5);
        assertThat(audits.stream().map(a -> (String) a.get("action")).toList()).containsExactly(
                "提交诉求/投诉", "受理诉求", "开始处理诉求", "反馈诉求处理结果", "办结诉求");
        assertThat(audits.stream().map(a -> (String) a.get("username")).toList()).containsExactly(
                "owner1", "staff1", "staff1", "staff1", "owner1");
        assertThat(audits.stream().map(a -> (String) a.get("result")).toList())
                .containsOnly("SUCCESS");
        assertThat(audits.stream().map(a -> (String) a.get("resource_type")).toList())
                .containsOnly("便民诉求");
        assertThat(audits.stream().map(a -> (String) a.get("resource_id")).toList())
                .containsOnly(String.valueOf(id));
        assertThat(audits.stream().map(a -> (String) a.get("path")).toList()).containsExactly(
                "/api/appeals",
                "/api/appeals/" + id + "/accept",
                "/api/appeals/" + id + "/process",
                "/api/appeals/" + id + "/reply",
                "/api/appeals/" + id + "/complete");

        // 最终详情与列表
        JsonNode detail = okData(getAppeal("owner1", id));
        assertThat(detail.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(detail.path("events").size()).isEqualTo(5);
        JsonNode page = okData(listAppeals("owner1", Map.of("size", "100")));
        JsonNode listed = findInList(page, id);
        assertThat(listed).isNotNull();
        assertThat(listed.path("events").size()).isZero();
        assertThat(listed.path("supervisions").size()).isZero();
    }

    @Test
    void propertyCanCompleteRepliedAppealAndEventSaysPropertyConfirmed() throws Exception {
        // 种子 id=2 为 REPLIED（业主林悦 id=5，社区 1），由物业确认办结
        JsonNode completed = okData(postAction("staff1", 2L, "complete"));
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(completed.path("statusLabel").asText()).isEqualTo("已办结");
        assertThat(completed.path("completedAt").isNull()).isFalse();
        assertThat(completed.path("repliedAt").isNull()).isFalse();
        assertThat(eventTypes(completed)).containsExactly(
                "SUBMITTED", "ACCEPTED", "PROCESSING", "REPLIED", "COMPLETED");
        JsonNode completeEvent = lastEvent(completed);
        assertThat(completeEvent.path("description").asText()).isEqualTo("物业确认办结。");
        assertThat(completeEvent.path("operatorId").asLong()).isEqualTo(2L);
        assertThat(completeEvent.path("operatorName").asText()).isEqualTo("张敏");
        assertThat(completeEvent.path("operatorRole").asText()).isEqualTo("STAFF");

        // 通知业主（林悦 id=5）
        List<Map<String, Object>> ownerNotifications = notificationsOf(2L, 5L);
        assertThat(ownerNotifications).hasSize(1);
        assertThat(ownerNotifications.get(0).get("type")).isEqualTo("APPEAL");
        assertThat(ownerNotifications.get(0).get("link")).isEqualTo("/pages/appeals/detail?id=2");
        assertThat((String) ownerNotifications.get(0).get("title")).contains("已办结");
        assertThat((String) ownerNotifications.get(0).get("content"))
                .contains("物业已确认办结").contains("地下车库车辆占用消防通道");

        List<Map<String, Object>> audits = auditLogsOf(2L);
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0).get("action")).isEqualTo("办结诉求");
        assertThat(audits.get(0).get("username")).isEqualTo("staff1");
        assertThat(audits.get(0).get("result")).isEqualTo("SUCCESS");
    }

    @Test
    void adminCanHandlePropertySideFlowAndCompletesAsProperty() throws Exception {
        // 种子 id=6 为 PENDING（业主林悦 id=5，阳光花园小区）
        JsonNode accepted = okData(postAction("admin", 6L, "accept"));
        assertThat(accepted.path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(accepted.path("handlerId").asLong()).isEqualTo(1L);
        assertThat(accepted.path("handlerName").asText()).isEqualTo("系统管理员");
        assertThat(lastEvent(accepted).path("operatorRole").asText()).isEqualTo("ADMIN");
        assertThat(lastEvent(accepted).path("description").asText()).isEqualTo("物业已受理诉求，处理人：系统管理员。");

        JsonNode processed = okData(postAction("admin", 6L, "process"));
        assertThat(processed.path("status").asText()).isEqualTo("PROCESSING");
        assertThat(lastEvent(processed).path("eventType").asText()).isEqualTo("PROCESSING");

        JsonNode replied = okData(postAction("admin", 6L, "reply",
                Map.of("result", "已汇总业主建议并纳入公共区域改造计划，将在下次业主大会公示。")));
        assertThat(replied.path("status").asText()).isEqualTo("REPLIED");
        assertThat(replied.path("result").asText()).contains("业主大会公示");

        JsonNode completed = okData(postAction("admin", 6L, "complete"));
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(eventTypes(completed)).containsExactly(
                "SUBMITTED", "ACCEPTED", "PROCESSING", "REPLIED", "COMPLETED");
        assertThat(lastEvent(completed).path("description").asText()).isEqualTo("物业确认办结。");
        assertThat(lastEvent(completed).path("operatorId").asLong()).isEqualTo(1L);
        assertThat(lastEvent(completed).path("operatorRole").asText()).isEqualTo("ADMIN");

        // 业主 id=5 收到受理、处理、反馈、办结 4 条通知
        List<Map<String, Object>> ownerNotifications = notificationsOf(6L, 5L);
        assertThat(ownerNotifications).hasSize(4);
        assertThat(ownerNotifications.stream().map(n -> (String) n.get("title")).toList())
                .anySatisfy(t -> assertThat(t).contains("已受理"))
                .anySatisfy(t -> assertThat(t).contains("处理中"))
                .anySatisfy(t -> assertThat(t).contains("待确认"))
                .anySatisfy(t -> assertThat(t).contains("已办结"));

        assertThat(auditLogsOf(6L).stream().map(a -> (String) a.get("action")).toList())
                .containsExactly("受理诉求", "开始处理诉求", "反馈诉求处理结果", "办结诉求");
        assertThat(auditLogsOf(6L).stream().map(a -> (String) a.get("username")).toList())
                .containsOnly("admin");
    }

    @Test
    void complaintUsesComplaintLabelsAndCrossCommunityStaffCanAccept() throws Exception {
        JsonNode created = createAppeal("owner1", 1L, "COMPLAINT", "停车管理", "地下车库车辆占用消防通道",
                "连续几晚有车辆停放在消防通道，请物业核实处理。", "13800000011");
        long id = created.path("id").asLong();
        assertThat(created.path("type").asText()).isEqualTo("COMPLAINT");
        assertThat(created.path("typeLabel").asText()).isEqualTo("投诉");
        assertThat(created.path("statusLabel").asText()).isEqualTo("待受理");
        assertThat(lastEvent(created).path("description").asText())
                .isEqualTo("业主提交投诉，等待物业受理。");

        // 提交通知：admin + 同小区 staff1，标题为投诉
        List<Map<String, Object>> submitNotifications = notificationsOf(id);
        assertThat(submitNotifications.stream().map(n -> number(n, "user_id")).toList())
                .containsExactlyInAnyOrder(1L, 2L);
        assertThat(submitNotifications).allSatisfy(n -> {
            assertThat((String) n.get("title")).contains("投诉");
            assertThat((String) n.get("content")).contains("投诉").contains("陈晨");
        });

        // STAFF/ADMIN 可跨小区处理：翠湖雅苑 staff2 受理阳光花园的投诉
        JsonNode accepted = okData(postAction("staff2", id, "accept"));
        assertThat(accepted.path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(accepted.path("handlerId").asLong()).isEqualTo(3L);
        assertThat(accepted.path("handlerName").asText()).isEqualTo("李强");
        assertThat(lastEvent(accepted).path("description").asText())
                .isEqualTo("物业已受理投诉，处理人：李强。");
        assertThat(lastEvent(accepted).path("operatorRole").asText()).isEqualTo("STAFF");

        List<Map<String, Object>> ownerNotifications = notificationsOf(id, 4L);
        assertThat(ownerNotifications).hasSize(1);
        assertThat((String) ownerNotifications.get(0).get("title")).contains("投诉已受理");
    }

    @Test
    void detailReturnsJoinedFieldsTimelineAndSupervisionsWhileListOmitsThem() throws Exception {
        // 种子 id=1：已办结，6 条事件、1 条督办
        JsonNode detail = okData(getAppeal("owner1", 1L));
        assertThat(detail.path("id").asLong()).isEqualTo(1L);
        assertThat(detail.path("appealNo").asText()).startsWith("AP");
        assertThat(detail.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(detail.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(detail.path("roomNo").asText()).isEqualTo("1-101");
        assertThat(detail.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(detail.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(detail.path("ownerPhone").asText()).isEqualTo("13800000011");
        assertThat(detail.path("type").asText()).isEqualTo("APPEAL");
        assertThat(detail.path("typeLabel").asText()).isEqualTo("便民诉求");
        assertThat(detail.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(detail.path("statusLabel").asText()).isEqualTo("已办结");
        assertThat(detail.path("handlerId").asLong()).isEqualTo(2L);
        assertThat(detail.path("handlerName").asText()).isEqualTo("张敏");
        assertThat(detail.path("result").asText()).isNotBlank();
        assertThat(detail.path("repliedAt").asText()).matches(DATE_TIME_PATTERN);
        assertThat(detail.path("completedAt").asText()).matches(DATE_TIME_PATTERN);
        assertThat(detail.path("superviseCount").asInt()).isEqualTo(1);
        assertThat(detail.path("lastSupervisedAt").asText()).matches(DATE_TIME_PATTERN);
        // 轨迹按 created_at 升序；种子 id=1 的 REPLIED(-5d) 早于 SUPERVISED(-5d+4h)
        assertThat(eventTypes(detail)).containsExactly(
                "SUBMITTED", "ACCEPTED", "PROCESSING", "REPLIED", "SUPERVISED", "COMPLETED");
        assertThat(detail.path("events").get(4).path("description").asText()).contains("业主发起督办");
        assertThat(detail.path("supervisions").size()).isEqualTo(1);
        JsonNode supervision = detail.path("supervisions").get(0);
        assertThat(supervision.path("userId").asLong()).isEqualTo(4L);
        assertThat(supervision.path("userName").asText()).isEqualTo("陈晨");
        assertThat(supervision.path("userRole").asText()).isEqualTo("OWNER");
        assertThat(supervision.path("reason").asText()).isNotBlank();
        assertThat(supervision.path("createdAt").asText()).matches(DATE_TIME_PATTERN);

        // 列表字段齐全，但不含轨迹与督办明细
        JsonNode page = okData(listAppeals("owner1", Map.of("size", "100")));
        JsonNode listed = findInList(page, 1L);
        assertThat(listed).isNotNull();
        assertThat(listed.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(listed.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(listed.path("roomNo").asText()).isEqualTo("1-101");
        assertThat(listed.path("typeLabel").asText()).isEqualTo("便民诉求");
        assertThat(listed.path("statusLabel").asText()).isEqualTo("已办结");
        assertThat(listed.path("events").size()).isZero();
        assertThat(listed.path("supervisions").size()).isZero();

        // 投诉类型标签
        JsonNode complaint = okData(getAppeal("owner2", 2L));
        assertThat(complaint.path("type").asText()).isEqualTo("COMPLAINT");
        assertThat(complaint.path("typeLabel").asText()).isEqualTo("投诉");
        assertThat(complaint.path("status").asText()).isEqualTo("REPLIED");
        assertThat(complaint.path("statusLabel").asText()).isEqualTo("待确认办结");
        assertThat(eventTypes(complaint)).containsExactly("SUBMITTED", "ACCEPTED", "PROCESSING", "REPLIED");
    }

    @Test
    void appealNoIsUniqueAndUsesApDateSerialFormat() throws Exception {
        JsonNode first = createAppeal("owner1", 1L, "APPEAL", "环境卫生", "单号唯一性校验一",
                "测试单号生成：第一次提交。", "13800000011");
        JsonNode second = createAppeal("owner1", 4L, "APPEAL", "其他", "单号唯一性校验二",
                "测试单号生成：第二次提交。", "13800000011");
        long firstId = first.path("id").asLong();
        long secondId = second.path("id").asLong();
        String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        String firstNo = first.path("appealNo").asText();
        String secondNo = second.path("appealNo").asText();

        assertThat(firstId).isNotEqualTo(secondId);
        assertThat(firstNo).matches("^AP" + today + "-\\d{4,}$");
        assertThat(secondNo).matches("^AP" + today + "-\\d{4,}$");
        assertThat(firstNo).isNotEqualTo(secondNo);

        assertThat(countRows("SELECT COUNT(*) FROM appeals WHERE appeal_no = ?", firstNo)).isEqualTo(1);
        assertThat(countRows("SELECT COUNT(*) FROM appeals WHERE appeal_no = ?", secondNo)).isEqualTo(1);
        assertThat(countRows("SELECT COUNT(DISTINCT appeal_no) FROM appeals"))
                .isEqualTo(countRows("SELECT COUNT(*) FROM appeals"));
    }
}
