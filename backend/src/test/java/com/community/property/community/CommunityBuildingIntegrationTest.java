package com.community.property.community;

import com.community.property.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 小区与楼栋接口集成测试（docs/API.md 第 4.1 / 4.2 节）。
 */
@Transactional
class CommunityBuildingIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ---------------------------------------------------------------- 小区

    @Test
    void communityListIsVisibleToAllLoggedInUsersWithBuildingAndRoomCounts() throws Exception {
        mockMvc.perform(get("/api/communities"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        for (String user : List.of("owner1", "staff1", "admin")) {
            MvcResult result = mockMvc.perform(get("/api/communities")
                            .header("Authorization", bearer(user)))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode list = body(result).path("data");
            assertThat(list.size()).isEqualTo(2);
            // 按 id 升序
            assertThat(list.get(0).path("id").asLong()).isEqualTo(1L);
            assertThat(list.get(1).path("id").asLong()).isEqualTo(2L);
            JsonNode first = list.get(0);
            assertThat(first.path("code").asText()).isEqualTo("SUNSHINE");
            assertThat(first.path("name").asText()).isEqualTo("阳光花园小区");
            assertThat(first.path("address").asText()).isEqualTo("上海市浦东新区锦绣路88号");
            assertThat(first.path("propertyCompany").asText()).isEqualTo("宜居物业服务有限公司");
            assertThat(first.path("contactPhone").asText()).isEqualTo("021-55500001");
            assertThat(first.path("buildingCount").asLong()).isEqualTo(3L);
            assertThat(first.path("roomCount").asLong()).isEqualTo(7L);
            assertThat(first.path("createdAt").asText()).isNotBlank();
            assertThat(first.path("updatedAt").asText()).isNotBlank();

            JsonNode second = list.get(1);
            assertThat(second.path("name").asText()).isEqualTo("翠湖雅苑");
            assertThat(second.path("buildingCount").asLong()).isEqualTo(2L);
            assertThat(second.path("roomCount").asLong()).isEqualTo(3L);
        }
    }

    @Test
    void communityCreateIsAdminOnlyAndValidatesAndAudits() throws Exception {
        Map<String, Object> req = map(
                "code", "NEWC",
                "name", "新希望花园",
                "address", "上海市徐汇区新希望路1号",
                "propertyCompany", "新希望物业",
                "contactPhone", "021-55500009");
        mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isForbidden());

        MvcResult result = mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode created = body(result).path("data");
        long id = created.path("id").asLong();
        assertThat(id).isPositive();
        assertThat(created.path("code").asText()).isEqualTo("NEWC");
        assertThat(created.path("name").asText()).isEqualTo("新希望花园");
        assertThat(created.path("address").asText()).isEqualTo("上海市徐汇区新希望路1号");
        assertThat(created.path("propertyCompany").asText()).isEqualTo("新希望物业");
        assertThat(created.path("contactPhone").asText()).isEqualTo("021-55500009");
        assertThat(created.path("buildingCount").asLong()).isZero();
        assertThat(created.path("roomCount").asLong()).isZero();
        assertThat(created.path("createdAt").asText()).isNotBlank();

        // 编码唯一
        mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("code", "SUNSHINE", "name", "重复编码", "address", "地址"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("小区编码已存在"));

        // 必填与长度校验
        mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("code", " ", "name", "无编码", "address", "地址"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("code", "NONAME", "address", "地址"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("code", "NOADDR", "name", "无地址"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("code", "X".repeat(33), "name", "编码过长", "address", "地址"))))
                .andExpect(status().isBadRequest());

        // 列表含新小区（id 升序追加在最后）
        MvcResult list = mockMvc.perform(get("/api/communities").header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        JsonNode communities = body(list).path("data");
        assertThat(communities.size()).isEqualTo(3);
        assertThat(communities.get(2).path("id").asLong()).isEqualTo(id);

        // 审计
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "新增小区").param("resourceType", "小区").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        JsonNode logs = body(audit).path("data").path("list");
        assertThat(findByField(logs, "resourceId", String.valueOf(id))).isNotNull();
    }

    @Test
    void communityUpdateWorksAndEnforcesUniqueness() throws Exception {
        Map<String, Object> req = map(
                "code", "SUNSHINE",
                "name", "阳光花园小区（改）",
                "address", "上海市浦东新区锦绣路99号",
                "propertyCompany", "宜居物业（改）",
                "contactPhone", "021-55500099");
        mockMvc.perform(put("/api/communities/1")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isForbidden());

        MvcResult result = mockMvc.perform(put("/api/communities/1")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode updated = body(result).path("data");
        assertThat(updated.path("name").asText()).isEqualTo("阳光花园小区（改）");
        assertThat(updated.path("address").asText()).isEqualTo("上海市浦东新区锦绣路99号");
        assertThat(updated.path("propertyCompany").asText()).isEqualTo("宜居物业（改）");
        assertThat(updated.path("contactPhone").asText()).isEqualTo("021-55500099");
        // 统计字段保持不变
        assertThat(updated.path("buildingCount").asLong()).isEqualTo(3L);
        assertThat(updated.path("roomCount").asLong()).isEqualTo(7L);

        // 修改为其它小区已占用的 code → 409
        mockMvc.perform(put("/api/communities/1")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("code", "LAKEVIEW", "name", "阳光花园小区", "address", "地址"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("小区编码已存在"));
        // 必填校验
        mockMvc.perform(put("/api/communities/1")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("name", "   "))))
                .andExpect(status().isBadRequest());
        // 不存在
        mockMvc.perform(put("/api/communities/99999")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("name", "不存在"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("小区不存在"));

        // 审计
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "修改小区").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(body(audit).path("data").path("total").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void communityDeleteRejectsReferencesAndDeletesEmptyCommunity() throws Exception {
        mockMvc.perform(delete("/api/communities/1").header("Authorization", bearer("admin")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("该小区下存在楼栋，无法删除"));
        mockMvc.perform(delete("/api/communities/1").header("Authorization", bearer("staff1")))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/communities/1").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden());

        long emptyId = createCommunity("EMPTY", "空小区");
        mockMvc.perform(delete("/api/communities/" + emptyId)
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
        mockMvc.perform(delete("/api/communities/" + emptyId)
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isNotFound());

        // 仅被公告引用（无楼栋）时同样 409（数据库外键）
        long announcedId = createCommunity("ANNONLY", "仅公告小区");
        jdbcTemplate.update("INSERT INTO announcements (community_id, category, title, content, is_pinned, status, view_count) "
                + "VALUES (?, 'NOTICE', '测试公告', '测试内容', 0, 'DRAFT', 0)", announcedId);
        mockMvc.perform(delete("/api/communities/" + announcedId)
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        // 空小区已删除，剩下两个种子小区 + 1 个被公告引用的小区
        MvcResult list = mockMvc.perform(get("/api/communities").header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(body(list).path("data").size()).isEqualTo(3);

        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "删除小区").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(emptyId))).isNotNull();
    }

    // ---------------------------------------------------------------- 楼栋

    @Test
    void buildingListIsVisibleToAllAndSupportsFiltersAndOrdering() throws Exception {
        mockMvc.perform(get("/api/buildings")).andExpect(status().isUnauthorized());

        MvcResult all = mockMvc.perform(get("/api/buildings").header("Authorization", bearer("owner1")))
                .andExpect(status().isOk()).andReturn();
        JsonNode list = body(all).path("data");
        assertThat(list.size()).isEqualTo(5);
        assertThat(idsOf(list)).containsExactly(1L, 2L, 3L, 4L, 5L);

        JsonNode first = list.get(0);
        assertThat(first.path("communityId").asLong()).isEqualTo(1L);
        assertThat(first.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(first.path("code").asText()).isEqualTo("B1");
        assertThat(first.path("name").asText()).isEqualTo("1号楼");
        assertThat(first.path("floors").asInt()).isEqualTo(18);
        assertThat(first.path("totalUnits").asInt()).isEqualTo(72);
        assertThat(first.path("roomCount").asLong()).isEqualTo(4L);
        assertThat(first.path("createdAt").asText()).isNotBlank();
        assertThat(first.path("updatedAt").asText()).isNotBlank();

        JsonNode building5 = list.get(4);
        assertThat(building5.path("communityId").asLong()).isEqualTo(2L);
        assertThat(building5.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(building5.path("roomCount").asLong()).isEqualTo(1L);

        // communityId 过滤
        JsonNode c2 = buildings("admin", null, 2L);
        assertThat(idsOf(c2)).containsExactly(4L, 5L);
        assertThat(c2.get(0).path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(c2.get(0).path("roomCount").asLong()).isEqualTo(2L);
        assertThat(c2.get(1).path("roomCount").asLong()).isEqualTo(1L);

        // keyword 匹配楼栋编码 / 名称
        assertThat(idsOf(buildings("staff1", "1号", null))).containsExactly(1L, 4L);
        assertThat(idsOf(buildings("staff1", "B", null))).containsExactly(1L, 2L, 3L);
        assertThat(idsOf(buildings("staff1", "B2", null))).containsExactly(2L);
        assertThat(idsOf(buildings("staff1", "不存在", null))).isEmpty();
        assertThat(idsOf(buildings("staff1", "1号", 2L))).containsExactly(4L);
    }

    @Test
    void buildingCreateByStaffEnforcesValidationUniquenessAndAudit() throws Exception {
        Map<String, Object> req = map(
                "communityId", 1,
                "code", "B9",
                "name", "9号楼",
                "floors", 18,
                "totalUnits", 36);
        mockMvc.perform(post("/api/buildings")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isForbidden());

        MvcResult result = mockMvc.perform(post("/api/buildings")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode created = body(result).path("data");
        long id = created.path("id").asLong();
        assertThat(id).isPositive();
        assertThat(created.path("communityId").asLong()).isEqualTo(1L);
        assertThat(created.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(created.path("code").asText()).isEqualTo("B9");
        assertThat(created.path("name").asText()).isEqualTo("9号楼");
        assertThat(created.path("floors").asInt()).isEqualTo(18);
        assertThat(created.path("totalUnits").asInt()).isEqualTo(36);
        assertThat(created.path("roomCount").asLong()).isZero();

        // 同小区 code / name 唯一
        mockMvc.perform(post("/api/buildings")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("communityId", 1, "code", "B1", "name", "新楼", "floors", 1, "totalUnits", 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("同一小区内楼栋编码已存在"));
        mockMvc.perform(post("/api/buildings")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("communityId", 1, "code", "B10", "name", "1号楼", "floors", 1, "totalUnits", 0))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("同一小区内楼栋名称已存在"));

        // 不同小区可使用相同 code / name
        mockMvc.perform(post("/api/buildings")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("communityId", 2, "code", "B1", "name", "9号楼", "floors", 8, "totalUnits", 8))))
                .andExpect(status().isOk());

        // 校验
        expectBuildingBadRequest(map("communityId", 99999, "code", "BX", "name", "X楼", "floors", 1, "totalUnits", 0));
        expectBuildingBadRequest(map("communityId", 1, "code", "BX", "name", "X楼", "floors", 0, "totalUnits", 0));
        expectBuildingBadRequest(map("communityId", 1, "code", "BX", "name", "X楼", "floors", 1, "totalUnits", -1));
        expectBuildingBadRequest(map("communityId", 1, "code", " ", "name", "X楼", "floors", 1, "totalUnits", 0));
        expectBuildingBadRequest(map("communityId", 1, "code", "BX", "floors", 1, "totalUnits", 0));
        expectBuildingBadRequest(map("communityId", 1, "code", "BX", "name", "X楼", "floors", -2, "totalUnits", 0));

        // 未传 floors / totalUnits 时使用数据库默认值 1 / 0
        MvcResult defaulted = mockMvc.perform(post("/api/buildings")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("communityId", 1, "code", "B10", "name", "10号楼"))))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(defaulted).path("data").path("floors").asInt()).isEqualTo(1);
        assertThat(body(defaulted).path("data").path("totalUnits").asInt()).isZero();

        // 审计
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "新增楼栋").param("resourceType", "楼栋").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(id))).isNotNull();
    }

    @Test
    void buildingUpdateSyncsRoomsCommunityWhenMovingAndEnforcesUniqueness() throws Exception {
        long buildingId = createBuilding(1, "B8", "8号楼", 12, 24);
        long roomId = createRoom(buildingId, "8-101", "80.00", null, null);

        // 改名/改层数
        MvcResult renamed = mockMvc.perform(put("/api/buildings/" + buildingId)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("name", "8号楼改", "floors", 15, "totalUnits", 30))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode afterRename = body(renamed).path("data");
        assertThat(afterRename.path("name").asText()).isEqualTo("8号楼改");
        assertThat(afterRename.path("floors").asInt()).isEqualTo(15);
        assertThat(afterRename.path("totalUnits").asInt()).isEqualTo(30);
        assertThat(afterRename.path("code").asText()).isEqualTo("B8");
        assertThat(afterRename.path("communityId").asLong()).isEqualTo(1L);
        assertThat(afterRename.path("roomCount").asLong()).isEqualTo(1L);

        // 同小区名称重复 → 409
        mockMvc.perform(put("/api/buildings/" + buildingId)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("name", "1号楼"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("同一小区内楼栋名称已存在"));

        // 换小区：rooms.community_id 同步更新
        MvcResult moved = mockMvc.perform(put("/api/buildings/" + buildingId)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("communityId", 2))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode afterMove = body(moved).path("data");
        assertThat(afterMove.path("communityId").asLong()).isEqualTo(2L);
        assertThat(afterMove.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT community_id FROM rooms WHERE id = ?", Long.class, roomId)).isEqualTo(2L);

        MvcResult roomList = mockMvc.perform(get("/api/rooms")
                        .param("buildingId", String.valueOf(buildingId))
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk()).andReturn();
        JsonNode room = body(roomList).path("data").path("list").get(0);
        assertThat(room.path("communityId").asLong()).isEqualTo(2L);
        assertThat(room.path("communityName").asText()).isEqualTo("翠湖雅苑");

        // 移入小区 2 后，改为小区 2 已有名称「1号楼」→ 409
        mockMvc.perform(put("/api/buildings/" + buildingId)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("name", "1号楼"))))
                .andExpect(status().isConflict());

        // 校验与不存在
        expectBuildingUpdateBadRequest(buildingId, map("floors", 0));
        expectBuildingUpdateBadRequest(buildingId, map("communityId", 99999));
        mockMvc.perform(put("/api/buildings/99999")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("name", "不存在"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("楼栋不存在"));
        mockMvc.perform(put("/api/buildings/" + buildingId)
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("name", "越权"))))
                .andExpect(status().isForbidden());

        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "修改楼栋").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(buildingId))).isNotNull();
    }

    @Test
    void buildingDeleteRejectsRoomsAndReferencesAndSucceedsWhenUnreferenced() throws Exception {
        mockMvc.perform(delete("/api/buildings/1").header("Authorization", bearer("staff1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("该楼栋下存在房屋，无法删除"));
        mockMvc.perform(delete("/api/buildings/1").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden());

        long emptyId = createBuilding(1, "B7", "7号楼", 6, 12);
        mockMvc.perform(delete("/api/buildings/" + emptyId).header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
        mockMvc.perform(delete("/api/buildings/" + emptyId).header("Authorization", bearer("staff1")))
                .andExpect(status().isNotFound());

        // 无房屋但被大修基金台账引用 → 409（数据库外键兜底）
        long fundedId = createBuilding(1, "B6", "6号楼", 6, 12);
        jdbcTemplate.update("INSERT INTO fund_accounts (community_id, building_id, deposit_total, expenditure_total, balance) "
                + "VALUES (1, ?, 0, 0, 0)", fundedId);
        mockMvc.perform(delete("/api/buildings/" + fundedId).header("Authorization", bearer("staff1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));

        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "删除楼栋").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(emptyId))).isNotNull();
    }

    // ---------------------------------------------------------------- helpers

    private long createCommunity(String code, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/communities")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("code", code, "name", name, "address", "测试地址"))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("id").asLong();
    }

    private long createBuilding(long communityId, String code, String name, int floors, int totalUnits)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/buildings")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("communityId", communityId, "code", code, "name", name,
                                "floors", floors, "totalUnits", totalUnits))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("id").asLong();
    }

    private long createRoom(long buildingId, String roomNo, String area, Long ownerUserId, String occupancy)
            throws Exception {
        Map<String, Object> req = map("buildingId", buildingId, "roomNo", roomNo, "area", new java.math.BigDecimal(area));
        if (ownerUserId != null) {
            req.put("ownerUserId", ownerUserId);
        }
        if (occupancy != null) {
            req.put("occupancyStatus", occupancy);
        }
        MvcResult result = mockMvc.perform(post("/api/rooms")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("id").asLong();
    }

    private JsonNode buildings(String user, String keyword, Long communityId) throws Exception {
        var builder = get("/api/buildings").header("Authorization", bearer(user));
        if (keyword != null) {
            builder = builder.param("keyword", keyword);
        }
        if (communityId != null) {
            builder = builder.param("communityId", String.valueOf(communityId));
        }
        MvcResult result = mockMvc.perform(builder).andExpect(status().isOk()).andReturn();
        return body(result).path("data");
    }

    private void expectBuildingBadRequest(Map<String, Object> req) throws Exception {
        mockMvc.perform(post("/api/buildings")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    private void expectBuildingUpdateBadRequest(long id, Map<String, Object> req) throws Exception {
        mockMvc.perform(put("/api/buildings/" + id)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    private List<Long> idsOf(JsonNode array) {
        List<Long> ids = new ArrayList<>();
        if (array != null && array.isArray()) {
            array.forEach(node -> ids.add(node.path("id").asLong()));
        }
        return ids;
    }

    private JsonNode findByField(JsonNode array, String field, String expected) {
        if (array == null || !array.isArray()) {
            return null;
        }
        for (JsonNode node : array) {
            if (expected.equals(node.path(field).asText())) {
                return node;
            }
        }
        return null;
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
