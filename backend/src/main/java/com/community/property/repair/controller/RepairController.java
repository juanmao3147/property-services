package com.community.property.repair.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
import com.community.property.repair.dto.RepairAcceptRequest;
import com.community.property.repair.dto.RepairCompleteRequest;
import com.community.property.repair.dto.RepairCreateRequest;
import com.community.property.repair.dto.RepairEvaluateRequest;
import com.community.property.repair.dto.RepairQuery;
import com.community.property.repair.dto.RepairRejectRequest;
import com.community.property.repair.dto.RepairVO;
import com.community.property.repair.service.RepairService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 报修工单接口（业主端 + 物业端共用），接口约定见 docs/API.md 第 6 节。
 */
@RestController
@RequestMapping("/api/repairs")
@RequiredArgsConstructor
public class RepairController {

    private static final String RESOURCE_TYPE = "报修工单";

    private final RepairService repairService;

    @GetMapping
    public ApiResponse<PageResult<RepairVO>> page(@ModelAttribute RepairQuery query) {
        return ApiResponse.ok(repairService.page(query));
    }

    @GetMapping("/{id}")
    public ApiResponse<RepairVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(repairService.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('OWNER')")
    @Audit(action = "提交报修工单", resourceType = RESOURCE_TYPE, summary = "提交报修工单")
    public ApiResponse<RepairVO> submit(@Valid @RequestBody RepairCreateRequest request) {
        return ApiResponse.ok(repairService.submit(request));
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "受理并派工报修", resourceType = RESOURCE_TYPE, summary = "受理并派工报修")
    public ApiResponse<RepairVO> accept(@PathVariable Long id,
                                        @Valid @RequestBody(required = false) RepairAcceptRequest request) {
        return ApiResponse.ok(repairService.accept(id, request));
    }

    @PostMapping("/{id}/start")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "开始维修", resourceType = RESOURCE_TYPE, summary = "开始维修")
    public ApiResponse<RepairVO> start(@PathVariable Long id) {
        return ApiResponse.ok(repairService.start(id));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "提交维修完成", resourceType = RESOURCE_TYPE, summary = "提交维修完成")
    public ApiResponse<RepairVO> complete(@PathVariable Long id,
                                          @Valid @RequestBody RepairCompleteRequest request) {
        return ApiResponse.ok(repairService.complete(id, request));
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasRole('OWNER')")
    @Audit(action = "确认报修结果", resourceType = RESOURCE_TYPE, summary = "确认报修结果")
    public ApiResponse<RepairVO> confirm(@PathVariable Long id) {
        return ApiResponse.ok(repairService.confirm(id));
    }

    @PostMapping("/{id}/evaluate")
    @PreAuthorize("hasRole('OWNER')")
    @Audit(action = "提交服务评价", resourceType = RESOURCE_TYPE, summary = "提交服务评价")
    public ApiResponse<RepairVO> evaluate(@PathVariable Long id,
                                          @Valid @RequestBody RepairEvaluateRequest request) {
        return ApiResponse.ok(repairService.evaluate(id, request));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('OWNER')")
    @Audit(action = "业主申请重新处理", resourceType = RESOURCE_TYPE, summary = "业主申请重新处理")
    public ApiResponse<RepairVO> reject(@PathVariable Long id,
                                        @Valid @RequestBody RepairRejectRequest request) {
        return ApiResponse.ok(repairService.reject(id, request));
    }
}
