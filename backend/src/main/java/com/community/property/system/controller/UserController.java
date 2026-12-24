package com.community.property.system.controller;

import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
import com.community.property.security.dto.UserVO;
import com.community.property.system.dto.ProfileUpdateRequest;
import com.community.property.system.dto.ResetPasswordRequest;
import com.community.property.system.dto.UserCreateRequest;
import com.community.property.system.dto.UserOptionVO;
import com.community.property.system.dto.UserQuery;
import com.community.property.system.dto.UserUpdateRequest;
import com.community.property.system.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ApiResponse<PageResult<UserVO>> page(@ModelAttribute UserQuery query) {
        return ApiResponse.ok(userService.page(query));
    }

    @GetMapping("/options")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    public ApiResponse<List<UserOptionVO>> options(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Long communityId) {
        return ApiResponse.ok(userService.options(role, communityId));
    }

    @PutMapping("/me")
    @Audit(action = "修改个人资料", resourceType = "用户", summary = "修改个人资料")
    public ApiResponse<UserVO> updateMe(@Valid @RequestBody ProfileUpdateRequest request) {
        return ApiResponse.ok(userService.updateMe(request));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Audit(action = "创建用户", resourceType = "用户", summary = "创建用户")
    public ApiResponse<UserVO> create(@Valid @RequestBody UserCreateRequest request) {
        return ApiResponse.ok(userService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Audit(action = "修改用户", resourceType = "用户", summary = "修改用户")
    public ApiResponse<UserVO> update(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest request) {
        return ApiResponse.ok(userService.update(id, request));
    }

    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasRole('ADMIN')")
    @Audit(action = "重置用户密码", resourceType = "用户", summary = "重置用户密码")
    public ApiResponse<Void> resetPassword(@PathVariable Long id,
                                           @Valid @RequestBody ResetPasswordRequest request) {
        userService.resetPassword(id, request);
        return ApiResponse.ok();
    }
}
