package com.community.property.repair;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 参数校验、评价分数边界、非法状态迁移 409 与 404/400/401 行为。
 */
@Transactional
class RepairValidationIntegrationTest extends RepairIntegrationTestBase {

    @Test
    void evaluateScoreRangeAndCommentValidation() throws Exception {
        JsonNode confirmed = createConfirmedRepair("owner1", 1, "评价分数边界一");
        long id = confirmed.path("id").asLong();
        assertThat(confirmed.path("status").asText()).isEqualTo("CONFIRMED");

        JsonNode zero = postError("/api/repairs/" + id + "/evaluate", bearer("owner1"), Map.of("score", 0), 400);
        assertThat(zero.path("message").asText()).contains("1 到 5");
        postError("/api/repairs/" + id + "/evaluate", bearer("owner1"), Map.of("score", 6), 400);
        postError("/api/repairs/" + id + "/evaluate", bearer("owner1"), Map.of("score", -1), 400);
        postError("/api/repairs/" + id + "/evaluate", bearer("owner1"), Map.of("comment", "缺少评分"), 400);
        postError("/api/repairs/" + id + "/evaluate", bearer("owner1"),
                Map.of("score", 5, "comment", "很".repeat(501)), 400);

        // 校验失败不应改变状态
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("status").asText()).isEqualTo("CONFIRMED");

        // 下界 1 分合法；comment 可省略
        JsonNode evaluatedOne = postOk("/api/repairs/" + id + "/evaluate", bearer("owner1"), Map.of("score", 1));
        assertThat(evaluatedOne.path("status").asText()).isEqualTo("EVALUATED");
        assertThat(evaluatedOne.path("evaluationScore").asInt()).isEqualTo(1);
        assertThat(evaluatedOne.path("evaluationComment").isNull()).isTrue();
        assertThat(evaluatedOne.path("evaluatedAt").asText()).isNotBlank();
        assertThat(evaluatedOne.path("events").get(evaluatedOne.path("events").size() - 1)
                .path("description").asText()).contains("1 星");

        // 上界 5 分合法
        long secondId = createConfirmedRepair("owner1", 1, "评价分数边界二").path("id").asLong();
        JsonNode evaluatedFive = postOk("/api/repairs/" + secondId + "/evaluate", bearer("owner1"),
                Map.of("score", 5, "comment", "非常满意"));
        assertThat(evaluatedFive.path("status").asText()).isEqualTo("EVALUATED");
        assertThat(evaluatedFive.path("evaluationScore").asInt()).isEqualTo(5);
        assertThat(evaluatedFive.path("evaluationComment").asText()).isEqualTo("非常满意");
        assertThat(evaluatedFive.path("events").get(evaluatedFive.path("events").size() - 1)
                .path("description").asText()).contains("5 星");
    }

    @Test
    void submitValidatesPayloadAndRoomOwnership() throws Exception {
        // 缺失/非法字段 → 400
        Map<String, Object> payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.put("title", " ");
        postError("/api/repairs", bearer("owner1"), payload, 400);

        payload = new LinkedHashMap<>(repairPayload(1, "标".repeat(121)));
        postError("/api/repairs", bearer("owner1"), payload, 400);

        payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.put("category", " ");
        postError("/api/repairs", bearer("owner1"), payload, 400);

        payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.put("category", "类".repeat(31));
        postError("/api/repairs", bearer("owner1"), payload, 400);

        payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.put("description", " ");
        postError("/api/repairs", bearer("owner1"), payload, 400);

        payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.put("contactName", " ");
        postError("/api/repairs", bearer("owner1"), payload, 400);

        payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.put("contactPhone", " ");
        postError("/api/repairs", bearer("owner1"), payload, 400);

        payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.remove("roomId");
        postError("/api/repairs", bearer("owner1"), payload, 400);

        payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.put("urgency", "HIGH");
        JsonNode badUrgency = postError("/api/repairs", bearer("owner1"), payload, 400);
        assertThat(badUrgency.path("message").asText()).contains("紧急程度");

        payload = new LinkedHashMap<>(repairPayload(1, "参数校验"));
        payload.put("images", List.of("https://img.example.com/" + "a".repeat(490)));
        postError("/api/repairs", bearer("owner1"), payload, 400);

        // 房屋不存在 → 404；非本人房屋/无业主房屋 → 403
        postError("/api/repairs", bearer("owner1"), repairPayload(99999, "不存在房屋"), 404);
        postError("/api/repairs", bearer("owner1"), repairPayload(2, "他人房屋"), 403);
        postError("/api/repairs", bearer("owner1"), repairPayload(3, "无业主房屋"), 403);

        // 以上失败均未落库
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM repair_orders", Integer.class)).isEqualTo(9);

        // 最小合法请求：urgency 缺省 NORMAL，images 缺省 []，空白图片项被忽略
        Map<String, Object> minimal = new LinkedHashMap<>(repairPayload(1, "最小合法报修"));
        minimal.remove("urgency");
        minimal.remove("images");
        JsonNode vo = postOk("/api/repairs", bearer("owner1"), minimal);
        assertThat(vo.path("urgency").asText()).isEqualTo("NORMAL");
        assertThat(vo.path("urgencyLabel").asText()).isEqualTo("普通");
        assertThat(vo.path("images").size()).isZero();
        assertThat(vo.path("status").asText()).isEqualTo("PENDING");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM repair_orders", Integer.class)).isEqualTo(10);

        // 图片数组序列化：空白项被过滤，有效 URL 原样返回
        Map<String, Object> withImages = new LinkedHashMap<>(repairPayload(1, "图片数组回显"));
        withImages.put("images", List.of("  https://img.example.com/a.jpg  ", " ", "https://img.example.com/b.jpg"));
        JsonNode imageVo = postOk("/api/repairs", bearer("owner1"), withImages);
        assertThat(imageVo.path("images").size()).isEqualTo(2);
        assertThat(imageVo.path("images").get(0).asText()).isEqualTo("https://img.example.com/a.jpg");
        assertThat(imageVo.path("images").get(1).asText()).isEqualTo("https://img.example.com/b.jpg");
    }

    @Test
    void acceptDefaultsWorkerNameAndCompleteRejectValidation() throws Exception {
        long id = submitPending("owner1", 1, "默认维修人与完工校验").path("id").asLong();

        // 不传 workerName → 默认当前操作人姓名
        JsonNode accepted = postOk("/api/repairs/" + id + "/accept", bearer("staff1"), null);
        assertThat(accepted.path("workerName").asText()).isEqualTo("张敏");
        assertThat(accepted.path("acceptorName").asText()).isEqualTo("张敏");

        postOk("/api/repairs/" + id + "/start", bearer("staff1"), null);

        // 完工：repairResult 必填
        postError("/api/repairs/" + id + "/complete", bearer("staff1"), Map.of(), 400);
        postError("/api/repairs/" + id + "/complete", bearer("staff1"), Map.of("repairResult", "  "), 400);
        mockMvc.perform(post("/api/repairs/" + id + "/complete")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isBadRequest());
        assertThat(getOk("/api/repairs/" + id, bearer("staff1")).path("status").asText()).isEqualTo("PROCESSING");

        JsonNode completed = postOk("/api/repairs/" + id + "/complete", bearer("staff1"), Map.of("repairResult", "已修复"));
        assertThat(completed.path("status").asText()).isEqualTo("PENDING_CONFIRM");
        assertThat(completed.path("completeImages").size()).isZero();

        // 退回：reason 必填且 ≤ 500 字
        postError("/api/repairs/" + id + "/reject", bearer("owner1"), Map.of(), 400);
        postError("/api/repairs/" + id + "/reject", bearer("owner1"), Map.of("reason", "  "), 400);
        postError("/api/repairs/" + id + "/reject", bearer("owner1"), Map.of("reason", "退".repeat(501)), 400);
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("status").asText()).isEqualTo("PENDING_CONFIRM");
        JsonNode rejected = postOk("/api/repairs/" + id + "/reject", bearer("owner1"), Map.of("reason", "仍有渗水"));
        assertThat(rejected.path("status").asText()).isEqualTo("REWORK");
        assertThat(rejected.path("reworkCount").asInt()).isEqualTo(1);

        // 空白 workerName 同样回退为当前操作人
        long secondId = submitPending("owner1", 1, "空白维修人").path("id").asLong();
        JsonNode secondAccepted = postOk("/api/repairs/" + secondId + "/accept", bearer("staff1"),
                Map.of("workerName", "   "));
        assertThat(secondAccepted.path("workerName").asText()).isEqualTo("张敏");

        // workerName 超长 → 400（使用种子 PENDING #2 验证，不改变其状态）
        postError("/api/repairs/2/accept", bearer("staff1"), Map.of("workerName", "师".repeat(51)), 400);
        assertThat(getOk("/api/repairs/2", bearer("admin")).path("status").asText()).isEqualTo("PENDING");

        // 升级原因超长 → 400，且不升级
        long thirdId = submitPending("owner1", 1, "升级原因超长").path("id").asLong();
        postError("/api/admin/repairs/" + thirdId + "/escalate", bearer("admin"),
                Map.of("reason", "因".repeat(501)), 400);
        JsonNode notEscalated = getOk("/api/repairs/" + thirdId, bearer("admin"));
        assertThat(notEscalated.path("escalated").asBoolean()).isFalse();
        assertThat(notEscalated.path("escalationLevel").asInt()).isZero();
    }

    @Test
    void illegalTransitionsReturn409WithoutChangingState() throws Exception {
        // 受理：仅 PENDING
        postError("/api/repairs/9/accept", bearer("staff1"), null, 409);
        postError("/api/repairs/1/accept", bearer("staff1"), null, 409);
        postError("/api/repairs/7/accept", bearer("staff1"), null, 409);
        // 开始：仅 ASSIGNED / REWORK
        postError("/api/repairs/2/start", bearer("staff1"), null, 409);
        postError("/api/repairs/4/start", bearer("staff1"), null, 409);
        postError("/api/repairs/3/start", bearer("staff1"), null, 409);
        postError("/api/repairs/7/start", bearer("staff1"), null, 409);
        // 完工：仅 PROCESSING
        postError("/api/repairs/2/complete", bearer("staff1"), Map.of("repairResult", "x"), 409);
        postError("/api/repairs/4/complete", bearer("staff1"), Map.of("repairResult", "x"), 409);
        postError("/api/repairs/9/complete", bearer("staff1"), Map.of("repairResult", "x"), 409);
        // 确认：仅 PENDING_CONFIRM
        postError("/api/repairs/2/confirm", bearer("owner2"), null, 409);
        postError("/api/repairs/7/confirm", bearer("owner1"), null, 409);
        postError("/api/repairs/1/confirm", bearer("owner1"), null, 409);
        // 评价：仅 CONFIRMED
        postError("/api/repairs/4/evaluate", bearer("owner2"), Map.of("score", 5), 409);
        postError("/api/repairs/1/evaluate", bearer("owner1"), Map.of("score", 5), 409);
        postError("/api/repairs/2/evaluate", bearer("owner2"), Map.of("score", 5), 409);
        // 退回：仅 PENDING_CONFIRM
        postError("/api/repairs/2/reject", bearer("owner2"), Map.of("reason", "x"), 409);
        postError("/api/repairs/7/reject", bearer("owner1"), Map.of("reason", "x"), 409);
        postError("/api/repairs/1/reject", bearer("owner1"), Map.of("reason", "x"), 409);
        // 手动升级：仅活跃状态（PENDING/ASSIGNED/PROCESSING/REWORK）
        postError("/api/admin/repairs/4/escalate", bearer("admin"), null, 409);
        postError("/api/admin/repairs/7/escalate", bearer("admin"), null, 409);
        postError("/api/admin/repairs/1/escalate", bearer("admin"), null, 409);

        // 所有非法迁移均未改变工单状态 / 事件 / 通知
        JsonNode order2 = getOk("/api/repairs/2", bearer("admin"));
        assertThat(order2.path("status").asText()).isEqualTo("PENDING");
        assertThat(order2.path("reminderCount").asInt()).isZero();
        assertThat(order2.path("escalated").asBoolean()).isFalse();
        assertThat(eventTypes(order2)).containsExactly("SUBMITTED");

        JsonNode order4 = getOk("/api/repairs/4", bearer("admin"));
        assertThat(order4.path("status").asText()).isEqualTo("PENDING_CONFIRM");
        assertThat(order4.path("reworkCount").asInt()).isZero();
        assertThat(eventTypes(order4)).containsExactly("SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED");

        JsonNode order7 = getOk("/api/repairs/7", bearer("admin"));
        assertThat(order7.path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(eventTypes(order7)).containsExactly("SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED", "CONFIRMED");

        JsonNode order1 = getOk("/api/repairs/1", bearer("admin"));
        assertThat(order1.path("status").asText()).isEqualTo("EVALUATED");
        assertThat(eventTypes(order1).size()).isEqualTo(6);

        assertThat(getOk("/api/repairs/9", bearer("admin")).path("status").asText()).isEqualTo("ASSIGNED");
        assertThat(getOk("/api/repairs/3", bearer("admin")).path("status").asText()).isEqualTo("PROCESSING");
        assertThat(notificationsOfRepair(2L)).hasSize(1); // 仅种子一条，失败迁移未新增通知

        // 失败操作由 @Audit 记为 FAILURE，未产生成功审计
        List<Map<String, Object>> startAudits = auditRows("开始维修");
        assertThat(startAudits.stream().filter(r -> "FAILURE".equals(r.get("result"))).count()).isEqualTo(4);
        assertThat(startAudits.stream().filter(r -> "SUCCESS".equals(r.get("result"))).count()).isZero();
        List<Map<String, Object>> acceptAudits = auditRows("受理并派工报修");
        assertThat(acceptAudits.stream().filter(r -> "FAILURE".equals(r.get("result"))).count()).isEqualTo(3);
    }

    @Test
    void notFoundMalformedIdAndUnauthenticatedRequests() throws Exception {
        getExpect("/api/repairs/999999", bearer("admin"), 404);
        postError("/api/repairs/999999/accept", bearer("staff1"), null, 404);
        postError("/api/repairs/999999/start", bearer("staff1"), null, 404);
        postError("/api/repairs/999999/complete", bearer("staff1"), Map.of("repairResult", "x"), 404);
        postError("/api/repairs/999999/confirm", bearer("owner1"), null, 404);
        postError("/api/repairs/999999/evaluate", bearer("owner1"), Map.of("score", 5), 404);
        postError("/api/repairs/999999/reject", bearer("owner1"), Map.of("reason", "x"), 404);
        postError("/api/admin/repairs/999999/escalate", bearer("admin"), null, 404);

        getExpect("/api/repairs/abc", bearer("admin"), 400);
        postError("/api/repairs/abc/accept", bearer("staff1"), null, 400);

        mockMvc.perform(post("/api/repairs/1/accept")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/repairs/sla-scan")).andExpect(status().isUnauthorized());
    }
}
