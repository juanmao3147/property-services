package com.community.property.notification.controller;

import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
import com.community.property.notification.dto.NotificationVO;
import com.community.property.notification.service.NotificationService;
import com.community.property.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    public ApiResponse<PageResult<NotificationVO>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        Long userId = SecurityUtils.currentUserId();
        return ApiResponse.ok(notificationService.page(userId, page, size, unreadOnly));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Object>> unreadCount() {
        Long userId = SecurityUtils.currentUserId();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("count", notificationService.unreadCount(userId));
        return ApiResponse.ok(data);
    }

    @PostMapping("/{id}/read")
    public ApiResponse<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(SecurityUtils.currentUserId(), id);
        return ApiResponse.ok();
    }

    @PostMapping("/read-all")
    public ApiResponse<Map<String, Object>> markAllRead() {
        int updated = notificationService.markAllRead(SecurityUtils.currentUserId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("updated", updated);
        return ApiResponse.ok(data);
    }
}
