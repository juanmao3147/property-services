package com.community.property.community.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.community.dto.BuildingRequest;
import com.community.property.community.dto.BuildingVO;
import com.community.property.community.service.BuildingService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/buildings")
@RequiredArgsConstructor
public class BuildingController {

    private final BuildingService buildingService;

    @GetMapping
    public ApiResponse<List<BuildingVO>> list(@RequestParam(required = false) Long communityId,
                                              @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(buildingService.list(communityId, keyword));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "新增楼栋", resourceType = "楼栋", summary = "新增楼栋")
    public ApiResponse<BuildingVO> create(@Valid @RequestBody BuildingRequest request) {
        return ApiResponse.ok(buildingService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "修改楼栋", resourceType = "楼栋", summary = "修改楼栋")
    public ApiResponse<BuildingVO> update(@PathVariable Long id,
                                          @Valid @RequestBody BuildingRequest request) {
        return ApiResponse.ok(buildingService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "删除楼栋", resourceType = "楼栋", summary = "删除楼栋")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        buildingService.delete(id);
        return ApiResponse.ok();
    }
}
