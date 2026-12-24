package com.community.property.appeal.controller;

import com.community.property.appeal.dto.AppealCreateRequest;
import com.community.property.appeal.dto.AppealQuery;
import com.community.property.appeal.dto.AppealReplyRequest;
import com.community.property.appeal.dto.AppealSuperviseRequest;
import com.community.property.appeal.dto.AppealVO;
import com.community.property.appeal.service.AppealService;
import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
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
 * 便民诉求与投诉接口，契约见 docs/API.md 第 7 节。
 * 写操作统一以 resourceType="便民诉求" 记录 @Audit。
 */
@RestController
@RequestMapping("/api/appeals")
@RequiredArgsConstructor
public class AppealController {

    private static final String RESOURCE_TYPE = "便民诉求";

    private final AppealService appealService;

    @GetMapping
    public ApiResponse<PageResult<AppealVO>> page(@ModelAttribute AppealQuery query) {
        return ApiResponse.ok(appealService.page(query));
    }

    @GetMapping("/{id}")
    public ApiResponse<AppealVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(appealService.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('OWNER')")
    @Audit(action = "提交诉求/投诉", resourceType = RESOURCE_TYPE, summary = "提交便民诉求或投诉")
    public ApiResponse<AppealVO> create(@Valid @RequestBody AppealCreateRequest request) {
        return ApiResponse.ok(appealService.create(request));
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "受理诉求", resourceType = RESOURCE_TYPE, summary = "受理便民诉求/投诉")
    public ApiResponse<AppealVO> accept(@PathVariable Long id) {
        return ApiResponse.ok(appealService.accept(id));
    }

    @PostMapping("/{id}/process")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "开始处理诉求", resourceType = RESOURCE_TYPE, summary = "开始处理便民诉求/投诉")
    public ApiResponse<AppealVO> process(@PathVariable Long id) {
        return ApiResponse.ok(appealService.process(id));
    }

    @PostMapping("/{id}/reply")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "反馈诉求处理结果", resourceType = RESOURCE_TYPE, summary = "反馈便民诉求/投诉处理结果")
    public ApiResponse<AppealVO> reply(@PathVariable Long id, @Valid @RequestBody AppealReplyRequest request) {
        return ApiResponse.ok(appealService.reply(id, request));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','ADMIN')")
    @Audit(action = "办结诉求", resourceType = RESOURCE_TYPE, summary = "办结便民诉求/投诉")
    public ApiResponse<AppealVO> complete(@PathVariable Long id) {
        return ApiResponse.ok(appealService.complete(id));
    }

    @PostMapping("/{id}/supervise")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    @Audit(action = "督办诉求", resourceType = RESOURCE_TYPE, summary = "督办便民诉求/投诉")
    public ApiResponse<AppealVO> supervise(@PathVariable Long id,
                                           @RequestBody(required = false) @Valid AppealSuperviseRequest request) {
        return ApiResponse.ok(appealService.supervise(id, request));
    }
}
