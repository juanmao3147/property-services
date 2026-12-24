package com.community.property.repair;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 报修接口的 RBAC / 数据归属 / 列表筛选分页 / overdue 口径。
 */
@Transactional
class RepairAccessAndQueryIntegrationTest extends RepairIntegrationTestBase {

    @Test
    void ownerOnlySeesOwnOrdersAndCannotAccessOthers() throws Exception {
        JsonNode owner1Page = getOk("/api/repairs", bearer("owner1"), "size", "100");
        assertThat(owner1Page.path("total").asLong()).isEqualTo(3L);
        assertThat(owner1Page.path("list").size()).isEqualTo(3);
        for (JsonNode item : owner1Page.path("list")) {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(4L);
            assertThat(item.path("ownerName").asText()).isEqualTo("陈晨");
            // 列表不返回时间线
            assertThat(item.path("events").size()).isZero();
        }

        // 伪造 ownerUserId 也覆盖为当前登录用户
        JsonNode forged = getOk("/api/repairs", bearer("owner1"), "size", "100", "ownerUserId", "5");
        assertThat(forged.path("total").asLong()).isEqualTo(3L);
        for (JsonNode item : forged.path("list")) {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(4L);
        }

        JsonNode owner2Page = getOk("/api/repairs", bearer("owner2"), "size", "100");
        assertThat(owner2Page.path("total").asLong()).isEqualTo(3L);
        List<Long> owner2Ids = new ArrayList<>();
        owner2Page.path("list").forEach(item -> owner2Ids.add(item.path("id").asLong()));
        assertThat(owner2Ids).containsExactly(2L, 4L, 8L);

        JsonNode owner3Page = getOk("/api/repairs", bearer("owner3"), "size", "100");
        assertThat(owner3Page.path("total").asLong()).isEqualTo(3L);

        // STAFF/ADMIN 可跨小区查看全部
        assertThat(getOk("/api/repairs", bearer("staff1"), "size", "100").path("total").asLong()).isEqualTo(9L);
        assertThat(getOk("/api/repairs", bearer("staff2"), "size", "100").path("total").asLong()).isEqualTo(9L);
        assertThat(getOk("/api/repairs", bearer("admin"), "size", "100").path("total").asLong()).isEqualTo(9L);

        // 详情：本人或 STAFF/ADMIN；非本人业主 403
        JsonNode ownDetail = getOk("/api/repairs/1", bearer("owner1"));
        assertThat(ownDetail.path("id").asLong()).isEqualTo(1L);
        assertThat(ownDetail.path("events").size()).isEqualTo(6);
        JsonNode staffDetail = getOk("/api/repairs/1", bearer("staff1"));
        assertThat(staffDetail.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(getOk("/api/repairs/1", bearer("admin")).path("id").asLong()).isEqualTo(1L);

        getExpect("/api/repairs/1", bearer("owner2"), 403);
        getExpect("/api/repairs/2", bearer("owner1"), 403);
        getExpect("/api/repairs/999999", bearer("admin"), 404);
        mockMvc.perform(get("/api/repairs")).andExpect(status().isUnauthorized());
    }

    @Test
    void writeEndpointsEnforceRoleMatrixAndOwnership() throws Exception {
        // 业主不能执行物业操作 / 管理员操作
        postError("/api/repairs/2/accept", bearer("owner1"), null, 403);
        postError("/api/repairs/2/start", bearer("owner1"), null, 403);
        postError("/api/repairs/2/complete", bearer("owner1"), Map.of("repairResult", "x"), 403);
        postError("/api/admin/repairs/2/escalate", bearer("owner1"), null, 403);
        postError("/api/admin/repairs/sla-scan", bearer("owner1"), null, 403);

        // STAFF/ADMIN 不能提交报修；STAFF 不能升级/扫描
        postError("/api/repairs", bearer("staff1"), repairPayload(1, "越权提交"), 403);
        postError("/api/repairs", bearer("admin"), repairPayload(1, "越权提交"), 403);
        postError("/api/admin/repairs/2/escalate", bearer("staff1"), null, 403);
        postError("/api/admin/repairs/sla-scan", bearer("staff1"), null, 403);

        // STAFF 不能代替业主确认/评价/退回
        postError("/api/repairs/4/confirm", bearer("staff1"), null, 403);
        postError("/api/repairs/4/evaluate", bearer("staff1"), Map.of("score", 5), 403);
        postError("/api/repairs/4/reject", bearer("staff1"), Map.of("reason", "x"), 403);
        postError("/api/repairs/4/confirm", bearer("admin"), null, 403);

        // 非本人业主不能确认/评价/退回（#4 属于 owner2）
        postError("/api/repairs/4/confirm", bearer("owner1"), null, 403);
        postError("/api/repairs/4/evaluate", bearer("owner1"), Map.of("score", 5), 403);
        postError("/api/repairs/4/reject", bearer("owner1"), Map.of("reason", "不是我的工单"), 403);
        postError("/api/repairs/4/confirm", bearer("owner3"), null, 403);

        // 越权尝试后工单状态不变
        JsonNode untouched = getOk("/api/repairs/4", bearer("owner2"));
        assertThat(untouched.path("status").asText()).isEqualTo("PENDING_CONFIRM");
        assertThat(untouched.path("reworkCount").asInt()).isZero();
        assertThat(eventTypes(untouched)).containsExactly("SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED");

        // STAFF 可跨小区操作：staff1 受理 community=2 的 #6；ADMIN 可接单且记录操作者为 ADMIN
        postOk("/api/repairs/2/accept", bearer("admin"), Map.of("workerName", "管理员派工"));
        JsonNode adminAccepted = getOk("/api/repairs/2", bearer("admin"));
        assertThat(adminAccepted.path("acceptorId").asLong()).isEqualTo(1L);
        assertThat(adminAccepted.path("acceptorName").asText()).isEqualTo("系统管理员");
        assertThat(adminAccepted.path("workerName").asText()).isEqualTo("管理员派工");
        assertThat(adminAccepted.path("events").get(1).path("operatorRole").asText()).isEqualTo("ADMIN");

        JsonNode crossCommunityAccepted = postOk("/api/repairs/6/accept", bearer("staff1"), null);
        assertThat(crossCommunityAccepted.path("status").asText()).isEqualTo("ASSIGNED");
        assertThat(crossCommunityAccepted.path("communityId").asLong()).isEqualTo(2L);
        assertThat(crossCommunityAccepted.path("acceptorId").asLong()).isEqualTo(2L);
    }

    @Test
    void listSupportsFiltersKeywordPaginationAndSorting() throws Exception {
        // 默认按创建时间倒序：6(20分钟前), 9(40分钟前), 2(5小时前), 3(26小时前), 4(2天前), 7(4天前), 5(5天前), 1(8天前), 8(10天前)
        JsonNode firstPage = getOk("/api/repairs", bearer("admin"), "page", "1", "size", "3");
        assertThat(firstPage.path("total").asLong()).isEqualTo(9L);
        assertThat(firstPage.path("page").asInt()).isEqualTo(1);
        assertThat(firstPage.path("size").asInt()).isEqualTo(3);
        assertThat(firstPage.path("pages").asInt()).isEqualTo(3);
        List<Long> firstIds = ids(firstPage);
        assertThat(firstIds).containsExactly(6L, 9L, 2L);

        JsonNode secondPage = getOk("/api/repairs", bearer("admin"), "page", "2", "size", "3");
        assertThat(ids(secondPage)).containsExactly(3L, 4L, 7L);
        JsonNode thirdPage = getOk("/api/repairs", bearer("admin"), "page", "3", "size", "3");
        assertThat(ids(thirdPage)).containsExactly(5L, 1L, 8L);
        JsonNode fourthPage = getOk("/api/repairs", bearer("admin"), "page", "4", "size", "3");
        assertThat(fourthPage.path("list").size()).isZero();
        assertThat(fourthPage.path("total").asLong()).isEqualTo(9L);

        // size 上限 100、page 下限 1
        JsonNode capped = getOk("/api/repairs", bearer("admin"), "page", "0", "size", "1000");
        assertThat(capped.path("page").asInt()).isEqualTo(1);
        assertThat(capped.path("size").asInt()).isEqualTo(100);
        assertThat(capped.path("list").size()).isEqualTo(9);

        // 状态筛选
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "PENDING", "size", "100")))
                .containsExactly(6L, 2L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "ASSIGNED", "size", "100")))
                .containsExactly(9L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "PROCESSING", "size", "100")))
                .containsExactly(3L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "PENDING_CONFIRM", "size", "100")))
                .containsExactly(4L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "REWORK", "size", "100")))
                .containsExactly(5L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "CONFIRMED", "size", "100")))
                .containsExactly(7L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "EVALUATED", "size", "100")))
                .containsExactly(1L, 8L);
        assertThat(getOk("/api/repairs", bearer("admin"), "status", "NOT_A_STATUS").path("total").asLong())
                .isZero();

        // 紧急程度筛选
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "urgency", "URGENT", "size", "100")))
                .containsExactly(2L, 4L);
        assertThat(getOk("/api/repairs", bearer("admin"), "urgency", "NORMAL", "size", "100").path("total").asLong())
                .isEqualTo(7L);

        // keyword 匹配 orderNo / title / 业主姓名 / 房号
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "keyword", "水龙头", "size", "100")))
                .containsExactly(1L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "keyword", "林悦", "size", "100")))
                .containsExactly(2L, 4L, 8L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "keyword", "1-101", "size", "100")))
                .containsExactly(5L, 1L);
        String orderNo1 = getOk("/api/repairs/1", bearer("admin")).path("orderNo").asText();
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "keyword", orderNo1, "size", "100")))
                .containsExactly(1L);

        // 小区筛选与组合条件
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "communityId", "2", "size", "100")))
                .containsExactly(6L, 9L, 5L);
        assertThat(getOk("/api/repairs", bearer("admin"), "communityId", "1", "size", "100").path("total").asLong())
                .isEqualTo(6L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "PENDING",
                "communityId", "1", "size", "100"))).containsExactly(2L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "PENDING",
                "communityId", "2", "size", "100"))).containsExactly(6L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "status", "PENDING",
                "urgency", "URGENT", "size", "100"))).containsExactly(2L);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "communityId", "1",
                "keyword", "林悦", "size", "100"))).containsExactly(2L, 4L, 8L);

        // overdueOnly：种子中仅 #2（PENDING，accept_deadline 已过 3 小时）超时
        JsonNode overduePage = getOk("/api/repairs", bearer("admin"), "overdueOnly", "true", "size", "100");
        assertThat(overduePage.path("total").asLong()).isEqualTo(1L);
        assertThat(ids(overduePage)).containsExactly(2L);
        assertThat(overduePage.path("list").get(0).path("overdue").asBoolean()).isTrue();
        assertThat(getOk("/api/repairs", bearer("admin"), "overdueOnly", "false", "size", "100")
                .path("total").asLong()).isEqualTo(9L);
        // OWNER 叠加 overdueOnly 时仍只返回本人超时工单
        assertThat(getOk("/api/repairs", bearer("owner1"), "overdueOnly", "true", "size", "100")
                .path("total").asLong()).isZero();

        // OWNER 筛选 + 数据范围叠加
        assertThat(getOk("/api/repairs", bearer("owner1"), "status", "PENDING", "size", "100")
                .path("total").asLong()).isZero();
        assertThat(ids(getOk("/api/repairs", bearer("owner3"), "status", "PENDING", "size", "100")))
                .containsExactly(6L);
    }

    @Test
    void overdueFollowsDeadlineFormulaAndOverdueOnlyTracksIt() throws Exception {
        // 种子口径：PENDING 超时 #2；PENDING_CONFIRM #4 即使 accept_deadline 已过也不算 overdue
        assertThat(getOk("/api/repairs/2", bearer("admin")).path("overdue").asBoolean()).isTrue();
        assertThat(getOk("/api/repairs/4", bearer("admin")).path("overdue").asBoolean()).isFalse();
        assertThat(getOk("/api/repairs/3", bearer("admin")).path("overdue").asBoolean()).isFalse();
        assertThat(getOk("/api/repairs/9", bearer("admin")).path("overdue").asBoolean()).isFalse();

        long id = submitPending("owner1", 1, "overdue 口径测试").path("id").asLong();
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isFalse();

        // PENDING：accept_deadline 过期 → overdue
        setAcceptDeadline(id, -1);
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isTrue();
        assertThat(ids(getOk("/api/repairs", bearer("owner1"), "overdueOnly", "true", "size", "100")))
                .containsExactly(id);
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "overdueOnly", "true", "size", "100")))
                .containsExactlyInAnyOrder(2L, id);

        // ASSIGNED：以 process_deadline 判定
        postOk("/api/repairs/" + id + "/accept", bearer("staff1"), Map.of());
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isFalse();
        setProcessDeadline(id, -1);
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isTrue();
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "overdueOnly", "true", "size", "100")))
                .containsExactlyInAnyOrder(2L, id);

        // PROCESSING 仍按 process_deadline 判定
        postOk("/api/repairs/" + id + "/start", bearer("staff1"), null);
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isTrue();

        // 进入 PENDING_CONFIRM / CONFIRMED / EVALUATED 后一律 false
        postOk("/api/repairs/" + id + "/complete", bearer("staff1"),
                Map.of("repairResult", "修复完成", "completeImages", List.of()));
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isFalse();
        postOk("/api/repairs/" + id + "/confirm", bearer("owner1"), null);
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isFalse();
        postOk("/api/repairs/" + id + "/evaluate", bearer("owner1"), Map.of("score", 5));
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isFalse();

        // 非活跃状态即使截止时间已过也不计入 overdueOnly
        setProcessDeadline(id, -100);
        assertThat(getOk("/api/repairs/" + id, bearer("owner1")).path("overdue").asBoolean()).isFalse();
        assertThat(ids(getOk("/api/repairs", bearer("admin"), "overdueOnly", "true", "size", "100")))
                .containsExactly(2L);
    }

    @Test
    void seedDetailExposesFullTimelineAndLabels() throws Exception {
        JsonNode detail = getOk("/api/repairs/1", bearer("owner1"));
        assertThat(detail.path("orderNo").asText()).matches("RP\\d{8}-0001");
        assertThat(detail.path("status").asText()).isEqualTo("EVALUATED");
        assertThat(detail.path("statusLabel").asText()).isEqualTo("已评价");
        assertThat(detail.path("urgency").asText()).isEqualTo("NORMAL");
        assertThat(detail.path("urgencyLabel").asText()).isEqualTo("普通");
        assertThat(detail.path("images").size()).isZero();
        assertThat(detail.path("completeImages").size()).isZero();
        assertThat(detail.path("evaluationScore").asInt()).isEqualTo(5);
        assertThat(detail.path("evaluationComment").asText()).isEqualTo("师傅上门很及时，维修专业，收费透明。");
        assertThat(detail.path("reworkCount").asInt()).isZero();
        assertThat(detail.path("escalated").asBoolean()).isFalse();
        assertThat(detail.path("overdue").asBoolean()).isFalse();
        assertThat(detail.path("acceptorName").asText()).isEqualTo("张敏");
        assertThat(detail.path("workerName").asText()).isEqualTo("张敏");
        assertThat(eventTypes(detail)).containsExactly(
                "SUBMITTED", "ACCEPTED", "STARTED", "COMPLETED", "CONFIRMED", "EVALUATED");
        for (JsonNode event : detail.path("events")) {
            assertThat(event.path("description").asText()).isNotBlank();
            assertThat(event.path("createdAt").asText()).isNotBlank();
            assertThat(event.path("operatorName").asText()).isNotBlank();
            assertThat(event.path("operatorRole").asText()).isNotBlank();
        }
    }

    private List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.path("list").forEach(item -> ids.add(item.path("id").asLong()));
        return ids;
    }
}
