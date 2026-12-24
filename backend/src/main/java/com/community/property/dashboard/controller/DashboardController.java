package com.community.property.dashboard.controller;

import com.community.property.common.api.ApiResponse;
import com.community.property.dashboard.dto.DashboardVO;
import com.community.property.dashboard.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统计看板接口（docs/API.md 第 10 节）。
 *
 * <p>只读接口，无需审计；STAFF / ADMIN 可访问，OWNER 返回 403。</p>
 */
@RestController
@RequestMapping("/api/admin/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ApiResponse<DashboardVO> dashboard(@RequestParam(required = false) Long communityId,
                                              @RequestParam(required = false) String startDate,
                                              @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(dashboardService.getDashboard(communityId, startDate, endDate));
    }
}
