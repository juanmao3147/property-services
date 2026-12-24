package com.community.property.billing.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.billing.dto.ParkingSpaceRequest;
import com.community.property.billing.dto.ParkingSpaceVO;
import com.community.property.billing.service.ParkingSpaceService;
import com.community.property.common.api.ApiResponse;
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
@RequestMapping("/api/parking-spaces")
@RequiredArgsConstructor
public class ParkingSpaceController {

    private final ParkingSpaceService parkingSpaceService;

    @GetMapping
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ApiResponse<List<ParkingSpaceVO>> list(@RequestParam(required = false) Long communityId,
                                                  @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(parkingSpaceService.list(communityId, keyword));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "新增停车位", resourceType = "停车位", summary = "新增停车位")
    public ApiResponse<ParkingSpaceVO> create(@Valid @RequestBody ParkingSpaceRequest request) {
        return ApiResponse.ok(parkingSpaceService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "修改停车位", resourceType = "停车位", summary = "修改停车位")
    public ApiResponse<ParkingSpaceVO> update(@PathVariable Long id,
                                              @Valid @RequestBody ParkingSpaceRequest request) {
        return ApiResponse.ok(parkingSpaceService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Audit(action = "删除停车位", resourceType = "停车位", summary = "删除停车位")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        parkingSpaceService.delete(id);
        return ApiResponse.ok();
    }
}
