package com.community.property.community.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
import com.community.property.community.dto.RoomQuery;
import com.community.property.community.dto.RoomRequest;
import com.community.property.community.dto.RoomVO;
import com.community.property.community.service.RoomService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    @GetMapping
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ApiResponse<PageResult<RoomVO>> page(@ModelAttribute RoomQuery query) {
        return ApiResponse.ok(roomService.page(query));
    }

    @GetMapping("/mine")
    public ApiResponse<List<RoomVO>> mine() {
        return ApiResponse.ok(roomService.mine());
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "新增房屋", resourceType = "房屋", summary = "新增房屋")
    public ApiResponse<RoomVO> create(@Valid @RequestBody RoomRequest request) {
        return ApiResponse.ok(roomService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "修改房屋", resourceType = "房屋", summary = "修改房屋")
    public ApiResponse<RoomVO> update(@PathVariable Long id,
                                      @Valid @RequestBody RoomRequest request) {
        return ApiResponse.ok(roomService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "删除房屋", resourceType = "房屋", summary = "删除房屋")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        roomService.delete(id);
        return ApiResponse.ok();
    }
}
