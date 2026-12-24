package com.community.property.fund;

import com.community.property.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 并发登记安全（不使用测试事务，以便多线程各自提交真实事务；finally 中恢复 seed 状态）。
 * 覆盖：并发支出不超支/不出现负余额；并发缴存不丢更新。
 */
class FundConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final int THREADS = 6;
    private static final int BUILDING_ID = 3;
    private static final int DEPOSIT_BUILDING_ID = 2;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void concurrentExpendituresNeverOverdrawBuildingBalance() throws Exception {
        // 3 号楼初始余额 80000.00，6 个线程各支出 30000.00：最多 2 笔成功，其余必须 409
        String auth = bearer("staff1");
        List<Callable<MvcResult>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            final int index = i;
            tasks.add(() -> {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("buildingId", BUILDING_ID);
                body.put("projectName", "并发支出测试-" + index);
                body.put("amount", new BigDecimal("30000.00"));
                body.put("expenseDate", LocalDate.now().toString());
                body.put("supplier", "并发测试供应商");
                body.put("voucherNo", "FE-CONC-" + index);
                return mockMvc.perform(post("/api/fund/expenditures")
                                .header("Authorization", auth)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(body)))
                        .andReturn();
            });
        }

        try {
            List<MvcResult> results = runConcurrently(tasks);
            int success = 0;
            int conflict = 0;
            for (MvcResult result : results) {
                int status = result.getResponse().getStatus();
                if (status == 200) {
                    success++;
                    assertThat(body(result).path("code").asInt()).isZero();
                } else if (status == 409) {
                    conflict++;
                    assertThat(body(result).path("code").asInt()).isEqualTo(409);
                    assertThat(body(result).path("message").asText()).isEqualTo("大修基金余额不足");
                } else {
                    fail("unexpected status " + status + ": " + result.getResponse().getContentAsString());
                }
            }
            assertThat(success).as("成功笔数").isEqualTo(2);
            assertThat(conflict).as("余额不足笔数").isEqualTo(4);

            // 台账：80000 - 2*30000 = 20000；流水恰好 2 条；无负余额
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT balance FROM fund_accounts WHERE building_id = ?", BigDecimal.class, BUILDING_ID))
                    .isEqualByComparingTo("20000.00");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT expenditure_total FROM fund_accounts WHERE building_id = ?", BigDecimal.class, BUILDING_ID))
                    .isEqualByComparingTo("60000.00");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT deposit_total FROM fund_accounts WHERE building_id = ?", BigDecimal.class, BUILDING_ID))
                    .isEqualByComparingTo("80000.00");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM fund_expenditures WHERE voucher_no LIKE 'FE-CONC-%'", Long.class))
                    .isEqualTo(2L);
            // 流水汇总与台账一致
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COALESCE(SUM(amount), 0) FROM fund_expenditures WHERE building_id = ?",
                    BigDecimal.class, BUILDING_ID)).isEqualByComparingTo("60000.00");
        } finally {
            cleanupExpenditureScenario();
        }
    }

    @Test
    void concurrentDepositsDoNotLoseUpdates() throws Exception {
        // 2 号楼初始缴存 150000，6 个线程各缴存 1000.25：缴存合计 +6001.50，余额 +6001.50
        String auth = bearer("staff1");
        List<Callable<MvcResult>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            final int index = i;
            tasks.add(() -> {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("buildingId", DEPOSIT_BUILDING_ID);
                body.put("depositorName", "并发缴存业主-" + index);
                body.put("roomNo", "2-10" + index);
                body.put("amount", new BigDecimal("1000.25"));
                body.put("depositDate", LocalDate.now().toString());
                body.put("voucherNo", "FD-CONC-" + index);
                body.put("remark", "并发缴存测试");
                return mockMvc.perform(post("/api/fund/deposits")
                                .header("Authorization", auth)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(body)))
                        .andReturn();
            });
        }

        try {
            List<MvcResult> results = runConcurrently(tasks);
            for (MvcResult result : results) {
                assertThat(result.getResponse().getStatus())
                        .as("concurrent deposit response: %s", result.getResponse().getContentAsString())
                        .isEqualTo(200);
                assertThat(body(result).path("code").asInt()).isZero();
            }

            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM fund_deposits WHERE voucher_no LIKE 'FD-CONC-%'", Long.class))
                    .isEqualTo(6L);
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COUNT(DISTINCT voucher_no) FROM fund_deposits WHERE voucher_no LIKE 'FD-CONC-%'", Long.class))
                    .isEqualTo(6L);
            // 150000 + 6 * 1000.25 = 156001.50；余额 110000 + 6001.50 = 116001.50
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT deposit_total FROM fund_accounts WHERE building_id = ?",
                    BigDecimal.class, DEPOSIT_BUILDING_ID)).isEqualByComparingTo("156001.50");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT expenditure_total FROM fund_accounts WHERE building_id = ?",
                    BigDecimal.class, DEPOSIT_BUILDING_ID)).isEqualByComparingTo("40000.00");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT balance FROM fund_accounts WHERE building_id = ?",
                    BigDecimal.class, DEPOSIT_BUILDING_ID)).isEqualByComparingTo("116001.50");
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT COALESCE(SUM(amount), 0) FROM fund_deposits WHERE voucher_no LIKE 'FD-CONC-%'",
                    BigDecimal.class)).isEqualByComparingTo("6001.50");
        } finally {
            cleanupDepositScenario();
        }
    }

    // ---------------------------------------------------------------- helpers

    private List<MvcResult> runConcurrently(List<Callable<MvcResult>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        try {
            for (Callable<MvcResult> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(20, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            assertThat(ready.await(20, TimeUnit.SECONDS)).as("所有并发线程就绪").isTrue();
            start.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            start.countDown();
            for (Future<MvcResult> future : futures) {
                try {
                    future.get(60, TimeUnit.SECONDS);
                } catch (Exception ignored) {
                    // 失败的 future 交由断言/异常报告；此处只确保线程结束后再清理
                }
            }
            pool.shutdownNow();
            pool.awaitTermination(30, TimeUnit.SECONDS);
        }
    }

    private void cleanupExpenditureScenario() {
        jdbcTemplate.update("DELETE FROM fund_expenditures WHERE voucher_no LIKE 'FE-CONC-%'");
        jdbcTemplate.update("DELETE FROM audit_logs WHERE action = '登记大修基金支出' AND detail LIKE '%FE-CONC-%'");
        jdbcTemplate.update("UPDATE fund_accounts SET deposit_total = 80000.00, expenditure_total = 0.00, "
                + "balance = 80000.00 WHERE building_id = ?", BUILDING_ID);
    }

    private void cleanupDepositScenario() {
        jdbcTemplate.update("DELETE FROM fund_deposits WHERE voucher_no LIKE 'FD-CONC-%'");
        jdbcTemplate.update("DELETE FROM audit_logs WHERE action = '登记大修基金缴存' AND detail LIKE '%FD-CONC-%'");
        jdbcTemplate.update("UPDATE fund_accounts SET deposit_total = 150000.00, expenditure_total = 40000.00, "
                + "balance = 110000.00 WHERE building_id = ?", DEPOSIT_BUILDING_ID);
    }
}
