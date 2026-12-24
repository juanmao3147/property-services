package com.community.property.billing.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.billing.dto.FeeStandardRequest;
import com.community.property.billing.dto.FeeStandardUpdateRequest;
import com.community.property.billing.dto.FeeStandardVO;
import com.community.property.billing.service.FeeStandardService;
import com.community.property.common.api.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/fee-standards")
@RequiredArgsConstructor
public class FeeStandardController {

    private final FeeStandardService feeStandardService;

    @GetMapping
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ApiResponse<List<FeeStandardVO>> list(@RequestParam(required = false) Long communityId) {
        return ApiResponse.ok(feeStandardService.list(communityId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "新增收费标准", resourceType = "收费标准", summary = "新增收费标准")
    public ApiResponse<FeeStandardVO> create(@Valid @RequestBody FeeStandardRequest request) {
        return ApiResponse.ok(feeStandardService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "修改收费标准", resourceType = "收费标准", summary = "修改收费标准")
    public ApiResponse<FeeStandardVO> update(@PathVariable Long id,
                                             @Valid @RequestBody FeeStandardUpdateRequest request) {
        return ApiResponse.ok(feeStandardService.update(id, request));
    }
}
