package com.community.property.billing.controller;

import com.community.property.billing.dto.PaymentQuery;
import com.community.property.billing.dto.PaymentVO;
import com.community.property.billing.service.PaymentService;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @GetMapping
    public ApiResponse<PageResult<PaymentVO>> page(PaymentQuery query) {
        return ApiResponse.ok(paymentService.page(query));
    }
}
