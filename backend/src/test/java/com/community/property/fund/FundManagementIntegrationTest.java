package com.community.property.fund;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 大修基金管理端查询：缴存/支出分页、排序、communityId/buildingId/keyword 过滤与 RBAC。
 */
@Transactional
class FundManagementIntegrationTest extends FundTestSupport {

    @Test
    void depositsArePagedAndOrderedByDateThenIdDesc() throws Exception {
        JsonNode page = getOk("/api/fund/deposits", "staff1");
        assertThat(page.path("total").asLong()).isEqualTo(9L);
        assertThat(page.path("page").asInt()).isEqualTo(1);
        assertThat(page.path("size").asInt()).isEqualTo(10);
        assertThat(page.path("pages").asInt()).isEqualTo(1);
        assertThat(ids(page.path("list"), "id")).containsExactly(8L, 3L, 9L, 5L, 6L, 2L, 4L, 1L, 7L);

        JsonNode first = page.path("list").get(0);
        assertThat(first.path("communityId").asLong()).isEqualTo(2L);
        assertThat(first.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(first.path("buildingId").asLong()).isEqualTo(4L);
        assertThat(first.path("buildingName").asText()).isEqualTo("1号楼");
        assertThat(first.path("depositorName").asText()).isEqualTo("周舟");
        assertThat(first.path("roomNo").asText()).isEqualTo("1-102");
        assertMoney(first.path("amount"), "70000.00");
        assertDate(first.path("depositDate").asText());
        assertThat(first.path("voucherNo").asText()).isEqualTo("FD-2026-008");
        assertThat(first.path("remark").asText()).isEqualTo("住宅专项维修资金续缴");
        assertThat(first.path("createdByName").asText()).isEqualTo("李强");
        assertThat(first.path("createdAt").asText()).isNotEmpty();
        // 列表按 depositDate DESC, id DESC，全字段完整
        assertThat(page.path("list").get(7).path("id").asLong()).isEqualTo(1L);
        assertThat(page.path("list").get(7).path("createdByName").asText()).isEqualTo("张敏");

        JsonNode second = getOk("/api/fund/deposits", "staff1", "page", "2", "size", "4");
        assertThat(second.path("total").asLong()).isEqualTo(9L);
        assertThat(second.path("page").asInt()).isEqualTo(2);
        assertThat(second.path("size").asInt()).isEqualTo(4);
        assertThat(second.path("pages").asInt()).isEqualTo(3);
        assertThat(ids(second.path("list"), "id")).containsExactly(6L, 2L, 4L, 1L);

        JsonNode third = getOk("/api/fund/deposits", "staff1", "page", "3", "size", "4");
        assertThat(ids(third.path("list"), "id")).containsExactly(7L);
        assertThat(third.path("pages").asInt()).isEqualTo(3);

        // size 上限 100；非法 page/size 归一化为默认值
        JsonNode clamped = getOk("/api/fund/deposits", "staff1", "size", "1000");
        assertThat(clamped.path("size").asInt()).isEqualTo(100);
        assertThat(clamped.path("list").size()).isEqualTo(9);

        JsonNode defaults = getOk("/api/fund/deposits", "staff1", "page", "0", "size", "0");
        assertThat(defaults.path("page").asInt()).isEqualTo(1);
        assertThat(defaults.path("size").asInt()).isEqualTo(10);
        assertThat(defaults.path("total").asLong()).isEqualTo(9L);

        // 管理员同样可访问
        assertThat(getOk("/api/fund/deposits", "admin").path("total").asLong()).isEqualTo(9L);
    }

    @Test
    void depositsSupportCommunityBuildingAndKeywordFilters() throws Exception {
        JsonNode byCommunity = getOk("/api/fund/deposits", "staff1", "communityId", "1");
        assertThat(byCommunity.path("total").asLong()).isEqualTo(6L);
        assertThat(ids(byCommunity.path("list"), "id")).containsExactly(3L, 5L, 6L, 2L, 4L, 1L);
        byCommunity.path("list").forEach(d -> assertThat(d.path("communityId").asLong()).isEqualTo(1L));

        JsonNode byBuilding = getOk("/api/fund/deposits", "staff1", "buildingId", "2");
        assertThat(byBuilding.path("total").asLong()).isEqualTo(2L);
        assertThat(ids(byBuilding.path("list"), "id")).containsExactly(5L, 4L);
        byBuilding.path("list").forEach(d -> assertThat(d.path("buildingId").asLong()).isEqualTo(2L));

        // keyword 匹配缴存人
        JsonNode byDepositor = getOk("/api/fund/deposits", "staff1", "keyword", "陈晨");
        assertThat(byDepositor.path("total").asLong()).isEqualTo(3L);
        assertThat(ids(byDepositor.path("list"), "id")).containsExactly(3L, 5L, 1L);
        byDepositor.path("list").forEach(d -> assertThat(d.path("depositorName").asText()).isEqualTo("陈晨"));

        // keyword 匹配凭证号
        JsonNode byVoucher = getOk("/api/fund/deposits", "staff1", "keyword", "FD-2026-009");
        assertThat(byVoucher.path("total").asLong()).isEqualTo(1L);
        assertThat(byVoucher.path("list").get(0).path("id").asLong()).isEqualTo(9L);

        // keyword 匹配房号
        JsonNode byRoom = getOk("/api/fund/deposits", "staff1", "keyword", "3-101");
        assertThat(byRoom.path("total").asLong()).isEqualTo(1L);
        assertThat(byRoom.path("list").get(0).path("id").asLong()).isEqualTo(6L);

        // 组合过滤
        JsonNode combined = getOk("/api/fund/deposits", "staff1",
                "communityId", "1", "buildingId", "3", "keyword", "物业");
        assertThat(combined.path("total").asLong()).isEqualTo(1L);
        assertThat(combined.path("list").get(0).path("id").asLong()).isEqualTo(6L);

        JsonNode community2AndBuilding4 = getOk("/api/fund/deposits", "staff1",
                "communityId", "2", "buildingId", "4");
        assertThat(community2AndBuilding4.path("total").asLong()).isEqualTo(2L);
        assertThat(ids(community2AndBuilding4.path("list"), "id")).containsExactly(8L, 7L);

        JsonNode none = getOk("/api/fund/deposits", "staff1", "keyword", "不存在的关键字XYZ");
        assertThat(none.path("total").asLong()).isZero();
        assertThat(none.path("list").size()).isZero();
        assertThat(none.path("pages").asInt()).isZero();
    }

    @Test
    void expendituresArePagedOrderedAndFilterable() throws Exception {
        JsonNode page = getOk("/api/fund/expenditures", "staff1");
        assertThat(page.path("total").asLong()).isEqualTo(5L);
        assertThat(page.path("page").asInt()).isEqualTo(1);
        assertThat(page.path("size").asInt()).isEqualTo(10);
        assertThat(page.path("pages").asInt()).isEqualTo(1);
        assertThat(ids(page.path("list"), "id")).containsExactly(5L, 2L, 4L, 3L, 1L);

        JsonNode first = page.path("list").get(0);
        assertThat(first.path("communityId").asLong()).isEqualTo(2L);
        assertThat(first.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(first.path("buildingId").asLong()).isEqualTo(5L);
        assertThat(first.path("buildingName").asText()).isEqualTo("2号楼");
        assertThat(first.path("projectName").asText()).isEqualTo("2号楼楼道照明节能改造");
        assertMoney(first.path("amount"), "18000.00");
        assertDate(first.path("expenseDate").asText());
        assertThat(first.path("supplier").asText()).isEqualTo("杭州亮景照明有限公司");
        assertThat(first.path("description").asText()).contains("雷达感应");
        assertThat(first.path("voucherNo").asText()).isEqualTo("FE-2026-005");
        assertThat(first.path("createdByName").asText()).isEqualTo("李强");
        assertThat(first.path("createdAt").asText()).isNotEmpty();

        JsonNode second = getOk("/api/fund/expenditures", "staff1", "page", "1", "size", "2");
        assertThat(second.path("total").asLong()).isEqualTo(5L);
        assertThat(second.path("pages").asInt()).isEqualTo(3);
        assertThat(second.path("size").asInt()).isEqualTo(2);
        assertThat(ids(second.path("list"), "id")).containsExactly(5L, 2L);

        JsonNode byCommunity = getOk("/api/fund/expenditures", "staff1", "communityId", "1");
        assertThat(byCommunity.path("total").asLong()).isEqualTo(3L);
        assertThat(ids(byCommunity.path("list"), "id")).containsExactly(2L, 3L, 1L);

        JsonNode byBuilding = getOk("/api/fund/expenditures", "staff1", "buildingId", "1");
        assertThat(byBuilding.path("total").asLong()).isEqualTo(2L);
        assertThat(ids(byBuilding.path("list"), "id")).containsExactly(2L, 1L);

        assertThat(ids(getOk("/api/fund/expenditures", "staff1", "keyword", "电梯").path("list"), "id"))
                .containsExactly(1L);
        assertThat(ids(getOk("/api/fund/expenditures", "staff1", "keyword", "消防").path("list"), "id"))
                .containsExactly(2L);
        assertThat(ids(getOk("/api/fund/expenditures", "staff1", "keyword", "浙江宏建").path("list"), "id"))
                .containsExactly(4L);
        assertThat(ids(getOk("/api/fund/expenditures", "staff1", "keyword", "FE-2026-003").path("list"), "id"))
                .containsExactly(3L);
        JsonNode none = getOk("/api/fund/expenditures", "staff1", "keyword", "不存在项目XYZ");
        assertThat(none.path("total").asLong()).isZero();
        assertThat(none.path("list").size()).isZero();

        // 管理员同样可访问
        assertThat(getOk("/api/fund/expenditures", "admin").path("total").asLong()).isEqualTo(5L);
    }

    @Test
    void managementEndpointsRequireStaffOrAdmin() throws Exception {
        String owner = bearer("owner1");

        // 未登录 401，OWNER 403
        for (String url : List.of("/api/fund/deposits", "/api/fund/expenditures")) {
            mockMvc.perform(get(url))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401));
            mockMvc.perform(get(url).header("Authorization", owner))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));
        }

        Map<String, Object> depositBody = validDepositBody(1);
        MvcResult anonDeposit = postJson("/api/fund/deposits", null, depositBody);
        assertThat(anonDeposit.getResponse().getStatus()).isEqualTo(401);
        MvcResult ownerDeposit = postJson("/api/fund/deposits", owner, depositBody);
        assertThat(ownerDeposit.getResponse().getStatus()).isEqualTo(403);
        assertThat(body(ownerDeposit).path("code").asInt()).isEqualTo(403);

        Map<String, Object> expenditureBody = validExpenditureBody(1);
        assertThat(postJson("/api/fund/expenditures", null, expenditureBody).getResponse().getStatus())
                .isEqualTo(401);
        MvcResult ownerExpenditure = postJson("/api/fund/expenditures", owner, expenditureBody);
        assertThat(ownerExpenditure.getResponse().getStatus()).isEqualTo(403);
        assertThat(body(ownerExpenditure).path("code").asInt()).isEqualTo(403);

        mockMvc.perform(post("/api/fund/reconcile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(post("/api/fund/reconcile").header("Authorization", owner))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));

        // 被拒绝的写请求不得产生流水或改动台账
        assertThat(count("SELECT COUNT(*) FROM fund_deposits")).isEqualTo(9L);
        assertThat(count("SELECT COUNT(*) FROM fund_expenditures")).isEqualTo(5L);
        assertAccount(1L, "270000.00", "93000.00", "177000.00");

        // 业主仍可查看公开公示（携带 token 也不影响）
        MvcResult publicResult = mockMvc.perform(get("/api/fund/public").header("Authorization", owner))
                .andExpect(status().isOk())
                .andReturn();
        assertMoney(okData(publicResult).path("summary").path("balance"), "552000.00");
    }
}
