package com.community.property.billing;

import com.community.property.audit.service.AuditService;
import com.community.property.billing.dto.BillGenerateRequest;
import com.community.property.billing.dto.BillGenerateResult;
import com.community.property.billing.dto.OverdueResult;
import com.community.property.billing.service.BillService;
import com.community.property.billing.service.BillingScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 调度器条件注册与系统审计（不启动完整容器、不开启调度，避免测试依赖定时器或污染数据库）：
 * - app.scheduling.enabled=false 不注册；
 * - true 注册；
 * - 启动补齐调用当前月生成 + 逾期扫描，并写 AuditService.recordSystem；
 * - 定时方法同样走系统审计；单步失败不影响另一项/应用启动。
 */
class BillingSchedulerUnitTest {

    private static final String CURRENT_PERIOD = YearMonth.now(ZoneId.of("Asia/Shanghai")).toString();

    private final BillService billService = mock(BillService.class);
    private final AuditService auditService = mock(AuditService.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(BillService.class, () -> billService)
            .withBean(AuditService.class, () -> auditService)
            .withUserConfiguration(BillingScheduler.class);

    @Test
    void beanIsNotRegisteredWhenSchedulingDisabled() {
        runner.withPropertyValues("app.scheduling.enabled=false").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(BillingScheduler.class);
        });
    }

    @Test
    void beanIsRegisteredWhenSchedulingEnabled() {
        runner.withPropertyValues("app.scheduling.enabled=true").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(BillingScheduler.class);
        });
    }

    @Test
    void startupCatchUpGeneratesCurrentMonthThenMarksOverdueWithSystemAudit() {
        when(billService.generate(any(BillGenerateRequest.class))).thenReturn(BillGenerateResult.builder()
                .period(CURRENT_PERIOD).created(0).skipped(10)
                .totalAmount(new BigDecimal("0.00")).build());
        when(billService.markOverdue()).thenReturn(OverdueResult.builder().affected(0).build());

        runner.withPropertyValues("app.scheduling.enabled=true").run(context -> {
            BillingScheduler scheduler = context.getBean(BillingScheduler.class);
            scheduler.onApplicationReady();

            ArgumentCaptor<BillGenerateRequest> requestCaptor = ArgumentCaptor.forClass(BillGenerateRequest.class);
            verify(billService).generate(requestCaptor.capture());
            assertThat(requestCaptor.getValue().getPeriod()).isEqualTo(CURRENT_PERIOD);
            assertThat(requestCaptor.getValue().getCommunityId()).isNull();
            verify(billService).markOverdue();

            verify(auditService).recordSystem(eq("生成月度账单"), eq("费用账单"), isNull(),
                    anyString(), any());
            verify(auditService).recordSystem(eq("标记逾期账单"), eq("费用账单"), isNull(),
                    anyString(), any());
        });
    }

    @Test
    void scheduledTasksUseSameIdempotentOperationsAndSystemAudit() {
        when(billService.generate(any(BillGenerateRequest.class))).thenReturn(BillGenerateResult.builder()
                .period(CURRENT_PERIOD).created(0).skipped(10)
                .totalAmount(new BigDecimal("0.00")).build());
        when(billService.markOverdue()).thenReturn(OverdueResult.builder().affected(0).build());

        runner.withPropertyValues("app.scheduling.enabled=true").run(context -> {
            BillingScheduler scheduler = context.getBean(BillingScheduler.class);
            scheduler.scheduledMonthlyGenerate();
            scheduler.scheduledOverdueScan();

            verify(billService).generate(any(BillGenerateRequest.class));
            verify(billService).markOverdue();
            verify(auditService).recordSystem(eq("生成月度账单"), eq("费用账单"), isNull(),
                    anyString(), any());
            verify(auditService).recordSystem(eq("标记逾期账单"), eq("费用账单"), isNull(),
                    anyString(), any());
        });
    }

    @Test
    void startupCatchUpSwallowsGenerateFailureButStillRunsOverdueScan() {
        when(billService.generate(any(BillGenerateRequest.class)))
                .thenThrow(new RuntimeException("模拟生成失败"));
        when(billService.markOverdue()).thenReturn(OverdueResult.builder().affected(2).build());

        runner.withPropertyValues("app.scheduling.enabled=true").run(context -> {
            BillingScheduler scheduler = context.getBean(BillingScheduler.class);
            assertThatCode(scheduler::onApplicationReady).doesNotThrowAnyException();

            verify(billService).markOverdue();
            verify(auditService).recordSystem(eq("标记逾期账单"), eq("费用账单"), isNull(),
                    anyString(), any());
            verify(auditService, never()).recordSystem(eq("生成月度账单"), anyString(), any(),
                    anyString(), any());
        });
    }
}
