package com.community.property.billing.service;

import com.community.property.audit.service.AuditService;
import com.community.property.billing.constant.BillingConstants;
import com.community.property.billing.dto.BillGenerateRequest;
import com.community.property.billing.dto.BillGenerateResult;
import com.community.property.billing.dto.OverdueResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 费用账单调度：
 * - 每日逾期扫描（app.billing.scan-cron，默认 0 5 0 * * *）；
 * - 每月 1 日自动生成当月账单（app.billing.generate-cron，默认 0 15 0 1 * *）；
 * - 应用启动完成后补齐当前月账单并执行逾期扫描（幂等）。
 *
 * 仅 app.scheduling.enabled=true 时注册；测试 profile 关闭调度，避免测试依赖定时器。
 * 系统自动操作统一使用 AuditService.recordSystem 记录审计（手动接口由 @Audit 记录）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class BillingScheduler {

    private final BillService billService;
    private final AuditService auditService;

    @Scheduled(cron = "${app.billing.scan-cron:0 5 0 * * *}")
    public void scheduledOverdueScan() {
        executeOverdueScan("schedule");
    }

    @Scheduled(cron = "${app.billing.generate-cron:0 15 0 1 * *}")
    public void scheduledMonthlyGenerate() {
        executeMonthlyGenerate("schedule");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        // 启动补齐当前月账单 + 逾期扫描；两步各自捕获异常，避免影响应用启动
        executeMonthlyGenerate("startup");
        executeOverdueScan("startup");
    }

    private void executeMonthlyGenerate(String trigger) {
        String period = YearMonth.now(BillingConstants.BILLING_ZONE).toString();
        try {
            BillGenerateRequest request = new BillGenerateRequest();
            request.setPeriod(period);
            BillGenerateResult result = billService.generate(request);
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("period", result.getPeriod());
            detail.put("created", result.getCreated());
            detail.put("skipped", result.getSkipped());
            detail.put("totalAmount", result.getTotalAmount());
            detail.put("trigger", trigger);
            auditService.recordSystem("生成月度账单", "费用账单", null,
                    "系统自动生成 " + result.getPeriod() + " 月度账单，新增 " + result.getCreated()
                            + " 张，跳过 " + result.getSkipped() + " 张",
                    detail);
            log.info("[billing] auto-generate trigger={} period={} created={} skipped={} totalAmount={}",
                    trigger, result.getPeriod(), result.getCreated(), result.getSkipped(), result.getTotalAmount());
        } catch (Exception e) {
            log.error("[billing] auto-generate failed, trigger={} period={}", trigger, period, e);
        }
    }

    private void executeOverdueScan(String trigger) {
        try {
            OverdueResult result = billService.markOverdue();
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("affected", result.getAffected());
            detail.put("trigger", trigger);
            auditService.recordSystem("标记逾期账单", "费用账单", null,
                    "系统自动标记逾期账单，影响 " + result.getAffected() + " 张",
                    detail);
            log.info("[billing] overdue scan trigger={} affected={}", trigger, result.getAffected());
        } catch (Exception e) {
            log.error("[billing] overdue scan failed, trigger={}", trigger, e);
        }
    }
}
