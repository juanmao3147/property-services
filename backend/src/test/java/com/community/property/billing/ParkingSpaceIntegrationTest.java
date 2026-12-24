package com.community.property.billing;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 停车位：列表/关键字、CRUD、同小区唯一、删除有账单 409、权限与审计。
 */
@Transactional
class ParkingSpaceIntegrationTest extends BillingTestSupport {

    @Test
    void listSupportsFiltersKeywordAndPermissions() throws Exception {
        JsonNode list = dataOf(getAs("staff1", "/api/parking-spaces", 200));
        assertThat(list.size()).isEqualTo(3);

        JsonNode space1 = null;
        for (JsonNode item : list) {
            if (item.path("id").asLong() == 1L) {
                space1 = item;
            }
        }
        assertThat(space1).isNotNull();
        assertThat(space1.path("communityId").asLong()).isEqualTo(1L);
        assertThat(space1.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(space1.path("buildingId").asLong()).isEqualTo(1L);
        assertThat(space1.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(space1.path("spaceNo").asText()).isEqualTo("B1-001");
        assertThat(space1.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(space1.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(space1.path("plateNumber").asText()).isEqualTo("沪A·D12345");
        assertThat(space1.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(space1.path("createdAt").asText()).isNotBlank();
        assertThat(space1.path("updatedAt").asText()).isNotBlank();

        JsonNode community2 = dataOf(getAs("staff1", "/api/parking-spaces", 200, "communityId", "2"));
        assertThat(community2.size()).isEqualTo(1);
        assertThat(community2.get(0).path("spaceNo").asText()).isEqualTo("A-021");
        assertThat(community2.get(0).path("ownerName").asText()).isEqualTo("周舟");

        // keyword 匹配 spaceNo / 车牌 / 业主姓名
        assertThat(dataOf(getAs("staff1", "/api/parking-spaces", 200, "keyword", "B1-001")).size()).isEqualTo(1);
        assertThat(dataOf(getAs("staff1", "/api/parking-spaces", 200, "keyword", "沪B")).size()).isEqualTo(1);
        assertThat(dataOf(getAs("staff1", "/api/parking-spaces", 200, "keyword", "周舟")).size()).isEqualTo(1);
        assertThat(dataOf(getAs("staff1", "/api/parking-spaces", 200, "keyword", "B2-018")).size()).isEqualTo(1);
        assertThat(dataOf(getAs("staff1", "/api/parking-spaces", 200, "keyword", "不存在xyz")).size()).isZero();
        // keyword + communityId 组合
        assertThat(dataOf(getAs("staff1", "/api/parking-spaces", 200,
                "communityId", "1", "keyword", "林悦")).size()).isEqualTo(1);

        assertThat(dataOf(getAs("admin", "/api/parking-spaces", 200)).size()).isEqualTo(3);
        assertThat(dataOf(getAs("staff2", "/api/parking-spaces", 200)).size()).isEqualTo(3);
        getAs("owner1", "/api/parking-spaces", 403);
        getAs(null, "/api/parking-spaces", 401);
    }

    @Test
    void createUpdateDeleteLifecycleWithAudit() throws Exception {
        int createAuditBefore = auditCount("新增停车位", "停车位");
        JsonNode created = dataOf(postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1,
                "buildingId", 1,
                "spaceNo", "B1-099",
                "ownerUserId", 4,
                "plateNumber", "沪A·T99999"), 200));
        long id = created.path("id").asLong();
        assertThat(id).isPositive();
        assertThat(created.path("communityId").asLong()).isEqualTo(1L);
        assertThat(created.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(created.path("buildingId").asLong()).isEqualTo(1L);
        assertThat(created.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(created.path("spaceNo").asText()).isEqualTo("B1-099");
        assertThat(created.path("ownerUserId").asLong()).isEqualTo(4L);
        assertThat(created.path("ownerName").asText()).isEqualTo("陈晨");
        assertThat(created.path("plateNumber").asText()).isEqualTo("沪A·T99999");
        assertThat(created.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(created.path("createdAt").asText()).isNotBlank();

        assertThat(auditCount("新增停车位", "停车位")).isEqualTo(createAuditBefore + 1);
        assertThat(auditCountByResource("新增停车位", "停车位", String.valueOf(id))).isEqualTo(1);

        // 同小区 spaceNo 唯一（换楼栋也不行）→ 409
        MvcResult duplicate = postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "buildingId", 2, "spaceNo", "B1-099", "ownerUserId", 5), 409);
        assertThat(messageOf(duplicate)).contains("已存在");
        // 不同小区允许相同 spaceNo
        JsonNode otherCommunity = dataOf(postAs("staff1", "/api/parking-spaces", map(
                "communityId", 2, "buildingId", 4, "spaceNo", "B1-099", "ownerUserId", 6), 200));
        assertThat(otherCommunity.path("communityName").asText()).isEqualTo("翠湖雅苑");

        // 修改：变更编号/楼栋/业主/车牌/状态
        int updateAuditBefore = auditCount("修改停车位", "停车位");
        JsonNode updated = dataOf(putAs("staff1", "/api/parking-spaces/" + id, map(
                "communityId", 1,
                "buildingId", 2,
                "spaceNo", "B1-100",
                "ownerUserId", 5,
                "plateNumber", "沪A·T88888",
                "status", "INACTIVE"), 200));
        assertThat(updated.path("id").asLong()).isEqualTo(id);
        assertThat(updated.path("buildingId").asLong()).isEqualTo(2L);
        assertThat(updated.path("buildingName").asText()).isEqualTo("2号楼");
        assertThat(updated.path("spaceNo").asText()).isEqualTo("B1-100");
        assertThat(updated.path("ownerUserId").asLong()).isEqualTo(5L);
        assertThat(updated.path("ownerName").asText()).isEqualTo("林悦");
        assertThat(updated.path("plateNumber").asText()).isEqualTo("沪A·T88888");
        assertThat(updated.path("status").asText()).isEqualTo("INACTIVE");
        assertThat(auditCount("修改停车位", "停车位")).isEqualTo(updateAuditBefore + 1);
        assertThat(auditCountByResource("修改停车位", "停车位", String.valueOf(id))).isEqualTo(1);

        // 修改为同小区已存在编号 → 409
        putAs("staff1", "/api/parking-spaces/" + id, map(
                "communityId", 1, "buildingId", 1, "spaceNo", "B1-001", "ownerUserId", 4), 409);
        // 修改不存在停车位 → 404
        putAs("staff1", "/api/parking-spaces/999999", map(
                "communityId", 1, "spaceNo", "X-001"), 404);

        // 未产生账单的新停车位可删除
        int deleteAuditBefore = auditCount("删除停车位", "停车位");
        MvcResult deleted = deleteAs("staff1", "/api/parking-spaces/" + id, 200);
        assertThat(body(deleted).path("data").isNull()).isTrue();
        assertThat(auditCount("删除停车位", "停车位")).isEqualTo(deleteAuditBefore + 1);
        assertThat(auditCountByResource("删除停车位", "停车位", String.valueOf(id))).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM parking_spaces WHERE id = ?", id)).isZero();

        // 删除不存在停车位 → 404
        deleteAs("staff1", "/api/parking-spaces/999999", 404);
    }

    @Test
    void deleteWithBillsReturns409() throws Exception {
        int bills = count("SELECT COUNT(*) FROM bills WHERE parking_space_id = 1");
        assertThat(bills).isGreaterThan(0);

        MvcResult conflict = deleteAs("staff1", "/api/parking-spaces/1", 409);
        assertThat(messageOf(conflict)).contains("账单");
        assertThat(count("SELECT COUNT(*) FROM parking_spaces WHERE id = 1")).isEqualTo(1);
        getAs("staff1", "/api/parking-spaces", 200);
        assertThat(dataOf(getAs("staff1", "/api/parking-spaces", 200)).size()).isEqualTo(3);
        // 即使停车位为 INACTIVE，只要存在账单就不可删
        jdbcTemplate.update("UPDATE parking_spaces SET status = 'INACTIVE' WHERE id = 1");
        deleteAs("staff1", "/api/parking-spaces/1", 409);
    }

    @Test
    void rejectsInvalidPayloadsAndPermissions() throws Exception {
        // 楼栋不属于所选小区
        MvcResult mismatch = postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "buildingId", 4, "spaceNo", "X-101"), 400);
        assertThat(messageOf(mismatch)).contains("楼栋");
        // 楼栋不存在
        postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "buildingId", 999999, "spaceNo", "X-102"), 400);
        // 业主不存在
        MvcResult noOwner = postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "spaceNo", "X-103", "ownerUserId", 999999), 400);
        assertThat(messageOf(noOwner)).contains("业主");
        // 业主已停用
        jdbcTemplate.update("UPDATE users SET status = 0 WHERE id = 5");
        postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "spaceNo", "X-104", "ownerUserId", 5), 400);
        jdbcTemplate.update("UPDATE users SET status = 1 WHERE id = 5");
        // 小区不存在
        postAs("staff1", "/api/parking-spaces", map(
                "communityId", 999999, "spaceNo", "X-105"), 400);
        // 编号为空 / 状态非法
        postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "spaceNo", " "), 400);
        postAs("staff1", "/api/parking-spaces", map(
                "communityId", 1, "spaceNo", "X-106", "status", "BROKEN"), 400);

        // 校验失败未写入
        assertThat(count("SELECT COUNT(*) FROM parking_spaces WHERE space_no LIKE 'X-1%'")).isZero();

        // OWNER 不可维护停车位
        postAs("owner1", "/api/parking-spaces", map(
                "communityId", 1, "spaceNo", "X-107"), 403);
        putAs("owner1", "/api/parking-spaces/1", map(
                "communityId", 1, "spaceNo", "B1-001"), 403);
        deleteAs("owner1", "/api/parking-spaces/1", 403);
        deleteAs(null, "/api/parking-spaces/1", 401);
    }
}
