package com.community.property.repair.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.repair.dto.RepairEscalateRequest;
import com.community.property.repair.dto.RepairSlaScanResult;
import com.community.property.repair.dto.RepairVO;
import com.community.property.repair.service.RepairService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 报修工单管理接口（仅 ADMIN）：手动升级与手动 SLA 扫描。
 */
@RestController
@RequestMapping("/api/admin/repairs")
@RequiredArgsConstructor
public class RepairAdminController {

    private static final String RESOURCE_TYPE = "报修工单";

    private final RepairService repairService;

    @PostMapping("/{id}/escalate")
    @PreAuthorize("hasRole('ADMIN')")
    @Audit(action = "升级报修工单", resourceType = RESOURCE_TYPE, summary = "升级报修工单")
    public ApiResponse<RepairVO> escalate(@PathVariable Long id,
                                          @Valid @RequestBody(required = false) RepairEscalateRequest request) {
        return ApiResponse.ok(repairService.escalate(id, request));
    }

    /**
     * 手动触发一次 SLA 扫描：审计由 @Audit 切面记录，服务内部不再写系统审计。
     */
    @PostMapping("/sla-scan")
    @PreAuthorize("hasRole('ADMIN')")
    @Audit(action = "执行报修SLA超时扫描", resourceType = RESOURCE_TYPE, summary = "执行报修SLA超时扫描")
    public ApiResponse<RepairSlaScanResult> scanSla() {
        return ApiResponse.ok(repairService.scanSlaTimeouts());
    }
}
