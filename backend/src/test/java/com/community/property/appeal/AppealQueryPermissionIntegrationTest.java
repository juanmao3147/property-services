package com.community.property.appeal;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 列表筛选/分页、数据归属与接口权限：OWNER 仅本人；STAFF/ADMIN 全部；提交时校验房屋归属；越权 403、不存在 404。
 */
@Transactional
class AppealQueryPermissionIntegrationTest extends AppealTestSupport {

    // ------------------------------------------------------------------ 列表与筛选

    @Test
    void ownerListIsScopedToOwnAppealsWhileStaffAndAdminSeeAll() throws Exception {
        JsonNode owner1Page = okData(listAppeals("owner1", Map.of("size", "100")));
        assertThat(owner1Page.path("total").asLong()).isEqualTo(2);
        assertThat(owner1Page.path("page").asInt()).isEqualTo(1);
        assertThat(owner1Page.path("size").asInt()).isEqualTo(100);
        assertThat(owner1Page.path("pages").asInt()).isEqualTo(1);
        assertThat(listIds(owner1Page)).containsExactlyInAnyOrder(1L, 3L);
        owner1Page.path("list").forEach(item -> {
            assertThat(item.path("ownerUserId").asLong()).isEqualTo(4L);
            assertThat(item.path("events").size()).isZero();
            assertThat(item.path("supervisions").size()).isZero();
        });

        JsonNode owner2Page = okData(listAppeals("owner2", Map.of("size", "100")));
        assertThat(listIds(owner2Page)).containsExactlyInAnyOrder(2L, 6L);
        assertThat(owner2Page.path("list").findValuesAsText("ownerUserId")).containsOnly("5");

        JsonNode owner3Page = okData(listAppeals("owner3", Map.of("size", "100")));
        assertThat(listIds(owner3Page)).containsExactlyInAnyOrder(4L, 5L);
        assertThat(owner3Page.path("list").findValuesAsText("ownerUserId")).containsOnly("6");

        // STAFF/ADMIN 可查看全部（含跨小区），按创建时间倒序、同刻按 id 倒序
        for (String username : List.of("staff1", "staff2", "admin")) {
            JsonNode page = okData(listAppeals(username, Map.of("size", "100")));
            assertThat(page.path("total").asLong()).as(username + " 应看到全部 6 条种子诉求").isEqualTo(6);
            assertThat(listIds(page)).containsExactly(4L, 6L, 5L, 3L, 2L, 1L);
        }
        JsonNode staffPage = okData(listAppeals("staff1", Map.of("size", "100")));
        JsonNode first = staffPage.path("list").get(0);
        assertThat(first.path("id").asLong()).isEqualTo(4L);
        assertThat(first.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(first.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(first.path("roomNo").asText()).isEqualTo("1-101");
        assertThat(first.path("ownerName").asText()).isEqualTo("周舟");
        assertThat(first.path("ownerPhone").asText()).isEqualTo("13800000013");
        assertThat(first.path("typeLabel").asText()).isEqualTo("投诉");
        assertThat(first.path("statusLabel").asText()).isEqualTo("待受理");
        // createdAt 倒序
        String previous = null;
        for (JsonNode item : staffPage.path("list")) {
            String createdAt = item.path("createdAt").asText();
            if (previous != null) {
                assertThat(createdAt.compareTo(previous)).isLessThanOrEqualTo(0);
            }
            previous = createdAt;
        }

        // 未登录 401
        expectError(listAppeals(null, null), 401);
    }

    @Test
    void listSupportsTypeCategoryStatusKeywordAndCommunityFilters() throws Exception {
        assertThat(listIds(okData(listAppeals("staff1", Map.of("type", "COMPLAINT")))))
                .containsExactly(4L, 2L);
        assertThat(listIds(okData(listAppeals("staff1", Map.of("type", "APPEAL")))))
                .containsExactly(6L, 5L, 3L, 1L);
        assertThat(listIds(okData(listAppeals("staff1", Map.of("category", "环境卫生")))))
                .containsExactly(1L);
        assertThat(listIds(okData(listAppeals("staff1", Map.of("status", "REPLIED")))))
                .containsExactly(2L);
        assertThat(listIds(okData(listAppeals("staff1", Map.of("status", "PENDING")))))
                .containsExactly(4L, 6L);
        assertThat(listIds(okData(listAppeals("staff1", Map.of("communityId", "2")))))
                .containsExactly(4L, 5L);
        assertThat(listIds(okData(listAppeals("staff1", Map.of("keyword", "门禁")))))
                .containsExactly(3L);
        // keyword 匹配业主姓名
        assertThat(listIds(okData(listAppeals("staff1", Map.of("keyword", "陈晨")))))
                .containsExactly(3L, 1L);
        // keyword 匹配 appealNo（种子单号均以 AP 开头）
        JsonNode byNo = okData(listAppeals("staff1", Map.of("keyword", "AP")));
        assertThat(byNo.path("total").asLong()).isEqualTo(6);
        // 组合筛选
        assertThat(listIds(okData(listAppeals("staff1",
                Map.of("type", "APPEAL", "status", "PENDING", "communityId", "1")))))
                .containsExactly(6L);
        assertThat(listIds(okData(listAppeals("staff1",
                Map.of("category", "环境卫生", "status", "COMPLETED")))))
                .containsExactly(1L);
        // type 大小写归一
        assertThat(listIds(okData(listAppeals("staff1", Map.of("type", "complaint")))))
                .containsExactly(4L, 2L);

        // 业主条件与筛选叠加：owner1 没有投诉，也不能越权看到他人
        JsonNode ownerFiltered = okData(listAppeals("owner1", Map.of("type", "COMPLAINT")));
        assertThat(ownerFiltered.path("total").asLong()).isZero();
        assertThat(ownerFiltered.path("list").size()).isZero();
        assertThat(listIds(okData(listAppeals("owner1", Map.of("keyword", "陈晨")))))
                .containsExactly(3L, 1L);
        assertThat(okData(listAppeals("owner3", Map.of("communityId", "1"))).path("total").asLong()).isZero();

        // 参数化 SQL：关键字按字面量匹配，注入企图不会放大结果集
        JsonNode injected = okData(listAppeals("staff1", Map.of("keyword", "' OR '1'='1")));
        assertThat(injected.path("total").asLong()).isZero();
        assertThat(injected.path("list").size()).isZero();
        assertThat(okData(listAppeals("staff1", Map.of("keyword", "不存在的关键字"))).path("total").asLong())
                .isZero();
        assertThat(okData(listAppeals("staff1", Map.of("category", "不存在的分类"))).path("total").asLong())
                .isZero();
    }

    @Test
    void paginationUsesPageFromOneAndClampsSize() throws Exception {
        JsonNode page1 = okData(listAppeals("staff1", Map.of("page", "1", "size", "2")));
        assertThat(page1.path("total").asLong()).isEqualTo(6);
        assertThat(page1.path("page").asInt()).isEqualTo(1);
        assertThat(page1.path("size").asInt()).isEqualTo(2);
        assertThat(page1.path("pages").asInt()).isEqualTo(3);
        assertThat(listIds(page1)).containsExactly(4L, 6L);

        JsonNode page2 = okData(listAppeals("staff1", Map.of("page", "2", "size", "2")));
        assertThat(page2.path("page").asInt()).isEqualTo(2);
        assertThat(listIds(page2)).containsExactly(5L, 3L);

        JsonNode page3 = okData(listAppeals("staff1", Map.of("page", "3", "size", "2")));
        assertThat(listIds(page3)).containsExactly(2L, 1L);

        JsonNode page4 = okData(listAppeals("staff1", Map.of("page", "4", "size", "2")));
        assertThat(page4.path("total").asLong()).isEqualTo(6);
        assertThat(page4.path("pages").asInt()).isEqualTo(3);
        assertThat(page4.path("list").size()).isZero();

        // page/size 非法值兜底：page 最小 1，size<1 回退 10，size>100 截断为 100
        JsonNode fallback = okData(listAppeals("staff1", Map.of("page", "0", "size", "0")));
        assertThat(fallback.path("page").asInt()).isEqualTo(1);
        assertThat(fallback.path("size").asInt()).isEqualTo(10);
        assertThat(fallback.path("list").size()).isEqualTo(6);
        assertThat(fallback.path("pages").asInt()).isEqualTo(1);

        JsonNode clamped = okData(listAppeals("staff1", Map.of("page", "1", "size", "500")));
        assertThat(clamped.path("size").asInt()).isEqualTo(100);
        assertThat(clamped.path("list").size()).isEqualTo(6);

        // 业主分页同样生效
        JsonNode ownerPage1 = okData(listAppeals("owner1", Map.of("page", "1", "size", "1")));
        assertThat(ownerPage1.path("total").asLong()).isEqualTo(2);
        assertThat(ownerPage1.path("pages").asInt()).isEqualTo(2);
        assertThat(listIds(ownerPage1)).containsExactly(3L);
        JsonNode ownerPage2 = okData(listAppeals("owner1", Map.of("page", "2", "size", "1")));
        assertThat(listIds(ownerPage2)).containsExactly(1L);
    }

    // ------------------------------------------------------------------ 详情与操作权限

    @Test
    void detailIsVisibleToOwnerSelfAndStaffAdminOnly() throws Exception {
        JsonNode own = okData(getAppeal("owner1", 1L));
        assertThat(own.path("id").asLong()).isEqualTo(1L);
        assertThat(own.path("events").size()).isEqualTo(6);
        assertThat(own.path("supervisions").size()).isEqualTo(1);

        expectError(getAppeal("owner1", 2L), 403);
        expectError(getAppeal("owner2", 1L), 403);
        expectError(getAppeal("owner3", 1L), 403);

        // STAFF/ADMIN 可跨小区查看；详情始终含轨迹与督办记录
        assertThat(okData(getAppeal("staff1", 2L)).path("events").size()).isEqualTo(4);
        assertThat(okData(getAppeal("staff2", 1L)).path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(okData(getAppeal("admin", 4L)).path("ownerUserId").asLong()).isEqualTo(6L);

        expectError(getAppeal("staff1", 999999L), 404);
        expectError(getAppeal("owner1", 999999L), 404);
        expectError(getAppeal(null, 1L), 401);
    }

    @Test
    void ownerCannotOperateOthersAppealsOrRunStaffActions() throws Exception {
        // OWNER 不能调用 STAFF/ADMIN 专属动作
        expectError(postAction("owner1", 4L, "accept"), 403);
        expectError(postAction("owner1", 3L, "process"), 403);
        expectError(postAction("owner1", 3L, "reply", Map.of("result", "越权反馈")), 403);
        expectError(postAction("owner1", 6L, "accept"), 403);
        // 非本人不能办结/督办
        expectError(postAction("owner1", 2L, "complete"), 403);
        expectError(postAction("owner1", 2L, "supervise", Map.of("reason", "越权督办")), 403);
        expectError(postAction("owner1", 4L, "complete"), 403);
        expectError(postAction("owner2", 1L, "complete"), 403);
        expectError(postAction("owner2", 1L, "supervise", Map.of("reason", "越权督办")), 403);

        // 越权操作不得改动数据
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM appeals WHERE id = 2", String.class))
                .isEqualTo("REPLIED");
        assertThat(countRows("SELECT supervise_count FROM appeals WHERE id = 2")).isZero();
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions WHERE appeal_id = 2")).isZero();
        assertThat(countRows("SELECT COUNT(*) FROM appeal_events WHERE appeal_id = 2")).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM appeals WHERE id = 3", String.class))
                .isEqualTo("PROCESSING");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM appeals WHERE id = 6", String.class))
                .isEqualTo("PENDING");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM appeals WHERE id = 1", String.class))
                .isEqualTo("COMPLETED");
    }

    @Test
    void createRequiresOwnerRoleAndRoomOwnership() throws Exception {
        Map<String, Object> payload = defaultCreatePayload();

        // 非 OWNER 不可提交（STAFF/ADMIN 均 403），未登录 401
        expectError(postCreate("staff1", payload), 403);
        expectError(postCreate("admin", payload), 403);
        expectError(postCreate(null, payload), 401);

        // 他人房屋 / 空置房屋 403；不存在的房屋 404
        expectError(postCreate("owner1", createPayload(2L, "APPEAL", "环境卫生", "越权提交测试",
                "owner1 尝试为 owner2 的房屋提交诉求。", "13800000011")), 403);
        expectError(postCreate("owner1", createPayload(3L, "APPEAL", "环境卫生", "越权提交测试",
                "owner1 尝试为空置房屋提交诉求。", "13800000011")), 403);
        expectError(postCreate("owner1", createPayload(99999L, "APPEAL", "环境卫生", "越权提交测试",
                "owner1 尝试为不存在的房屋提交诉求。", "13800000011")), 404);

        assertThat(countRows("SELECT COUNT(*) FROM appeals WHERE title = '越权提交测试'")).isZero();

        // 本人房屋可提交：room 4 属于 owner1（1-202）
        JsonNode created = createAppeal("owner1", 4L, "APPEAL", "其他", "越权提交测试-合法",
                "owner1 使用本人名下 1-202 房屋提交诉求。", "13800000011");
        assertThat(created.path("roomId").asLong()).isEqualTo(4L);
        assertThat(created.path("roomNo").asText()).isEqualTo("1-202");
        assertThat(created.path("buildingId").asLong()).isEqualTo(1L);
        assertThat(created.path("communityId").asLong()).isEqualTo(1L);
        assertThat(created.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(countRows("SELECT COUNT(*) FROM appeals WHERE title = '越权提交测试-合法'")).isEqualTo(1);
    }

    @Test
    void nonexistentAppealActionsAndMissingTokensReturn404Or401() throws Exception {
        expectError(postAction("staff1", 999999L, "accept"), 404);
        expectError(postAction("staff1", 999999L, "process"), 404);
        expectError(postAction("staff1", 999999L, "reply", Map.of("result", "不存在的诉求")), 404);
        expectError(postAction("staff1", 999999L, "complete"), 404);
        expectError(postAction("owner1", 999999L, "complete"), 404);
        expectError(postAction("admin", 999999L, "supervise", Map.of("reason", "不存在")), 404);

        // 写接口未登录均 401
        expectError(postAction(null, 4L, "accept"), 401);
        expectError(postAction(null, 4L, "process"), 401);
        expectError(postAction(null, 4L, "reply", Map.of("result", "未登录")), 401);
        expectError(postAction(null, 4L, "complete"), 401);
        expectError(postAction(null, 4L, "supervise", Map.of("reason", "未登录")), 401);
    }
}
