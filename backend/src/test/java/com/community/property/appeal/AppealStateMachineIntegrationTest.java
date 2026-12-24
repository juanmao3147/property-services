package com.community.property.appeal;

import com.community.property.appeal.mapper.AppealMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 状态机：非法迁移 409 且不改数据；重复操作只成功一次；Mapper 条件 UPDATE 的并发语义。
 */
@Transactional
class AppealStateMachineIntegrationTest extends AppealTestSupport {

    @Autowired
    private AppealMapper appealMapper;

    @Test
    void illegalTransitionsReturn409WithoutChangingData() throws Exception {
        int eventsBefore = countRows("SELECT COUNT(*) FROM appeal_events");
        int notificationsBefore = countRows("SELECT COUNT(*) FROM notifications");
        int supervisionsBefore = countRows("SELECT COUNT(*) FROM appeal_supervisions");
        int appealsBefore = countRows("SELECT COUNT(*) FROM appeals");

        // 种子状态：1=COMPLETED 2=REPLIED 3=PROCESSING 4=PENDING 5=ACCEPTED 6=PENDING
        // accept 仅 PENDING
        for (long id : new long[]{1L, 2L, 3L, 5L}) {
            expectError(postAction("staff1", id, "accept"), 409);
        }
        // process 仅 ACCEPTED
        for (long id : new long[]{1L, 2L, 3L, 4L}) {
            expectError(postAction("staff1", id, "process"), 409);
        }
        // reply 仅 PROCESSING
        for (long id : new long[]{1L, 2L, 4L, 5L}) {
            expectError(postAction("staff1", id, "reply", Map.of("result", "非法反馈")), 409);
        }
        // complete 仅 REPLIED
        for (long id : new long[]{1L, 3L, 4L, 5L}) {
            expectError(postAction("staff1", id, "complete"), 409);
        }
        // 已办结不可督办
        expectError(postAction("admin", 1L, "supervise", Map.of("reason", "已办结")), 409);

        // 所有失败迁移不得写入事件/通知/督办，也不得改状态
        assertThat(countRows("SELECT COUNT(*) FROM appeal_events")).isEqualTo(eventsBefore);
        assertThat(countRows("SELECT COUNT(*) FROM notifications")).isEqualTo(notificationsBefore);
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions")).isEqualTo(supervisionsBefore);
        assertThat(countRows("SELECT COUNT(*) FROM appeals")).isEqualTo(appealsBefore);
        assertThat(statusOf(1L)).isEqualTo("COMPLETED");
        assertThat(statusOf(2L)).isEqualTo("REPLIED");
        assertThat(statusOf(3L)).isEqualTo("PROCESSING");
        assertThat(statusOf(4L)).isEqualTo("PENDING");
        assertThat(statusOf(5L)).isEqualTo("ACCEPTED");
        assertThat(statusOf(6L)).isEqualTo("PENDING");
        assertThat(countRows("SELECT supervise_count FROM appeals WHERE id = 1")).isEqualTo(1);
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions WHERE appeal_id = 1")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT result FROM appeals WHERE id = 2", String.class))
                .contains("已核实并联系车主挪车");

        // 每次失败迁移均写入 FAILURE 审计（4+4+4+4+1=17）；失败记录不回填 resourceId，可用 path 定位
        assertThat(countRows("SELECT COUNT(*) FROM audit_logs WHERE resource_type = '便民诉求' AND result = 'FAILURE'"))
                .isEqualTo(17);
        Map<String, Object> failure = jdbcTemplate.queryForMap(
                "SELECT action, username, result, path FROM audit_logs "
                        + "WHERE resource_type = '便民诉求' AND action = '受理诉求' AND path = ? "
                        + "AND result = 'FAILURE' ORDER BY id DESC LIMIT 1",
                "/api/appeals/2/accept");
        assertThat(failure.get("username")).isEqualTo("staff1");
        assertThat(failure.get("path")).isEqualTo("/api/appeals/2/accept");
    }

    @Test
    void repeatedActionsCanOnlySucceedOnce() throws Exception {
        JsonNode created = createAppeal("owner1", 1L);
        long id = created.path("id").asLong();

        okData(postAction("staff1", id, "accept"));
        expectError(postAction("staff1", id, "accept"), 409);
        expectError(postAction("admin", id, "accept"), 409);

        okData(postAction("staff1", id, "process"));
        expectError(postAction("staff1", id, "process"), 409);

        okData(postAction("staff1", id, "reply", Map.of("result", "首次反馈结果")));
        expectError(postAction("staff1", id, "reply", Map.of("result", "重复反馈结果")), 409);

        okData(postAction("owner1", id, "complete"));
        expectError(postAction("owner1", id, "complete"), 409);
        expectError(postAction("staff1", id, "complete"), 409);
        expectError(postAction("admin", id, "supervise", Map.of("reason", "已办结")), 409);
        expectError(postAction("owner1", id, "supervise", Map.of("reason", "已办结")), 409);

        // 只有一条成功链路：事件各一次，结果保留首次反馈，督办次数为 0
        JsonNode detail = okData(getAppeal("owner1", id));
        assertThat(eventTypes(detail)).containsExactly(
                "SUBMITTED", "ACCEPTED", "PROCESSING", "REPLIED", "COMPLETED");
        assertThat(detail.path("result").asText()).isEqualTo("首次反馈结果");
        assertThat(detail.path("handlerName").asText()).isEqualTo("张敏");
        assertThat(detail.path("superviseCount").asInt()).isZero();
        assertThat(detail.path("completedAt").isNull()).isFalse();
        assertThat(detail.path("repliedAt").isNull()).isFalse();
        assertThat(countRows("SELECT COUNT(*) FROM appeal_events WHERE appeal_id = ?", id)).isEqualTo(5);
        assertThat(countRows("SELECT COUNT(*) FROM appeal_supervisions WHERE appeal_id = ?", id)).isZero();
    }

    @Test
    void statusTransitionsUseConditionalUpdate() {
        LocalDateTime now = LocalDateTime.now();

        // 种子 id=5 为 ACCEPTED：开始处理首次 1 行，再次 0 行；对非 PENDING 的受理不生效
        assertThat(appealMapper.startProcessing(5L, now)).isEqualTo(1);
        assertThat(appealMapper.startProcessing(5L, now)).isZero();
        assertThat(appealMapper.accept(5L, 2L, "张敏", now)).isZero();
        assertThat(appealMapper.complete(5L, now)).isZero();

        // 种子 id=4 为 PENDING：受理首次 1 行，再次 0 行；非 ACCEPTED 的 process 不生效
        assertThat(appealMapper.accept(4L, 2L, "张敏", now)).isEqualTo(1);
        assertThat(appealMapper.accept(4L, 2L, "张敏", now)).isZero();
        assertThat(appealMapper.startProcessing(4L, now)).isEqualTo(1);
        assertThat(appealMapper.startProcessing(4L, now)).isZero();

        // 种子 id=3 为 PROCESSING：反馈首次 1 行，再次 0 行；随后办结首次 1 行、再次 0 行
        assertThat(appealMapper.reply(3L, "条件更新反馈", now)).isEqualTo(1);
        assertThat(appealMapper.reply(3L, "条件更新反馈", now)).isZero();
        assertThat(appealMapper.complete(3L, now)).isEqualTo(1);
        assertThat(appealMapper.complete(3L, now)).isZero();

        // 督办：未办结可重复累计（每次 1 行），已办结（种子 id=1）不生效
        assertThat(appealMapper.supervise(4L, now)).isEqualTo(1);
        assertThat(appealMapper.supervise(4L, now)).isEqualTo(1);
        assertThat(appealMapper.supervise(1L, now)).isZero();
    }

    private String statusOf(long id) {
        return jdbcTemplate.queryForObject("SELECT status FROM appeals WHERE id = ?", String.class, id);
    }
}
