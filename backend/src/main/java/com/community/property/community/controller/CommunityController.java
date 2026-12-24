package com.community.property.community.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.community.dto.CommunityRequest;
import com.community.property.community.dto.CommunityVO;
import com.community.property.community.service.CommunityService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/communities")
@RequiredArgsConstructor
public class CommunityController {

    private final CommunityService communityService;

    @GetMapping
    public ApiResponse<List<CommunityVO>> list() {
        return ApiResponse.ok(communityService.list());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Audit(action = "新增小区", resourceType = "小区", summary = "新增小区")
    public ApiResponse<CommunityVO> create(@Valid @RequestBody CommunityRequest request) {
        return ApiResponse.ok(communityService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Audit(action = "修改小区", resourceType = "小区", summary = "修改小区")
    public ApiResponse<CommunityVO> update(@PathVariable Long id,
                                           @Valid @RequestBody CommunityRequest request) {
        return ApiResponse.ok(communityService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Audit(action = "删除小区", resourceType = "小区", summary = "删除小区")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        communityService.delete(id);
        return ApiResponse.ok();
    }
}
