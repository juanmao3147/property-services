package com.community.property.audit.controller;

import com.community.property.audit.dto.AuditLogQuery;
import com.community.property.audit.entity.AuditLog;
import com.community.property.audit.service.AuditService;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AuditLogController {

    private final AuditService auditService;

    @GetMapping
    public ApiResponse<PageResult<AuditLog>> page(@ModelAttribute AuditLogQuery query) {
        return ApiResponse.ok(auditService.page(query));
    }

    @GetMapping("/actions")
    public ApiResponse<List<String>> actions() {
        return ApiResponse.ok(auditService.actions());
    }
}
