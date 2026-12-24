package com.community.property.fund.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
import com.community.property.fund.dto.FundDepositCreateRequest;
import com.community.property.fund.dto.FundExpenditureCreateRequest;
import com.community.property.fund.dto.FundQuery;
import com.community.property.fund.service.FundService;
import com.community.property.fund.vo.FundDepositVO;
import com.community.property.fund.vo.FundExpenditureVO;
import com.community.property.fund.vo.FundPublicVO;
import com.community.property.fund.vo.FundReconcileVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 大修基金接口（docs/API.md 第 9 节）。
 * 公示接口公开访问（SecurityConfig 已放行 /api/fund/public/**）；其余管理接口仅 STAFF/ADMIN。
 */
@RestController
@RequestMapping("/api/fund")
@RequiredArgsConstructor
public class FundController {

    private final FundService fundService;

    /**
     * 公共公示：无需登录。GET /api/fund/public?communityId=&buildingId=
     */
    @GetMapping("/public")
    public ApiResponse<FundPublicVO> publicFund(@RequestParam(required = false) Long communityId,
                                                @RequestParam(required = false) Long buildingId) {
        return ApiResponse.ok(fundService.getPublicFund(communityId, buildingId));
    }

    @GetMapping("/deposits")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ApiResponse<PageResult<FundDepositVO>> pageDeposits(@ModelAttribute FundQuery query) {
        return ApiResponse.ok(fundService.pageDeposits(query));
    }

    @GetMapping("/expenditures")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ApiResponse<PageResult<FundExpenditureVO>> pageExpenditures(@ModelAttribute FundQuery query) {
        return ApiResponse.ok(fundService.pageExpenditures(query));
    }

    @PostMapping("/deposits")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "登记大修基金缴存", resourceType = "大修基金", summary = "登记大修基金缴存")
    public ApiResponse<FundDepositVO> createDeposit(@Valid @RequestBody FundDepositCreateRequest request) {
        return ApiResponse.ok(fundService.createDeposit(request));
    }

    @PostMapping("/expenditures")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "登记大修基金支出", resourceType = "大修基金", summary = "登记大修基金支出")
    public ApiResponse<FundExpenditureVO> createExpenditure(@Valid @RequestBody FundExpenditureCreateRequest request) {
        return ApiResponse.ok(fundService.createExpenditure(request));
    }

    /**
     * 对账：重新汇总各楼栋流水并与台账比对，不自动改账。可选 communityId 限定范围（不传则全部楼栋）。
     */
    @PostMapping("/reconcile")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "校验大修基金账目", resourceType = "大修基金", summary = "校验大修基金账目")
    public ApiResponse<FundReconcileVO> reconcile(@RequestParam(required = false) Long communityId) {
        return ApiResponse.ok(fundService.reconcile(communityId));
    }
}
