package com.community.property.billing.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.billing.dto.BillGenerateRequest;
import com.community.property.billing.dto.BillGenerateResult;
import com.community.property.billing.dto.BillQuery;
import com.community.property.billing.dto.BillVO;
import com.community.property.billing.dto.OverdueResult;
import com.community.property.billing.dto.PayRequest;
import com.community.property.billing.dto.PaymentVO;
import com.community.property.billing.service.BillService;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bills")
@RequiredArgsConstructor
public class BillController {

    private final BillService billService;

    @GetMapping
    public ApiResponse<PageResult<BillVO>> page(BillQuery query) {
        return ApiResponse.ok(billService.page(query));
    }

    @GetMapping("/{id}")
    public ApiResponse<BillVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(billService.detail(id));
    }

    @PostMapping("/generate")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "生成月度账单", resourceType = "费用账单", summary = "生成月度账单")
    public ApiResponse<BillGenerateResult> generate(@Valid @RequestBody BillGenerateRequest request) {
        return ApiResponse.ok(billService.generate(request));
    }

    @PostMapping("/mark-overdue")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "标记逾期账单", resourceType = "费用账单", summary = "标记逾期账单")
    public ApiResponse<OverdueResult> markOverdue() {
        return ApiResponse.ok(billService.markOverdue());
    }

    @PostMapping("/{id}/pay")
    @Audit(action = "登记缴费", resourceType = "费用账单", summary = "登记缴费")
    public ApiResponse<PaymentVO> pay(@PathVariable Long id, @Valid @RequestBody PayRequest request) {
        return ApiResponse.ok(billService.pay(id, request));
    }
}
