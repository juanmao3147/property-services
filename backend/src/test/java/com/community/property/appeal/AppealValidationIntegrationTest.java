package com.community.property.appeal;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 输入校验：必填、长度、类型、电话格式、处理结果/督办原因长度，以及非法分页参数。
 */
@Transactional
class AppealValidationIntegrationTest extends AppealTestSupport {

    private static Map<String, Object> withField(String key, Object value) {
        Map<String, Object> payload = new LinkedHashMap<>(defaultCreatePayload());
        payload.put(key, value);
        return payload;
    }

    private static Map<String, Object> withoutField(String key) {
        Map<String, Object> payload = new LinkedHashMap<>(defaultCreatePayload());
        payload.remove(key);
        return payload;
    }

    @Test
    void createRejectsMissingInvalidAndOversizedFields() throws Exception {
        List<Map<String, Object>> invalidPayloads = new ArrayList<>();
        invalidPayloads.add(withoutField("roomId"));
        invalidPayloads.add(withField("roomId", null));
        invalidPayloads.add(withoutField("type"));
        invalidPayloads.add(withField("type", ""));
        invalidPayloads.add(withField("type", "OTHER"));
        invalidPayloads.add(withoutField("category"));
        invalidPayloads.add(withField("category", "   "));
        invalidPayloads.add(withField("category", "类".repeat(41)));
        invalidPayloads.add(withoutField("title"));
        invalidPayloads.add(withField("title", "   "));
        invalidPayloads.add(withField("title", "标".repeat(121)));
        invalidPayloads.add(withoutField("content"));
        invalidPayloads.add(withField("content", "   "));
        invalidPayloads.add(withField("content", "内".repeat(2001)));
        invalidPayloads.add(withoutField("contactPhone"));
        invalidPayloads.add(withField("contactPhone", "   "));
        invalidPayloads.add(withField("contactPhone", "abc123"));
        invalidPayloads.add(withField("contactPhone", "12345"));
        invalidPayloads.add(withField("contactPhone", "1".repeat(21)));

        int before = countRows("SELECT COUNT(*) FROM appeals");
        for (Map<String, Object> payload : invalidPayloads) {
            MvcResult result = postCreate("owner1", payload);
            expectError(result, 400);
        }
        // 缺少请求体 / 非法 JSON / 非 JSON Content-Type
        expectError(postCreate("owner1", null), 400);
        MvcResult malformed = mockMvc.perform(post("/api/appeals")
                        .header("Authorization", bearer("owner1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not-json"))
                .andReturn();
        expectError(malformed, 400);

        assertThat(countRows("SELECT COUNT(*) FROM appeals")).isEqualTo(before);
        assertThat(before).isEqualTo(6);
    }

    @Test
    void createAcceptsExactBoundaryLengths() throws Exception {
        String title = "标".repeat(120);
        String content = "内".repeat(2000);
        String category = "类".repeat(40);
        String phone = "13800000011-12345678"; // 20 位，允许数字/连字符
        assertThat(phone).hasSize(20);
        Map<String, Object> payload = createPayload(1L, "APPEAL", category, title, content, phone);
        MvcResult result = postCreate("owner1", payload);
        JsonNode created = okData(result);
        long id = created.path("id").asLong();
        assertThat(created.path("title").asText()).hasSize(120).isEqualTo(title);
        assertThat(created.path("content").asText()).hasSize(2000).isEqualTo(content);
        assertThat(created.path("category").asText()).hasSize(40).isEqualTo(category);
        assertThat(created.path("contactPhone").asText()).isEqualTo(phone);
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT CHAR_LENGTH(title) AS title_len, CHAR_LENGTH(content) AS content_len, "
                        + "CHAR_LENGTH(category) AS category_len, contact_phone FROM appeals WHERE id = ?", id);
        assertThat(number(row, "title_len")).isEqualTo(120L);
        assertThat(number(row, "content_len")).isEqualTo(2000L);
        assertThat(number(row, "category_len")).isEqualTo(40L);
        assertThat(row.get("contact_phone")).isEqualTo(phone);
    }

    @Test
    void replyRequiresNonBlankResultWithinLength() throws Exception {
        JsonNode created = createAppeal("owner1", 1L);
        long id = created.path("id").asLong();
        okData(postAction("staff1", id, "accept"));
        okData(postAction("staff1", id, "process"));

        expectError(postAction("staff1", id, "reply", Map.of()), 400);
        expectError(postAction("staff1", id, "reply", Map.of("result", "   ")), 400);
        expectError(postAction("staff1", id, "reply", Map.of("result", "结".repeat(1001))), 400);
        expectError(postAction("staff1", id, "reply"), 400);
        MvcResult malformed = mockMvc.perform(post("/api/appeals/" + id + "/reply")
                        .header("Authorization", bearer("staff1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not-json"))
                .andReturn();
        expectError(malformed, 400);

        // 校验失败不得改变状态或写入结果/事件
        JsonNode stillProcessing = okData(getAppeal("staff1", id));
        assertThat(stillProcessing.path("status").asText()).isEqualTo("PROCESSING");
        assertThat(stillProcessing.path("result").isNull()).isTrue();
        assertThat(stillProcessing.path("repliedAt").isNull()).isTrue();
        assertThat(stillProcessing.path("events").size()).isEqualTo(3);

        // 恰好 1000 字符合法
        String result = "果".repeat(1000);
        JsonNode replied = okData(postAction("staff1", id, "reply", Map.of("result", result)));
        assertThat(replied.path("status").asText()).isEqualTo("REPLIED");
        assertThat(replied.path("result").asText()).hasSize(1000).isEqualTo(result);
        assertThat(replied.path("repliedAt").isNull()).isFalse();
        assertThat(lastEvent(replied).path("description").asText()).hasSizeLessThanOrEqualTo(1000);
        assertThat(countRows("SELECT CHAR_LENGTH(result) FROM appeals WHERE id = ?", id)).isEqualTo(1000);
    }

    @Test
    void superviseReasonOverLimitIsRejectedWithoutSideEffects() throws Exception {
        JsonNode created = createAppeal("owner1", 1L);
        long id = created.path("id").asLong();

        expectError(postAction("owner1", id, "supervise", Map.of("reason", "原".repeat(501))), 400);

        JsonNode unchanged = okData(getAppeal("owner1", id));
        assertThat(unchanged.path("superviseCount").asInt()).isZero();
        assertThat(unchanged.path("lastSupervisedAt").isNull()).isTrue();
        assertThat(unchanged.path("supervisions").size()).isZero();
        assertThat(unchanged.path("events").size()).isEqualTo(1);
        assertThat(countRows("SELECT supervise_count FROM appeals WHERE id = ?", id)).isZero();
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions WHERE appeal_id = ?", id)).isZero();

        // 恰好 500 字符合法
        String reason = "督".repeat(500);
        JsonNode supervised = okData(postAction("owner1", id, "supervise", Map.of("reason", reason)));
        assertThat(supervised.path("superviseCount").asInt()).isEqualTo(1);
        assertThat(supervised.path("supervisions").get(0).path("reason").asText()).isEqualTo(reason);
        assertThat(lastEvent(supervised).path("description").asText()).hasSizeLessThanOrEqualTo(1000);
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions WHERE appeal_id = ?", id)).isEqualTo(1);
    }

    @Test
    void invalidQueryAndPathVariableTypesReturn400() throws Exception {
        expectError(listAppeals("staff1", Map.of("page", "abc")), 400);
        expectError(listAppeals("staff1", Map.of("size", "abc")), 400);
        expectError(listAppeals("staff1", Map.of("communityId", "abc")), 400);
        expectError(getAppeal("staff1", -1L), 404);
        MvcResult badId = mockMvc.perform(get("/api/appeals/abc")
                        .header("Authorization", bearer("staff1")))
                .andReturn();
        expectError(badId, 400);
        MvcResult badAction = mockMvc.perform(post("/api/appeals/abc/accept")
                        .header("Authorization", bearer("staff1")))
                .andReturn();
        expectError(badAction, 400);
    }
}
