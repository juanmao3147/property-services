package com.community.property.system;

import com.community.property.common.exception.BusinessException;
import com.community.property.security.LoginUser;
import com.community.property.support.IntegrationTestSupport;
import com.community.property.system.dto.UserUpdateRequest;
import com.community.property.system.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 用户与角色管理接口集成测试（docs/API.md 第 2/3 节）。
 */
@Transactional
class UserManagementIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserService userService;

    // ---------------------------------------------------------------- 查询权限

    @Test
    void userListRequiresLoginAndStaffOrAdmin() throws Exception {
        mockMvc.perform(get("/api/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mockMvc.perform(get("/api/users").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(get("/api/users").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(6))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.pages").value(1));
        mockMvc.perform(get("/api/users").header("Authorization", bearer("admin")))
                .andExpect(status().isOk());

        // 角色 / 下拉选项同样仅 STAFF、ADMIN 可读
        mockMvc.perform(get("/api/roles").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users/options").header("Authorization", bearer("owner1")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/roles").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3));
    }

    @Test
    void userListSupportsFiltersAndPagination() throws Exception {
        MvcResult firstPage = mockMvc.perform(get("/api/users")
                        .param("page", "1").param("size", "2")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = body(firstPage).path("data");
        assertThat(data.path("total").asLong()).isEqualTo(6);
        assertThat(data.path("page").asInt()).isEqualTo(1);
        assertThat(data.path("size").asInt()).isEqualTo(2);
        assertThat(data.path("pages").asInt()).isEqualTo(3);
        assertThat(data.path("list").size()).isEqualTo(2);
        // 默认按创建时间倒序，种子数据同一时间创建时按 id 倒序
        assertThat(data.path("list").get(0).path("id").asLong()).isEqualTo(6L);
        assertThat(data.path("list").get(1).path("id").asLong()).isEqualTo(5L);

        // 完整字段与多角色信息（admin 同时拥有 ADMIN、STAFF）
        MvcResult all = mockMvc.perform(get("/api/users").param("size", "20")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode allList = body(all).path("data").path("list");
        assertThat(allList.size()).isEqualTo(6);
        JsonNode admin = findByField(allList, "username", "admin");
        assertThat(admin).isNotNull();
        assertThat(admin.path("realName").asText()).isEqualTo("系统管理员");
        assertThat(textList(admin.path("roles"))).containsExactly("ADMIN", "STAFF");
        assertThat(textList(admin.path("roleNames"))).containsExactly("系统管理员", "物业工作人员");
        assertThat(admin.path("communityId").isNull()).isTrue();
        assertThat(admin.path("communityName").isNull()).isTrue();
        assertThat(admin.path("status").asInt()).isEqualTo(1);
        assertThat(admin.has("lastLoginAt")).isTrue();
        assertThat(admin.path("createdAt").asText()).isNotBlank();
        assertThat(admin.has("passwordHash")).isFalse();

        JsonNode owner1 = findByField(allList, "username", "owner1");
        assertThat(owner1).isNotNull();
        assertThat(owner1.path("communityId").asLong()).isEqualTo(1L);
        assertThat(owner1.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(textList(owner1.path("roles"))).containsExactly("OWNER");
        assertThat(textList(owner1.path("roleNames"))).containsExactly("小区业主");

        // keyword 匹配用户名 / 姓名 / 手机号
        assertThat(totalOf(get("/api/users").param("keyword", "张敏"), "admin")).isEqualTo(1);
        JsonNode byName = listOf(get("/api/users").param("keyword", "张敏"), "admin").get(0);
        assertThat(byName.path("username").asText()).isEqualTo("staff1");
        assertThat(totalOf(get("/api/users").param("keyword", "13800000013"), "admin")).isEqualTo(1);
        assertThat(totalOf(get("/api/users").param("keyword", "owner"), "admin")).isEqualTo(3);

        // role / communityId / status 及组合筛选
        assertThat(totalOf(get("/api/users").param("role", "OWNER"), "admin")).isEqualTo(3);
        assertThat(totalOf(get("/api/users").param("role", "ADMIN"), "admin")).isEqualTo(1);
        assertThat(totalOf(get("/api/users").param("communityId", "1"), "admin")).isEqualTo(3);
        assertThat(totalOf(get("/api/users").param("status", "1"), "admin")).isEqualTo(6);
        assertThat(totalOf(get("/api/users").param("status", "0"), "admin")).isEqualTo(0);
        MvcResult combined = mockMvc.perform(get("/api/users")
                        .param("role", "OWNER").param("communityId", "1").param("keyword", "陈")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode combinedList = body(combined).path("data").path("list");
        assertThat(combinedList.size()).isEqualTo(1);
        assertThat(combinedList.get(0).path("username").asText()).isEqualTo("owner1");

        // size 超限时限制为 100
        mockMvc.perform(get("/api/users").param("size", "1000")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.size").value(100));
        // 第二页
        mockMvc.perform(get("/api/users").param("page", "2").param("size", "4")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(6))
                .andExpect(jsonPath("$.data.list.length()").value(2));
    }

    @Test
    void userOptionsAndRolesExposeContractFields() throws Exception {
        MvcResult options = mockMvc.perform(get("/api/users/options")
                        .param("role", "OWNER").param("communityId", "1")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode arr = body(options).path("data");
        assertThat(arr.size()).isEqualTo(2);
        JsonNode first = arr.get(0);
        assertThat(first.path("id").asLong()).isEqualTo(4L);
        assertThat(first.path("username").asText()).isEqualTo("owner1");
        assertThat(first.path("realName").asText()).isEqualTo("陈晨");
        assertThat(first.path("phone").asText()).isEqualTo("13800000011");
        assertThat(first.path("communityId").asLong()).isEqualTo(1L);
        assertThat(first.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(first.has("passwordHash")).isFalse();

        // role 缺省返回全部启用用户；communityId 过滤可单独使用
        MvcResult all = mockMvc.perform(get("/api/users/options").header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(all).path("data").size()).isEqualTo(6);
        MvcResult staffOnly = mockMvc.perform(get("/api/users/options").param("role", "STAFF")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(staffOnly).path("data").size()).isEqualTo(3);
        MvcResult community2 = mockMvc.perform(get("/api/users/options").param("communityId", "2")
                        .header("Authorization", bearer("staff1")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(community2).path("data").size()).isEqualTo(2);

        MvcResult roles = mockMvc.perform(get("/api/roles").header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode roleArr = body(roles).path("data");
        assertThat(roleArr.size()).isEqualTo(3);
        assertThat(roleArr.get(0).path("id").asLong()).isEqualTo(1L);
        assertThat(roleArr.get(0).path("code").asText()).isEqualTo("ADMIN");
        assertThat(roleArr.get(0).path("name").asText()).isEqualTo("系统管理员");
        assertThat(roleArr.get(0).path("description").asText()).isNotBlank();
        assertThat(roleArr.get(1).path("code").asText()).isEqualTo("STAFF");
        assertThat(roleArr.get(2).path("code").asText()).isEqualTo("OWNER");
    }

    // ---------------------------------------------------------------- 创建用户

    @Test
    void createUserPersistsRolesBcryptPasswordAndAudit() throws Exception {
        Map<String, Object> req = map(
                "username", "newowner",
                "password", "Secret@123",
                "realName", "新业主",
                "nickname", "新新",
                "phone", "13800000014",
                "email", "newowner@demo.local",
                "avatarUrl", "https://example.com/avatar.png",
                "communityId", 1,
                "roleCodes", List.of("OWNER"),
                "status", 1);
        MvcResult result = mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode user = body(result).path("data");
        long id = user.path("id").asLong();
        assertThat(id).isPositive();
        assertThat(user.path("username").asText()).isEqualTo("newowner");
        assertThat(user.path("realName").asText()).isEqualTo("新业主");
        assertThat(user.path("nickname").asText()).isEqualTo("新新");
        assertThat(user.path("phone").asText()).isEqualTo("13800000014");
        assertThat(user.path("email").asText()).isEqualTo("newowner@demo.local");
        assertThat(user.path("avatarUrl").asText()).isEqualTo("https://example.com/avatar.png");
        assertThat(user.path("communityId").asLong()).isEqualTo(1L);
        assertThat(user.path("communityName").asText()).isEqualTo("阳光花园小区");
        assertThat(textList(user.path("roles"))).containsExactly("OWNER");
        assertThat(textList(user.path("roleNames"))).containsExactly("小区业主");
        assertThat(user.path("status").asInt()).isEqualTo(1);
        assertThat(user.path("lastLoginAt").isNull()).isTrue();
        assertThat(user.path("createdAt").asText()).isNotBlank();

        // 密码 BCrypt 存储，绝不落明文
        String passwordHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, id);
        assertThat(passwordHash).isNotEqualTo("Secret@123").startsWith("$2");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_roles WHERE user_id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = 'newowner'", Integer.class)).isEqualTo(1);

        // 新用户可用 BCrypt 密码登录
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "newowner", "password", "Secret@123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.username").value("newowner"))
                .andExpect(jsonPath("$.data.user.roles[0]").value("OWNER"));

        // 多角色创建
        MvcResult multi = mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map(
                                "username", "multiuser",
                                "password", "Prop@123",
                                "realName", "多角色用户",
                                "roleCodes", List.of("ADMIN", "STAFF"),
                                "status", 1))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode multiUser = body(multi).path("data");
        assertThat(textList(multiUser.path("roles"))).containsExactly("ADMIN", "STAFF");
        assertThat(textList(multiUser.path("roleNames"))).containsExactly("系统管理员", "物业工作人员");
        assertThat(multiUser.path("communityId").isNull()).isTrue();

        // 审计：创建用户（密码字段脱敏）
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "创建用户").param("resourceType", "用户")
                        .param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode logs = body(audit).path("data").path("list");
        JsonNode createdLog = findByField(logs, "resourceId", String.valueOf(id));
        assertThat(createdLog).isNotNull();
        assertThat(createdLog.path("action").asText()).isEqualTo("创建用户");
        assertThat(createdLog.path("resourceType").asText()).isEqualTo("用户");
        assertThat(createdLog.path("result").asText()).isEqualTo("SUCCESS");
        assertThat(createdLog.path("username").asText()).isEqualTo("admin");
        assertThat(createdLog.path("detail").asText()).doesNotContain("Secret@123").contains("***");
    }

    @Test
    void createUserRejectsDuplicateUsername() throws Exception {
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map(
                                "username", "owner1",
                                "password", "Prop@123",
                                "realName", "重复用户",
                                "roleCodes", List.of("OWNER")))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("用户名已存在"));

        // 带首尾空格也按 trim 后判重
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map(
                                "username", "  owner1  ",
                                "password", "Prop@123",
                                "realName", "重复用户",
                                "roleCodes", List.of("OWNER")))))
                .andExpect(status().isConflict());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(6);
    }

    @Test
    void createUserValidatesRequestFields() throws Exception {
        // 密码不足 6 位
        expectCreateBadRequest(map(
                "username", "badpwd", "password", "12345", "realName", "测试",
                "roleCodes", List.of("OWNER")));
        // 角色为空
        expectCreateBadRequest(map(
                "username", "norole", "password", "Prop@123", "realName", "测试",
                "roleCodes", List.of()));
        // 角色不存在
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map(
                                "username", "badrole", "password", "Prop@123", "realName", "测试",
                                "roleCodes", List.of("SUPER_ADMIN")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("无效的角色编码")));
        // 小区不存在
        expectCreateBadRequest(map(
                "username", "badcommunity", "password", "Prop@123", "realName", "测试",
                "roleCodes", List.of("OWNER"), "communityId", 99999));
        // 用户名为空
        expectCreateBadRequest(map(
                "username", "  ", "password", "Prop@123", "realName", "测试",
                "roleCodes", List.of("OWNER")));
        // 姓名缺失
        expectCreateBadRequest(map(
                "username", "noname", "password", "Prop@123",
                "roleCodes", List.of("OWNER")));
        // 邮箱格式非法
        expectCreateBadRequest(map(
                "username", "bademail", "password", "Prop@123", "realName", "测试",
                "email", "not-an-email", "roleCodes", List.of("OWNER")));
        // 状态仅 0/1
        expectCreateBadRequest(map(
                "username", "badstatus", "password", "Prop@123", "realName", "测试",
                "roleCodes", List.of("OWNER"), "status", 2));

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isEqualTo(6);
    }

    @Test
    void createUpdateAndResetPasswordAreAdminOnly() throws Exception {
        Map<String, Object> create = map(
                "username", "staffmade", "password", "Prop@123", "realName", "测试",
                "roleCodes", List.of("OWNER"));
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(create)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(create)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/users/4")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(map("realName", "越权改名"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/users/4/reset-password")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("newPassword", "Hacked@123"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/users/4/reset-password")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("newPassword", "Hacked@123"))))
                .andExpect(status().isForbidden());

        // 种子用户未被越权改动
        assertThat(jdbcTemplate.queryForObject(
                "SELECT real_name FROM users WHERE id = 4", String.class)).isEqualTo("陈晨");
    }

    // ---------------------------------------------------------------- 更新用户

    @Test
    void updateUserChangesProfileRolesStatusAndTakesEffectImmediately() throws Exception {
        long id = createUser("updatable", "Prop@123", List.of("OWNER"), 1L, 1);
        String userBearer = login("updatable", "Prop@123");

        // 初始为 OWNER，不能读用户列表
        mockMvc.perform(get("/api/users").header("Authorization", userBearer))
                .andExpect(status().isForbidden());

        Map<String, Object> upd = map(
                "realName", "改名用户",
                "nickname", "改昵",
                "phone", "13900001111",
                "email", "updatable@demo.local",
                "communityId", 2,
                "roleCodes", List.of("STAFF"),
                "status", 1);
        MvcResult result = mockMvc.perform(put("/api/users/" + id)
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(upd)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode updated = body(result).path("data");
        assertThat(updated.path("id").asLong()).isEqualTo(id);
        assertThat(updated.path("username").asText()).isEqualTo("updatable");
        assertThat(updated.path("realName").asText()).isEqualTo("改名用户");
        assertThat(updated.path("nickname").asText()).isEqualTo("改昵");
        assertThat(updated.path("phone").asText()).isEqualTo("13900001111");
        assertThat(updated.path("email").asText()).isEqualTo("updatable@demo.local");
        assertThat(updated.path("communityId").asLong()).isEqualTo(2L);
        assertThat(updated.path("communityName").asText()).isEqualTo("翠湖雅苑");
        assertThat(textList(updated.path("roles"))).containsExactly("STAFF");
        assertThat(textList(updated.path("roleNames"))).containsExactly("物业工作人员");
        assertThat(updated.path("status").asInt()).isEqualTo(1);

        // 角色变更实时生效（同一 token 立即拥有 STAFF 权限）
        mockMvc.perform(get("/api/users").header("Authorization", userBearer))
                .andExpect(status().isOk());

        // 未提供的字段保持原值；显式传 null 可清空社区归属
        MvcResult partial = mockMvc.perform(put("/api/users/" + id)
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("communityId", null))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode partialUser = body(partial).path("data");
        assertThat(partialUser.path("communityId").isNull()).isTrue();
        assertThat(partialUser.path("communityName").isNull()).isTrue();
        assertThat(partialUser.path("realName").asText()).isEqualTo("改名用户");
        assertThat(partialUser.path("phone").asText()).isEqualTo("13900001111");

        // 停用后：旧 token 立即失效，登录被拒绝
        mockMvc.perform(put("/api/users/" + id)
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("status", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0));
        mockMvc.perform(get("/api/auth/me").header("Authorization", userBearer))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "updatable", "password", "Prop@123"))))
                .andExpect(status().isForbidden());

        // 重新启用后可再次登录
        mockMvc.perform(put("/api/users/" + id)
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("status", 1))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "updatable", "password", "Prop@123"))))
                .andExpect(status().isOk());

        // 更新用户审计
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "修改用户").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode logs = body(audit).path("data").path("list");
        assertThat(findByField(logs, "resourceId", String.valueOf(id))).isNotNull();
    }

    @Test
    void updateUserRejectsEmptyRolesAndInvalidValues() throws Exception {
        mockMvc.perform(put("/api/users/4")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("roleCodes", List.of()))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(put("/api/users/4")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("roleCodes", List.of("NOT_A_ROLE")))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/users/4")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("communityId", 99999))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/users/4")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("status", 5))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/users/4")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("realName", "   "))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/users/999999")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("realName", "不存在"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("用户不存在"));

        // 校验失败不产生任何修改
        assertThat(jdbcTemplate.queryForObject(
                "SELECT real_name FROM users WHERE id = 4", String.class)).isEqualTo("陈晨");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_roles WHERE user_id = 4", Integer.class)).isEqualTo(1);
    }

    @Test
    void updateUserCannotChangeUsernameOrPassword() throws Exception {
        MvcResult result = mockMvc.perform(put("/api/users/4")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map(
                                "username", "hacked",
                                "password", "Hacked@123",
                                "nickname", "仅昵称可改"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode user = body(result).path("data");
        assertThat(user.path("username").asText()).isEqualTo("owner1");
        assertThat(user.path("nickname").asText()).isEqualTo("仅昵称可改");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "hacked", "password", "Hacked@123"))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "owner1", "password", "Prop@123"))))
                .andExpect(status().isOk());
    }

    @Test
    void adminCannotDisableSelfOrRemoveOwnAdminRole() throws Exception {
        mockMvc.perform(put("/api/users/1")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("status", 0, "roleCodes", List.of("ADMIN", "STAFF")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("不能停用当前登录的管理员自己"));

        mockMvc.perform(put("/api/users/1")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("roleCodes", List.of("STAFF")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("不能移除自己的管理员角色"));

        // 自身状态与角色未变化
        MvcResult me = mockMvc.perform(get("/api/auth/me").header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode admin = body(me).path("data");
        assertThat(admin.path("status").asInt()).isEqualTo(1);
        assertThat(textList(admin.path("roles"))).contains("ADMIN");

        // 修改自己的普通资料、保留 ADMIN 角色是允许的
        mockMvc.perform(put("/api/users/1")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("realName", "系统管理员改", "roleCodes", List.of("ADMIN", "STAFF")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.realName").value("系统管理员改"));
    }

    @Test
    void adminCanDisableAnotherAdminWhenOneEnabledAdminRemains() throws Exception {
        long secondAdminId = createUser("admin2", "Prop@123", List.of("ADMIN"), null, 1);
        String secondAdminBearer = login("admin2", "Prop@123");
        mockMvc.perform(get("/api/admin/audit-logs").header("Authorization", secondAdminBearer))
                .andExpect(status().isOk());

        // admin 停用另一名启用 ADMIN：仍保留自己这名启用管理员，允许
        mockMvc.perform(put("/api/users/" + secondAdminId)
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("status", 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0));
        mockMvc.perform(get("/api/admin/audit-logs").header("Authorization", secondAdminBearer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void lastEnabledAdminIsProtectedEvenWithoutSelfCheck() {
        // 由于只有启用 ADMIN 才能调用管理接口，正常 API 路径下“最后一名启用 ADMIN”会被
        // 自我保护规则先拦截。此处直接以合成的 ADMIN 上下文调用 service，验证兜底规则本身。
        UserUpdateRequest request = new UserUpdateRequest();
        request.setStatus(0);
        LoginUser ghost = LoginUser.builder()
                .id(999L).username("ghost").realName("幽灵管理员").roles(List.of("ADMIN")).build();
        var previous = SecurityContextHolder.getContext().getAuthentication();
        try {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(ghost, null,
                            List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
            assertThatThrownBy(() -> userService.update(1L, request))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("系统必须至少保留一名启用状态的管理员");
        } finally {
            if (previous == null) {
                SecurityContextHolder.clearContext();
            } else {
                SecurityContextHolder.getContext().setAuthentication(previous);
            }
        }
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = 1", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_roles ur JOIN roles r ON r.id = ur.role_id "
                        + "WHERE ur.user_id = 1 AND r.code = 'ADMIN'", Integer.class)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- 重置密码

    @Test
    void resetPasswordChangesLoginCredentialAndIsAudited() throws Exception {
        long id = createUser("resetuser", "OldPass1", List.of("OWNER"), 1L, 1);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "resetuser", "password", "OldPass1"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/users/" + id + "/reset-password")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("newPassword", "NewPass2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "resetuser", "password", "OldPass1"))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "resetuser", "password", "NewPass2"))))
                .andExpect(status().isOk());

        // 新密码仍为 BCrypt 存储
        String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE id = ?", String.class, id);
        assertThat(hash).isNotEqualTo("NewPass2").startsWith("$2");

        // 审计：重置用户密码，newPassword 脱敏
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "重置用户密码").param("resourceType", "用户")
                        .param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode logs = body(audit).path("data").path("list");
        JsonNode log = findByField(logs, "resourceId", String.valueOf(id));
        assertThat(log).isNotNull();
        assertThat(log.path("action").asText()).isEqualTo("重置用户密码");
        assertThat(log.path("detail").asText()).doesNotContain("NewPass2").contains("***");
    }

    @Test
    void resetPasswordValidatesLengthAndExistence() throws Exception {
        mockMvc.perform(post("/api/users/4/reset-password")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("newPassword", "12345"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/api/users/4/reset-password")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("newPassword", ""))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/users/999999/reset-password")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("newPassword", "Valid@123"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("用户不存在"));
        // 未修改成功
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", "owner1", "password", "Prop@123"))))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- 个人资料

    @Test
    void updateMeOnlyChangesProvidedProfileFields() throws Exception {
        Map<String, Object> req = map(
                "nickname", "新昵称",
                "phone", "13900002222",
                "email", "owner1new@demo.local",
                "avatarUrl", "https://example.com/me.png",
                // 以下字段不在 /users/me 可修改范围内，应被忽略
                "roleCodes", List.of("ADMIN"),
                "communityId", 2,
                "status", 0);
        MvcResult result = mockMvc.perform(put("/api/users/me")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode me = body(result).path("data");
        assertThat(me.path("id").asLong()).isEqualTo(4L);
        assertThat(me.path("username").asText()).isEqualTo("owner1");
        assertThat(me.path("realName").asText()).isEqualTo("陈晨");
        assertThat(me.path("nickname").asText()).isEqualTo("新昵称");
        assertThat(me.path("phone").asText()).isEqualTo("13900002222");
        assertThat(me.path("email").asText()).isEqualTo("owner1new@demo.local");
        assertThat(me.path("avatarUrl").asText()).isEqualTo("https://example.com/me.png");
        assertThat(me.path("communityId").asLong()).isEqualTo(1L);
        assertThat(me.path("status").asInt()).isEqualTo(1);
        assertThat(textList(me.path("roles"))).containsExactly("OWNER");

        // /api/auth/me 同步反映
        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer("owner1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("新昵称"))
                .andExpect(jsonPath("$.data.roles[0]").value("OWNER"));

        // 显式传 null 清空可选字段，其它字段不变
        MvcResult cleared = mockMvc.perform(put("/api/users/me")
                        .header("Authorization", bearer("owner2"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("email", null))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode owner2 = body(cleared).path("data");
        assertThat(owner2.path("email").isNull()).isTrue();
        assertThat(owner2.path("realName").asText()).isEqualTo("林悦");
        assertThat(owner2.path("phone").asText()).isEqualTo("13800000012");

        // 审计：修改个人资料
        MvcResult audit = mockMvc.perform(get("/api/admin/audit-logs")
                        .param("action", "修改个人资料").param("size", "50")
                        .header("Authorization", bearer("admin")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(audit).path("data").path("total").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(findByField(body(audit).path("data").path("list"), "resourceId", "4")).isNotNull();
    }

    @Test
    void updateMeValidatesAndRequiresLogin() throws Exception {
        mockMvc.perform(put("/api/users/me")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("nickname", "未登录"))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/users/me")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("realName", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(put("/api/users/me")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("email", "bad-email"))))
                .andExpect(status().isBadRequest());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT real_name FROM users WHERE id = 4", String.class)).isEqualTo("陈晨");
    }

    // ---------------------------------------------------------------- helpers

    private long createUser(String username, String password, List<String> roleCodes,
                            Long communityId, int status) throws Exception {
        Map<String, Object> req = map(
                "username", username,
                "password", password,
                "realName", "测试用户" + username,
                "roleCodes", roleCodes,
                "status", status);
        if (communityId != null) {
            req.put("communityId", communityId);
        }
        MvcResult result = mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("id").asLong();
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(map("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return "Bearer " + body(result).path("data").path("token").asText();
    }

    private void expectCreateBadRequest(Map<String, Object> req) throws Exception {
        mockMvc.perform(post("/api/users")
                        .header("Authorization", bearer("admin"))
                        .contentType(MediaType.APPLICATION_JSON).content(json(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    private long totalOf(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder,
                         String token) throws Exception {
        MvcResult result = mockMvc.perform(builder.header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("total").asLong();
    }

    private JsonNode listOf(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder,
                            String token) throws Exception {
        MvcResult result = mockMvc.perform(builder.header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).path("data").path("list");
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

    private List<String> textList(JsonNode array) {
        List<String> values = new ArrayList<>();
        if (array != null && array.isArray()) {
            array.forEach(node -> values.add(node.asText()));
        }
        return values;
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
