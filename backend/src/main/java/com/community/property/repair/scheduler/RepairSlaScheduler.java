package com.community.property.repair.scheduler;

import com.community.property.audit.service.AuditService;
import com.community.property.repair.constant.RepairConstants;
import com.community.property.repair.dto.RepairSlaScanResult;
import com.community.property.repair.service.RepairService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 报修 SLA 定时扫描：按固定延迟执行，仅在产生提醒或升级时写系统审计，避免空跑刷屏。
 * 测试 profile（app.scheduling.enabled=false）下不会创建该 Bean。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class RepairSlaScheduler {

    private final RepairService repairService;
    private final AuditService auditService;

    @Scheduled(fixedDelayString = "${app.repair.scan-fixed-delay-ms:60000}",
            initialDelayString = "${app.repair.scan-initial-delay-ms:15000}")
    public void scanSlaTimeouts() {
        try {
            RepairSlaScanResult result = repairService.scanSlaTimeouts();
            if (result.getReminded() > 0 || result.getEscalated() > 0) {
                auditService.recordSystem("报修SLA超时扫描", RepairConstants.RESOURCE_TYPE, null,
                        "自动扫描：超时提醒 " + result.getReminded() + " 条，超时升级 " + result.getEscalated() + " 条",
                        result);
            }
        } catch (Exception e) {
            log.error("Repair SLA scheduled scan failed", e);
        }
    }
}
