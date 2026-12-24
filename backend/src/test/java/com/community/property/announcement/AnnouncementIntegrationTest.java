package com.community.property.announcement;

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
 * 公告与装修通知接口集成测试（docs/API.md 第 5 节）。
 */
@Transactional
class AnnouncementIntegrationTest extends IntegrationTestSupport {

    private static final String BIZ_TYPE = "ANNOUNCEMENT";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ---------------------------------------------------------------- 列表 / 可见范围

    @Test
    void ownerOnlySeesOwnCommunityPublishedAnnouncementsPinnedFirst() throws Exception {
        mockMvc.perform(get("/api/announcements"))
                .andExpect(status().isUnauthorized());

        // owner1（阳光花园小区）：1、7 置顶 + 2；7 发布时间更晚，排在最前
        JsonNode owner1List = announcementPage("owner1");
        assertThat(idsOf(owner1List.path("list"))).containsExactly(7L, 1L, 2L);
        assertThat(owner1List.path("total").asLong()).isEqualTo(3L);
        for (JsonNode item : owner1List.path("list")) {
            assertThat(item.path("communityId").asLong()).isEqualTo(1L);
            assertThat(item.path("status").asText()).isEqualTo("PUBLISHED");
            assertThat(item.path("statusLabel").asText()).isEqualTo("已发布");
        }
        assertThat(owner1List.path("list").get(0).path("isPinned").asBoolean()).isTrue();
        assertThat(owner1List.path("list").get(1).path("isPinned").asBoolean()).isTrue();
        assertThat(owner1List.path("list").get(2).path("isPinned").asBoolean()).isFalse();

        // owner2 同小区同结果；owner3 只看翠湖雅苑（6 发布时间最新，无置顶）
        assertThat(idsOf(announcementPage("owner2").path("list"))).containsExactly(7L, 1L, 2L);
        JsonNode owner3List = announcementPage("owner3");
        assertThat(idsOf(owner3List.path("list"))).containsExactly(6L, 3L, 4L);
        assertThat(owner3List.path("total").asLong()).isEqualTo(3L);
        assertThat(owner3List.path("list").get(0).path("communityName").asText()).isEqualTo("翠湖雅苑");

        // OWNER 传入他小区 / DRAFT / 不存在的状态均被强制覆盖，仍只返回本小区已发布
        JsonNode bypass = announcementPage("owner1", "communityId", "2", "status", "DRAFT");
        assertThat(idsOf(bypass.path("list"))).containsExactly(7L, 1L, 2L);
        assertThat(bypass.path("total").asLong()).isEqualTo(3L);
        // OWNER 可用 category / keyword 进一步筛选
        assertThat(idsOf(announcementPage("owner1", "category", "RENOVATION").path("list")))
                .containsExactly(2L);
        assertThat(idsOf(announcementPage("owner1", "keyword", "供暖").path("list")))
                .containsExactly(1L);

        // STAFF 无筛选看到全部 7 条：置顶优先，其后发布时间倒序，草稿（无发布时间）最后
        JsonNode staffList = announcementPage("staff1");
        assertThat(idsOf(staffList.path("list"))).containsExactly(7L, 1L, 6L, 2L, 3L, 4L, 5L);
        assertThat(staffList.path("total").asLong()).isEqualTo(7L);
    }

    @Test
    void staffListSupportsFiltersPaginationAndFullFields() throws Exception {
        // communityId / category / status / keyword
        assertThat(idsOf(announcementPage("staff1", "communityId", "1").path("list")))
                .containsExactly(7L, 1L, 2L, 5L);
        assertThat(idsOf(announcementPage("staff1", "communityId", "2").path("list")))
                .containsExactly(6L, 3L, 4L);
        assertThat(idsOf(announcementPage("admin", "category", "RENOVATION").path("list")))
                .containsExactly(2L, 4L);
        assertThat(idsOf(announcementPage("staff1", "status", "DRAFT").path("list")))
                .containsExactly(5L);
        assertThat(idsOf(announcementPage("staff1", "status", "PUBLISHED").path("list")))
                .containsExactly(7L, 1L, 6L, 2L, 3L, 4L);
        assertThat(idsOf(announcementPage("staff1", "keyword", "电梯年检").path("list")))
                .containsExactly(6L);
        assertThat(idsOf(announcementPage("staff1", "keyword", "3号楼装修").path("list")))
                .containsExactly(2L);
        assertThat(idsOf(announcementPage("staff1", "communityId", "1", "category", "NOTICE",
                "status", "PUBLISHED").path("list"))).containsExactly(7L, 1L);

        // 分页：每页 3 条
        JsonNode page1 = announcementPage("admin", "page", "1", "size", "3");
        assertThat(page1.path("total").asLong()).isEqualTo(7L);
        assertThat(page1.path("pages").asInt()).isEqualTo(3);
        assertThat(idsOf(page1.path("list"))).containsExactly(7L, 1L, 6L);
        JsonNode page2 = announcementPage("admin", "page", "2", "size", "3");
        assertThat(idsOf(page2.path("list"))).containsExactly(2L, 3L, 4L);
        JsonNode page3 = announcementPage("admin", "page", "3", "size", "3");
        assertThat(idsOf(page3.path("list"))).containsExactly(5L);
        assertThat(announcementPage("admin", "size", "1000").path("size").asInt()).isEqualTo(100);

        // 完整 VO 字段（公告 1）
        JsonNode item = announcementPage("staff1", "keyword", "供暖").path("list").get(0);
        assertThat(item.path("id").asLong()).isEqualTo(1L);
        assertThat(item.path("communityId").asLong()).isEqualTo(1L);
        assertThat(item.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(item.path("category").asText()).isEqualTo("NOTICE");
        assertThat(item.path("categoryLabel").asText()).isEqualTo("小区公告");
        assertThat(item.path("title").asText()).isEqualTo("关于冬季供暖设备检修的通知");
        assertThat(item.path("content").asText()).contains("尊敬的各位业主");
        assertThat(item.path("isPinned").asBoolean()).isTrue();
        assertThat(item.path("status").asText()).isEqualTo("PUBLISHED");
        assertThat(item.path("statusLabel").asText()).isEqualTo("已发布");
        assertThat(item.path("publishedAt").asText()).isNotBlank();
        assertThat(item.path("publisherId").asLong()).isEqualTo(2L);
        assertThat(item.path("publisherName").asText()).isEqualTo("张敏");
        assertThat(item.path("viewCount").asInt()).isEqualTo(86);
        assertThat(item.path("createdAt").asText()).isNotBlank();
        assertThat(item.path("updatedAt").asText()).isNotBlank();

        // 草稿字段：publishedAt 为 null、浏览数为 0
        JsonNode draft = announcementPage("staff1", "status", "DRAFT").path("list").get(0);
        assertThat(draft.path("id").asLong()).isEqualTo(5L);
        assertThat(draft.path("publishedAt").isNull()).isTrue();
        assertThat(draft.path("viewCount").asInt()).isZero();
        assertThat(draft.path("categoryLabel").asText()).isEqualTo("小区公告");
    }

    // ---------------------------------------------------------------- 详情 / 浏览量

    @Test
    void detailIncrementsViewCountForPublishedAndBlocksOwnerFromDraftOrOtherCommunity() throws Exception {
        // 列表不增加浏览量
        JsonNode before = announcementPage("owner1", "keyword", "供暖").path("list").get(0);
        assertThat(before.path("viewCount").asInt()).isEqualTo(86);

        MvcResult first = mockMvc.perform(get("/api/announcements/1")
                        .header("Authorization", bearer("owner1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode firstData = body(first).path("data");
        assertThat(firstData.path("id").asLong()).isEqualTo(1L);
        assertThat(firstData.path("viewCount").asInt()).isEqualTo(87);
        assertThat(firstData.path("category").asText()).isEqualTo("NOTICE");
        assertThat(firstData.path("categoryLabel").asText()).isEqualTo("小区公告");
        assertThat(firstData.path("statusLabel").asText()).isEqualTo("已发布");
        assertThat(firstData.path("isPinned").asBoolean()).isTrue();
        assertThat(firstData.path("publisherName").asText()).isEqualTo("张敏");
        assertThat(firstData.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(firstData.path("publishedAt").asText()).isNotBlank();
        assertThat(firstData.path("content").asText()).contains("尊敬的各位业主");

        // 每次读取 +1，并返回最新值
        mockMvc.perform(get("/api/announcements/1").header("Authorization", bearer("owner1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewCount").value(88));
        // STAFF 读取已发布公告同样 +1
        mockMvc.perform(get("/api/announcements/1").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewCount").value(89));
        // 列表反映最新浏览量
        assertThat(announcementPage("owner1", "keyword", "供暖").path("list").get(0)
                .path("viewCount").asInt()).isEqualTo(89);

        // OWNER 不可看草稿 / 他小区 / 不存在：统一 404
        mockMvc.perform(get("/api/announcements/5").header("Authorization", bearer("owner1")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("公告不存在"));
        mockMvc.perform(get("/api/announcements/3").header("Authorization", bearer("owner1")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/announcements/999999").header("Authorization", bearer("owner1")))
                .andExpect(status().isNotFound());
        // 草稿浏览量不因 OWNER 的失败访问而变化
        assertThat(jdbcTemplate.queryForObject(
                "SELECT view_count FROM announcements WHERE id = 5", Integer.class)).isZero();

        // STAFF/ADMIN 可读取任意公告；草稿读取不增加浏览量
        mockMvc.perform(get("/api/announcements/5").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.viewCount").value(0));
        mockMvc.perform(get("/api/announcements/5").header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewCount").value(0));
        // STAFF 读他小区已发布公告允许并 +1
        mockMvc.perform(get("/api/announcements/3").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.communityId").value(2))
                .andExpect(jsonPath("$.data.viewCount").value(46));

        mockMvc.perform(get("/api/announcements/1"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 新建 / 发布 / 通知

    @Test
    void createDraftThenPublishTriggersOwnerNotificationsOnce() throws Exception {
        Map<String, Object> req = map(
                "communityId", 1,
                "category", "NOTICE",
                "title", "关于本周停水的通知",
                "content", "各位业主：本周四 09:00-12:00 将进行管网检修，届时停水，请提前储水。",
                "isPinned", false);
        mockMvc.perform(post("/api/announcements")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isForbidden());

        MvcResult createdResult = mockMvc.perform(post("/api/announcements")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode created = body(createdResult).path("data");
        long id = created.path("id").asLong();
        assertThat(id).isPositive();
        // status 缺省为 DRAFT，无发布时间，publisher 为当前 STAFF
        assertThat(created.path("status").asText()).isEqualTo("DRAFT");
        assertThat(created.path("statusLabel").asText()).isEqualTo("草稿");
        assertThat(created.path("publishedAt").isNull()).isTrue();
        assertThat(created.path("publisherId").asLong()).isEqualTo(2L);
        assertThat(created.path("publisherName").asText()).isEqualTo("张敏");
        assertThat(created.path("isPinned").asBoolean()).isFalse();
        assertThat(created.path("viewCount").asInt()).isZero();
        assertThat(created.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(created.path("categoryLabel").asText()).isEqualTo("小区公告");
        // 草稿不通知业主
        assertThat(notificationCount(id)).isZero();

        // 发布草稿 → 通知本小区启用 OWNER（owner1、owner2）
        MvcResult publishedResult = mockMvc.perform(post("/api/announcements/" + id + "/publish")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode published = body(publishedResult).path("data");
        assertThat(published.path("status").asText()).isEqualTo("PUBLISHED");
        assertThat(published.path("statusLabel").asText()).isEqualTo("已发布");
        assertThat(published.path("publishedAt").asText()).isNotBlank();
        assertThat(published.path("publisherId").asLong()).isEqualTo(2L);
        assertThat(published.path("publisherName").asText()).isEqualTo("张敏");

        List<Map<String, Object>> notifications = notificationsOf(id);
        assertThat(notifications).hasSize(2);
        assertThat(notifications.stream().map(row -> ((Number) row.get("user_id")).longValue()).toList())
                .containsExactlyInAnyOrder(4L, 5L);
        Map<String, Object> firstNotification = notifications.get(0);
        assertThat(firstNotification.get("type")).isEqualTo("ANNOUNCEMENT");
        assertThat(firstNotification.get("title")).isEqualTo("小区公告：关于本周停水的通知");
        assertThat((String) firstNotification.get("content")).contains("管网检修");
        assertThat(firstNotification.get("biz_type")).isEqualTo("ANNOUNCEMENT");
        assertThat(((Number) firstNotification.get("biz_id")).longValue()).isEqualTo(id);
        assertThat(firstNotification.get("link")).isEqualTo("/pages/announcements/detail?id=" + id);
        assertThat(((Number) firstNotification.get("is_read")).intValue()).isZero();
        assertThat(firstNotification.get("push_status")).isEqualTo("MOCK");

        // 已发布再次 publish：幂等返回且不重复通知
        String publishedAt = published.path("publishedAt").asText();
        MvcResult again = mockMvc.perform(post("/api/announcements/" + id + "/publish")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(again).path("data").path("status").asText()).isEqualTo("PUBLISHED");
        assertThat(body(again).path("data").path("publishedAt").asText()).isEqualTo(publishedAt);
        assertThat(body(again).path("data").path("publisherId").asLong()).isEqualTo(2L);
        assertThat(notificationCount(id)).isEqualTo(2);

        // 发布后 OWNER 可见，且列表置顶优先 / 发布时间倒序正确
        JsonNode ownerList = announcementPage("owner1");
        assertThat(idsOf(ownerList.path("list"))).containsExactly(7L, 1L, id, 2L);
        assertThat(ownerList.path("total").asLong()).isEqualTo(4L);
        mockMvc.perform(get("/api/announcements/" + id).header("Authorization", bearer("owner1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.viewCount").value(1));

        // 审计：新建公告 + 发布公告
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("resourceType", "小区公告").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        JsonNode logs = body(audit).path("data").path("list");
        JsonNode createdLog = findByField(logs, "resourceId", String.valueOf(id));
        assertThat(createdLog).isNotNull();
        assertThat(createdLog.path("action").asText()).isIn("新建公告", "发布公告", "编辑公告");
        assertThat(logs.findValuesAsText("action")).contains("新建公告").contains("发布公告");
        assertThat(logs.findValuesAsText("resourceType")).containsOnly("小区公告");
    }

    @Test
    void createPublishedDirectlySetsPublishedAtAndNotifiesOnceIncludingRenovationPrefix() throws Exception {
        Map<String, Object> req = map(
                "communityId", 2,
                "category", "RENOVATION",
                "title", "2号楼装修施工公告",
                "content", "2号楼 2-101 室将于下周进行装修施工，请相邻业主注意。",
                "isPinned", true,
                "status", "PUBLISHED");
        MvcResult result = mockMvc.perform(post("/api/announcements")
                        .header("Authorization", bearer("staff2"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode created = body(result).path("data");
        long id = created.path("id").asLong();
        assertThat(created.path("category").asText()).isEqualTo("RENOVATION");
        assertThat(created.path("categoryLabel").asText()).isEqualTo("装修通知");
        assertThat(created.path("status").asText()).isEqualTo("PUBLISHED");
        assertThat(created.path("isPinned").asBoolean()).isTrue();
        assertThat(created.path("publishedAt").asText()).isNotBlank();
        assertThat(created.path("publisherId").asLong()).isEqualTo(3L);
        assertThat(created.path("publisherName").asText()).isEqualTo("李强");

        // 翠湖雅苑的启用 OWNER 只有 owner3
        List<Map<String, Object>> notifications = notificationsOf(id);
        assertThat(notifications).hasSize(1);
        assertThat(((Number) notifications.get(0).get("user_id")).longValue()).isEqualTo(6L);
        assertThat(notifications.get(0).get("title")).isEqualTo("装修通知：2号楼装修施工公告");
        assertThat(notifications.get(0).get("type")).isEqualTo("ANNOUNCEMENT");
        assertThat(notifications.get(0).get("link")).isEqualTo("/pages/announcements/detail?id=" + id);

        // 置顶且最新发布 → 排在 owner3 列表最前
        JsonNode owner3 = announcementPage("owner3");
        assertThat(idsOf(owner3.path("list"))).containsExactly(id, 6L, 3L, 4L);

        // 再次 publish 不重复通知
        mockMvc.perform(post("/api/announcements/" + id + "/publish")
                        .header("Authorization", bearer("staff2")))
                .andExpect(status().isOk());
        assertThat(notificationCount(id)).isEqualTo(1);
    }

    @Test
    void createAnnouncementValidatesRequiredFieldsAndPermissions() throws Exception {
        Map<String, Object> valid = map(
                "communityId", 1, "category", "NOTICE", "title", "标题", "content", "内容");
        mockMvc.perform(post("/api/announcements")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(valid)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/announcements")
                        .contentType(MediaType.APPLICATION_JSON).content(json(valid)))
                .andExpect(status().isUnauthorized());

        expectAnnouncementCreateBadRequest(map("category", "NOTICE", "title", "无小区", "content", "内容"));
        expectAnnouncementCreateBadRequest(map("communityId", 99999, "category", "NOTICE",
                "title", "小区不存在", "content", "内容"));
        expectAnnouncementCreateBadRequest(map("communityId", 1, "category", "BAD",
                "title", "非法分类", "content", "内容"));
        expectAnnouncementCreateBadRequest(map("communityId", 1, "category", "NOTICE",
                "title", "  ", "content", "内容"));
        expectAnnouncementCreateBadRequest(map("communityId", 1, "category", "NOTICE",
                "title", "无内容", "content", " "));
        expectAnnouncementCreateBadRequest(map("communityId", 1, "category", "NOTICE",
                "title", "非法状态", "content", "内容", "status", "ARCHIVED"));
        expectAnnouncementCreateBadRequest(map("communityId", 1, "category", "NOTICE",
                "title", "x".repeat(151), "content", "内容"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM announcements", Integer.class)).isEqualTo(7);
    }

    // ---------------------------------------------------------------- 编辑

    @Test
    void updateDraftToPublishedTriggersNotificationOnceAndEditingPublishedDoesNot() throws Exception {
        long id = createDraft("communityId", 1, "category", "NOTICE",
                "title", "编辑测试公告", "content", "初始内容");
        assertThat(notificationCount(id)).isZero();

        // 编辑草稿（仍为草稿）不通知
        MvcResult editedDraft = mockMvc.perform(put("/api/announcements/" + id)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("title", "编辑测试公告（改）", "content", "修改后的正文",
                                "isPinned", true))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode draft = body(editedDraft).path("data");
        assertThat(draft.path("title").asText()).isEqualTo("编辑测试公告（改）");
        assertThat(draft.path("content").asText()).isEqualTo("修改后的正文");
        assertThat(draft.path("isPinned").asBoolean()).isTrue();
        assertThat(draft.path("status").asText()).isEqualTo("DRAFT");
        assertThat(draft.path("publishedAt").isNull()).isTrue();
        assertThat(notificationCount(id)).isZero();

        // 草稿 → PUBLISHED：设置 publishedAt，发布者=当前操作人，并通知业主一次
        MvcResult published = mockMvc.perform(put("/api/announcements/" + id)
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("status", "PUBLISHED"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode afterPublish = body(published).path("data");
        assertThat(afterPublish.path("status").asText()).isEqualTo("PUBLISHED");
        assertThat(afterPublish.path("publishedAt").asText()).isNotBlank();
        assertThat(afterPublish.path("publisherId").asLong()).isEqualTo(1L);
        assertThat(afterPublish.path("publisherName").asText()).isEqualTo("系统管理员");
        assertThat(afterPublish.path("title").asText()).isEqualTo("编辑测试公告（改）");
        assertThat(afterPublish.path("viewCount").asInt()).isZero();
        assertThat(notificationCount(id)).isEqualTo(2);
        assertThat(notificationsOf(id).get(0).get("title")).isEqualTo("小区公告：编辑测试公告（改）");
        String publishedAt = afterPublish.path("publishedAt").asText();

        // 已发布再编辑（仍传 PUBLISHED）：不再重复通知，publishedAt 保持
        MvcResult editedPublished = mockMvc.perform(put("/api/announcements/" + id)
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("title", "已发布后改名", "content", "已发布后的新正文",
                                "status", "PUBLISHED"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode afterEdit = body(editedPublished).path("data");
        assertThat(afterEdit.path("title").asText()).isEqualTo("已发布后改名");
        assertThat(afterEdit.path("content").asText()).isEqualTo("已发布后的新正文");
        assertThat(afterEdit.path("status").asText()).isEqualTo("PUBLISHED");
        assertThat(afterEdit.path("publishedAt").asText()).isEqualTo(publishedAt);
        assertThat(afterEdit.path("publisherId").asLong()).isEqualTo(1L);
        assertThat(notificationCount(id)).isEqualTo(2);
        // 旧通知标题不因后续编辑而改变
        assertThat(notificationsOf(id).get(0).get("title")).isEqualTo("小区公告：编辑测试公告（改）");

        // 已发布再调用 publish 幂等，不重复通知
        mockMvc.perform(post("/api/announcements/" + id + "/publish")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk());
        assertThat(notificationCount(id)).isEqualTo(2);

        // 审计包含编辑公告
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "编辑公告").param("resourceType", "小区公告").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        assertThat(body(audit).path("data").path("total").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(id))).isNotNull();
    }

    @Test
    void editingPublishedSeedAnnouncementDoesNotRenotifyOrIncrementViewCount() throws Exception {
        // 种子公告 2 在 notifications 中已有 1 条（owner2）
        assertThat(notificationCount(2L)).isEqualTo(1);
        MvcResult result = mockMvc.perform(put("/api/announcements/2")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("title", "3号楼装修施工温馨提示（更新）",
                                "content", "更新后的装修提示内容", "isPinned", true,
                                "communityId", 1, "category", "RENOVATION", "status", "PUBLISHED"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode updated = body(result).path("data");
        assertThat(updated.path("title").asText()).isEqualTo("3号楼装修施工温馨提示（更新）");
        assertThat(updated.path("isPinned").asBoolean()).isTrue();
        assertThat(updated.path("publishedAt").asText()).isNotBlank();
        assertThat(updated.path("viewCount").asInt()).isEqualTo(32);
        // 已发布再编辑：通知数量不变
        assertThat(notificationCount(2L)).isEqualTo(1);

        // 未知公告 / 越权
        mockMvc.perform(put("/api/announcements/999999")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("title", "不存在"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("公告不存在"));
        mockMvc.perform(put("/api/announcements/2")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("title", "越权"))))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- 删除 / 发布异常

    @Test
    void deleteAnnouncementRemovesItAndIsAudited() throws Exception {
        long id = createDraft("communityId", 1, "category", "NOTICE",
                "title", "待删除公告", "content", "待删除内容");
        mockMvc.perform(delete("/api/announcements/" + id)
                        .header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/announcements/" + id)
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
        mockMvc.perform(get("/api/announcements/" + id)
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/announcements/" + id)
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isNotFound());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM announcements", Integer.class)).isEqualTo(7);

        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "删除公告").param("resourceType", "小区公告").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk()).andReturn();
        JsonNode log = findByField(body(audit).path("data").path("list"),
                "resourceId", String.valueOf(id));
        assertThat(log).isNotNull();
        assertThat(log.path("resourceType").asText()).isEqualTo("小区公告");
    }

    @Test
    void publishRejectsMissingAnnouncementAndNonManager() throws Exception {
        mockMvc.perform(post("/api/announcements/999999/publish")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("公告不存在"));
        mockMvc.perform(post("/api/announcements/5/publish")
                        .header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/announcements/5/publish"))
                .andExpect(status().isUnauthorized());
        // 失败请求未改变草稿状态
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM announcements WHERE id = 5", String.class)).isEqualTo("DRAFT");
        assertThat(notificationCount(5L)).isZero();
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode announcementPage(String user, String... params) throws Exception {
        var builder = get("/api/announcements").header("Authorization", bearer(user));
        for (int i = 0; i + 1 < params.length; i += 2) {
            builder = builder.param(params[i], params[i + 1]);
        }
        MvcResult result = mockMvc.perform(builder).andExpect(status().isOk()).andReturn();
        return body(result).path("data");
    }

    private long createDraft(Object... pairs) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/announcements")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(map(pairs))))
                .andExpect(status().isOk()).andReturn();
        return body(result).path("data").path("id").asLong();
    }

    private void expectAnnouncementCreateBadRequest(Map<String, Object> req) throws Exception {
        mockMvc.perform(post("/api/announcements")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    private int notificationCount(long announcementId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE biz_type = ? AND biz_id = ?",
                Integer.class, BIZ_TYPE, announcementId);
        return count == null ? 0 : count;
    }

    private List<Map<String, Object>> notificationsOf(long announcementId) {
        return jdbcTemplate.queryForList(
                "SELECT user_id, type, title, content, biz_type, biz_id, link, is_read, push_status "
                        + "FROM notifications WHERE biz_type = ? AND biz_id = ? ORDER BY user_id",
                BIZ_TYPE, announcementId);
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
