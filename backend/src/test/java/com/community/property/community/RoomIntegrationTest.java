package com.community.property.community;

import com.community.property.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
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
 * 房屋接口集成测试（docs/API.md 第 4.3 节），含 /api/rooms/mine 与删除冲突。
 */
@Transactional
class RoomIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void roomListRequiresStaffOrAdminAndSupportsFiltersPagingAndOrdering() throws Exception {
        mockMvc.perform(get("/api/rooms"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/rooms").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(get("/api/rooms").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(10))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.pages").value(1));
        mockMvc.perform(get("/api/rooms").header("Authorization", bearer("admin")))
                .andExpect(status().isOk());

        // 默认按创建时间倒序；种子同一时间创建，按 id 倒序
        JsonNode firstPage = roomPage("staff1");
        assertThat(firstPage.path("list").size()).isEqualTo(10);
        assertThat(firstPage.path("list").get(0).path("id").asLong()).isEqualTo(10L);
        assertThat(idsOf(firstPage.path("list"))).containsExactly(10L, 9L, 8L, 7L, 6L, 5L, 4L, 3L, 2L, 1L);

        // 分页
        JsonNode page2 = roomPage("staff1", "page", "2", "size", "3");
        assertThat(page2.path("total").asLong()).isEqualTo(10L);
        assertThat(page2.path("page").asInt()).isEqualTo(2);
        assertThat(page2.path("size").asInt()).isEqualTo(3);
        assertThat(page2.path("pages").asInt()).isEqualTo(4);
        assertThat(idsOf(page2.path("list"))).containsExactly(7L, 6L, 5L);
        JsonNode page4 = roomPage("staff1", "page", "4", "size", "3");
        assertThat(idsOf(page4.path("list"))).containsExactly(1L);
        JsonNode page5 = roomPage("staff1", "page", "5", "size", "3");
        assertThat(page5.path("list").size()).isZero();
        assertThat(page5.path("total").asLong()).isEqualTo(10L);
        // size 上限 100
        JsonNode clamped = roomPage("staff1", "size", "1000");
        assertThat(clamped.path("size").asInt()).isEqualTo(100);

        // 单条 VO 全字段（房屋 1）
        JsonNode matched101 = roomPage("staff1", "keyword", "1-101").path("list");
        assertThat(idsOf(matched101)).containsExactly(8L, 1L);
        JsonNode room1 = findByField(matched101, "id", "1");
        assertThat(room1).isNotNull();
        assertThat(room1.path("id").asLong()).isEqualTo(1L);
        assertThat(room1.path("communityId").asLong()).isEqualTo(1L);
        assertThat(room1.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(room1.path("buildingId").asLong()).isEqualTo(1L);
        assertThat(room1.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(room1.path("roomNo").asText()).isEqualTo("1-101");
        assertThat(room1.path("area").decimalValue()).isEqualByComparingTo("89.50");
        assertThat(room1.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(room1.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(room1.path("ownerPhone").asText()).isEqualTo("13800000011");
        assertThat(room1.path("occupancyStatus").asText()).isEqualTo("OCCUPIED");
        assertThat(room1.path("occupancyLabel").asText()).isEqualTo("已入住");
        assertThat(room1.path("createdAt").asText()).isNotBlank();
        assertThat(room1.path("updatedAt").asText()).isNotBlank();

        // 空置房屋：owner 相关字段为 null
        JsonNode vacant = roomPage("staff1", "keyword", "1-201").path("list").get(0);
        assertThat(vacant.path("id").asLong()).isEqualTo(3L);
        assertThat(vacant.path("ownerUserId").isNull()).isTrue();
        assertThat(vacant.path("ownerName").isNull()).isTrue();
        assertThat(vacant.path("ownerPhone").isNull()).isTrue();
        assertThat(vacant.path("occupancyStatus").asText()).isEqualTo("VACANT");
        assertThat(vacant.path("occupancyLabel").asText()).isEqualTo("空置");

        // 筛选：communityId / buildingId / ownerUserId / occupancyStatus
        assertThat(idsOf(roomPage("staff1", "communityId", "2").path("list"))).containsExactly(10L, 9L, 8L);
        assertThat(idsOf(roomPage("staff1", "buildingId", "1").path("list"))).containsExactly(4L, 3L, 2L, 1L);
        assertThat(idsOf(roomPage("staff1", "ownerUserId", "4").path("list"))).containsExactly(6L, 4L, 1L);
        assertThat(idsOf(roomPage("staff1", "occupancyStatus", "VACANT").path("list"))).containsExactly(10L, 3L);
        assertThat(idsOf(roomPage("staff1", "occupancyStatus", "RENOVATING").path("list"))).containsExactly(7L);
        assertThat(idsOf(roomPage("staff1", "occupancyStatus", "OCCUPIED").path("list")))
                .containsExactly(9L, 8L, 6L, 5L, 4L, 2L, 1L);
        assertThat(idsOf(roomPage("staff1", "communityId", "1", "buildingId", "2",
                "occupancyStatus", "OCCUPIED").path("list"))).containsExactly(6L, 5L);

        // keyword 匹配 roomNo / 业主姓名 / 手机号
        assertThat(idsOf(roomPage("staff1", "keyword", "1-101").path("list"))).containsExactly(8L, 1L);
        assertThat(idsOf(roomPage("staff1", "keyword", "陈晨").path("list"))).containsExactly(6L, 4L, 1L);
        assertThat(idsOf(roomPage("staff1", "keyword", "13800000012").path("list"))).containsExactly(5L, 2L);
        assertThat(idsOf(roomPage("staff1", "keyword", "2-1").path("list"))).containsExactly(10L, 6L, 5L);
        assertThat(idsOf(roomPage("staff1", "keyword", "查无此人").path("list"))).isEmpty();
        // 不存在小区过滤返回空分页
        JsonNode empty = roomPage("staff1", "communityId", "99999");
        assertThat(empty.path("total").asLong()).isZero();
        assertThat(empty.path("list").size()).isZero();
    }

    @Test
    void roomsMineReturnsOnlyCurrentUsersRoomsSortedById() throws Exception {
        mockMvc.perform(get("/api/rooms/mine")).andExpect(status().isUnauthorized());

        JsonNode owner1 = body(mockMvc.perform(get("/api/rooms/mine")
                        .header("Authorization", bearer("owner1")))
                .andExpect(status().isOk()).andReturn()).path("data");
        assertThat(idsOf(owner1)).containsExactly(1L, 4L, 6L);
        for (JsonNode room : owner1) {
            assertThat(room.path("ownerUserId").asLong()).isEqualTo(4L);
            assertThat(room.path("ownerName").asText()).isEqualTo("陈晨");
            assertThat(room.path("communityId").asLong()).isEqualTo(1L);
        }
        assertThat(owner1.get(0).path("occupancyLabel").asText()).isEqualTo("已入住");

        JsonNode owner2 = body(mockMvc.perform(get("/api/rooms/mine")
                        .header("Authorization", bearer("owner2")))
                .andExpect(status().isOk()).andReturn()).path("data");
        assertThat(idsOf(owner2)).containsExactly(2L, 5L);
        assertThat(owner2.get(0).path("ownerName").asText()).isEqualTo("林悦");

        JsonNode owner3 = body(mockMvc.perform(get("/api/rooms/mine")
                        .header("Authorization", bearer("owner3")))
                .andExpect(status().isOk()).andReturn()).path("data");
        assertThat(idsOf(owner3)).containsExactly(8L, 9L);

        // 非业主账号（STAFF/ADMIN）名下无房屋 → 空数组
        for (String user : List.of("admin", "staff1")) {
            MvcResult result = mockMvc.perform(get("/api/rooms/mine")
                            .header("Authorization", bearer(user)))
                    .andExpect(status().isOk()).andReturn();
            assertThat(body(result).path("data").size()).isZero();
        }
    }

    @Test
    void roomCreateDerivesCommunityAndValidatesOwnerAreaAndUniqueness() throws Exception {
        // 未传 occupancyStatus 默认 OCCUPIED；community 由楼栋（community 2）推导，
        // 即使请求中夹带 communityId 也不被信任。
        Map<String, Object> req = map(
                "buildingId", 4,
                "roomNo", "1-103",
                "area", new BigDecimal("99.50"),
                "ownerUserId", 6,
                "communityId", 1);
        mockMvc.perform(post("/api/rooms")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isForbidden());

        MvcResult result = mockMvc.perform(post("/api/rooms")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode created = body(result).path("data");
        long id = created.path("id").asLong();
        assertThat(id).isPositive();
        assertThat(created.path("communityId").asLong()).isEqualTo(2L);
        assertThat(created.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(created.path("buildingId").asLong()).isEqualTo(4L);
        assertThat(created.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(created.path("roomNo").asText()).isEqualTo("1-103");
        assertThat(created.path("area").decimalValue()).isEqualByComparingTo("99.50");
        assertThat(created.path("ownerUserId").asLong()).isEqualTo(6L);
        assertThat(created.path("ownerName").asText()).isEqualTo("周舟");
        assertThat(created.path("ownerPhone").asText()).isEqualTo("13800000013");
        assertThat(created.path("occupancyStatus").asText()).isEqualTo("OCCUPIED");
        assertThat(created.path("occupancyLabel").asText()).isEqualTo("已入住");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT community_id FROM rooms WHERE id = ?", Long.class, id)).isEqualTo(2L);

        // 最小请求：owner 为 null，可指定装修中；房号首尾空格被 trim
        MvcResult minimal = mockMvc.perform(post("/api/rooms")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("buildingId", 1, "roomNo", "  1-103  ",
                                "area", new BigDecimal("55.00"), "occupancyStatus", "RENOVATING"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode minimalRoom = body(minimal).path("data");
        assertThat(minimalRoom.path("communityId").asLong()).isEqualTo(1L);
        assertThat(minimalRoom.path("roomNo").asText()).isEqualTo("1-103");
        assertThat(minimalRoom.path("ownerUserId").isNull()).isTrue();
        assertThat(minimalRoom.path("occupancyStatus").asText()).isEqualTo("RENOVATING");
        assertThat(minimalRoom.path("occupancyLabel").asText()).isEqualTo("装修中");

        // 同一楼栋房号唯一
        mockMvc.perform(post("/api/rooms")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("buildingId", 4, "roomNo", "1-101", "area", 100))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("该楼栋下房号已存在"));
        // 不同楼栋可以重名
        mockMvc.perform(post("/api/rooms")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("buildingId", 2, "roomNo", "1-101", "area", 100))))
                .andExpect(status().isOk());

        // 禁用用户不能作为业主
        long disabledUserId = createDisabledOwner("disabledowner");
        // 业主不存在
        expectRoomCreateBadRequest(map("buildingId", 1, "roomNo", "E-001", "area", 50, "ownerUserId", 99999));
        expectRoomCreateBadRequest(map("buildingId", 1, "roomNo", "E-002", "area", 50, "ownerUserId", disabledUserId));
        // 面积必须 > 0
        expectRoomCreateBadRequest(map("buildingId", 1, "roomNo", "E-003", "area", 0));
        expectRoomCreateBadRequest(map("buildingId", 1, "roomNo", "E-004", "area", -10));
        expectRoomCreateBadRequest(map("buildingId", 1, "roomNo", "E-005"));
        expectRoomCreateBadRequest(map("buildingId", 1, "roomNo", "E-006", "area", 88.555));
        // 房号/楼栋/入住状态
        expectRoomCreateBadRequest(map("buildingId", 1, "roomNo", "  ", "area", 50));
        expectRoomCreateBadRequest(map("buildingId", 1, "area", 50));
        expectRoomCreateBadRequest(map("roomNo", "E-007", "area", 50));
        expectRoomCreateBadRequest(map("buildingId", 99999, "roomNo", "E-008", "area", 50));
        expectRoomCreateBadRequest(map("buildingId", 1, "roomNo", "E-009", "area", 50,
                "occupancyStatus", "UNKNOWN"));

        // 审计
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "新增房屋").param("resourceType", "房屋").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(id))).isNotNull();
    }

    @Test
    void roomUpdateChangesBuildingOwnerAreaStatusAndValidates() throws Exception {
        long id = createRoom(1, "9-001", "50.00", 4L, "OCCUPIED");

        // 全量更新：换楼栋、换业主、改面积、改状态
        Map<String, Object> full = map(
                "buildingId", 2,
                "roomNo", "9-001",
                "area", new BigDecimal("66.66"),
                "ownerUserId", 5,
                "occupancyStatus", "RENOVATING");
        MvcResult result = mockMvc.perform(put("/api/rooms/" + id)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(full)))
                .andExpect(status().isOk()).andReturn();
        JsonNode updated = body(result).path("data");
        assertThat(updated.path("id").asLong()).isEqualTo(id);
        assertThat(updated.path("buildingId").asLong()).isEqualTo(2L);
        assertThat(updated.path("buildingName").asText()).isEqualTo("2号楼");
        assertThat(updated.path("communityId").asLong()).isEqualTo(1L);
        assertThat(updated.path("roomNo").asText()).isEqualTo("9-001");
        assertThat(updated.path("area").decimalValue()).isEqualByComparingTo("66.66");
        assertThat(updated.path("ownerUserId").asLong()).isEqualTo(5L);
        assertThat(updated.path("ownerName").asText()).isEqualTo("林悦");
        assertThat(updated.path("ownerPhone").asText()).isEqualTo("13800000012");
        assertThat(updated.path("occupancyStatus").asText()).isEqualTo("RENOVATING");
        assertThat(updated.path("occupancyLabel").asText()).isEqualTo("装修中");

        // 仅传 ownerUserId=null：清空业主，其余字段保持
        MvcResult cleared = mockMvc.perform(put("/api/rooms/" + id)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("ownerUserId", null))))
                .andExpect(status().isOk()).andReturn();
        JsonNode clearedRoom = body(cleared).path("data");
        assertThat(clearedRoom.path("ownerUserId").isNull()).isTrue();
        assertThat(clearedRoom.path("ownerName").isNull()).isTrue();
        assertThat(clearedRoom.path("ownerPhone").isNull()).isTrue();
        assertThat(clearedRoom.path("buildingId").asLong()).isEqualTo(2L);
        assertThat(clearedRoom.path("roomNo").asText()).isEqualTo("9-001");
        assertThat(clearedRoom.path("area").decimalValue()).isEqualByComparingTo("66.66");
        assertThat(clearedRoom.path("occupancyStatus").asText()).isEqualTo("RENOVATING");

        // 局部更新面积与状态
        MvcResult partial = mockMvc.perform(put("/api/rooms/" + id)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("area", new BigDecimal("70.5"), "occupancyStatus", "VACANT"))))
                .andExpect(status().isOk()).andReturn();
        JsonNode partialRoom = body(partial).path("data");
        assertThat(partialRoom.path("area").decimalValue()).isEqualByComparingTo("70.50");
        assertThat(partialRoom.path("occupancyStatus").asText()).isEqualTo("VACANT");
        assertThat(partialRoom.path("occupancyLabel").asText()).isEqualTo("空置");
        assertThat(partialRoom.path("roomNo").asText()).isEqualTo("9-001");

        // 同楼栋房号冲突
        createRoom(2, "9-002", "60.00", null, null);
        mockMvc.perform(put("/api/rooms/" + id)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("roomNo", "9-002"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("该楼栋下房号已存在"));

        // 换到小区 2 的楼栋 → community 重新由楼栋推导
        MvcResult moved = mockMvc.perform(put("/api/rooms/" + id)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("buildingId", 4, "roomNo", "9-003"))))
                .andExpect(status().isOk()).andReturn();
        JsonNode movedRoom = body(moved).path("data");
        assertThat(movedRoom.path("communityId").asLong()).isEqualTo(2L);
        assertThat(movedRoom.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(movedRoom.path("buildingId").asLong()).isEqualTo(4L);
        assertThat(movedRoom.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(movedRoom.path("roomNo").asText()).isEqualTo("9-003");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT community_id FROM rooms WHERE id = ?", Long.class, id)).isEqualTo(2L);

        // 校验失败
        long disabledUserId = createDisabledOwner("disabledowner2");
        expectRoomUpdateBadRequest(id, map("area", 0));
        expectRoomUpdateBadRequest(id, map("occupancyStatus", "BAD"));
        expectRoomUpdateBadRequest(id, map("ownerUserId", 99999));
        expectRoomUpdateBadRequest(id, map("ownerUserId", disabledUserId));
        expectRoomUpdateBadRequest(id, map("buildingId", 99999));
        expectRoomUpdateBadRequest(id, map("roomNo", "  "));
        // 越权与不存在
        mockMvc.perform(put("/api/rooms/" + id)
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("area", 80))))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/rooms/99999")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("area", 80))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("房屋不存在"));

        // 审计
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "修改房屋").param("resourceType", "房屋").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(id))).isNotNull();
    }

    @Test
    void roomDeleteRejectsRepairAppealOrBillReferencesAndDeletesUnreferencedRoom() throws Exception {
        // 种子房屋 1 同时被报修/诉求/账单引用 → 409
        mockMvc.perform(delete("/api/rooms/1").header("Authorization", bearer("staff1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("该房屋存在关联的报修、诉求或账单，无法删除"));
        mockMvc.perform(delete("/api/rooms/1").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/rooms/5").header("Authorization", bearer("staff1")))
                .andExpect(status().isConflict());

        // 未被引用的种子房屋 10（空置）可删除
        mockMvc.perform(delete("/api/rooms/10").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
        mockMvc.perform(delete("/api/rooms/10").header("Authorization", bearer("staff1")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("房屋不存在"));

        // 仅有报修引用 → 409
        long repairRoomId = createRoom(1, "R-001", "40.00", 4L, "OCCUPIED");
        jdbcTemplate.update("INSERT INTO repair_orders (order_no, community_id, building_id, room_id, owner_user_id, "
                        + "category, title, description, contact_name, contact_phone, accept_deadline) "
                        + "VALUES ('RPTEST0001', 1, 1, ?, 4, '其他', '测试报修', '测试', '陈晨', '13800000011', NOW())",
                repairRoomId);
        mockMvc.perform(delete("/api/rooms/" + repairRoomId).header("Authorization", bearer("staff1")))
                .andExpect(status().isConflict());

        // 仅有诉求引用 → 409
        long appealRoomId = createRoom(1, "A-001", "41.00", 4L, "OCCUPIED");
        jdbcTemplate.update("INSERT INTO appeals (appeal_no, community_id, building_id, room_id, owner_user_id, type, "
                        + "category, title, content, contact_phone, status) "
                        + "VALUES ('APTEST0001', 1, 1, ?, 4, 'APPEAL', '其他', '测试诉求', '测试', '13800000011', 'PENDING')",
                appealRoomId);
        mockMvc.perform(delete("/api/rooms/" + appealRoomId).header("Authorization", bearer("staff1")))
                .andExpect(status().isConflict());

        // 仅有账单引用 → 409
        long billRoomId = createRoom(1, "B-001", "42.00", 4L, "OCCUPIED");
        jdbcTemplate.update("INSERT INTO bills (bill_no, community_id, owner_user_id, room_id, fee_type, period, "
                        + "amount, due_date, status, source_key) "
                        + "VALUES ('BLTEST0001', 1, 4, ?, 'PROPERTY', '2026-01', 10.00, '2026-01-31', 'UNPAID', ?)",
                billRoomId, "PROPERTY:" + billRoomId + ":2026-01");
        mockMvc.perform(delete("/api/rooms/" + billRoomId).header("Authorization", bearer("staff1")))
                .andExpect(status().isConflict());

        // 全新未引用房屋可删除
        long deletableId = createRoom(2, "D-001", "30.00", null, "VACANT");
        mockMvc.perform(delete("/api/rooms/" + deletableId).header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rooms WHERE id = ?", Integer.class, deletableId)).isZero();

        // 审计
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "删除房屋").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(deletableId))).isNotNull();
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", "10")).isNotNull();
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode roomPage(String user, String... params) throws Exception {
        var builder = get("/api/rooms").header("Authorization", bearer(user));
        for (int i = 0; i + 1 < params.length; i += 2) {
            builder = builder.param(params[i], params[i + 1]);
        }
        MvcResult result = mockMvc.perform(builder).andExpect(status().isOk()).andReturn();
        return body(result).path("data");
    }

    private long createRoom(long buildingId, String roomNo, String area, Long ownerUserId, String occupancy)
            throws Exception {
        Map<String, Object> req = map("buildingId", buildingId, "roomNo", roomNo,
                "area", new BigDecimal(area));
        if (ownerUserId != null) {
            req.put("ownerUserId", ownerUserId);
        }
        if (occupancy != null) {
            req.put("occupancyStatus", occupancy);
        }
        MvcResult result = mockMvc.perform(post("/api/rooms")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk()).andReturn();
        return body(result).path("data").path("id").asLong();
    }

    private long createDisabledOwner(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map(
                                "username", username,
                                "password", "Prop@123",
                                "realName", "停用业主",
                                "roleCodes", List.of("OWNER"),
                                "status", 0))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("id").asLong();
    }

    private void expectRoomCreateBadRequest(Map<String, Object> req) throws Exception {
        mockMvc.perform(post("/api/rooms")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    private void expectRoomUpdateBadRequest(long id, Map<String, Object> req) throws Exception {
        mockMvc.perform(put("/api/rooms/" + id)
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
