package com.community.property.announcement.controller;

import com.community.property.announcement.dto.AnnouncementQuery;
import com.community.property.announcement.dto.AnnouncementRequest;
import com.community.property.announcement.dto.AnnouncementVO;
import com.community.property.announcement.service.AnnouncementService;
import com.community.property.audit.annotation.Audit;
import com.community.property.common.api.ApiResponse;
import com.community.property.common.api.PageResult;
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

@RestController
@RequestMapping("/api/announcements")
@RequiredArgsConstructor
public class AnnouncementController {

    private final AnnouncementService announcementService;

    @GetMapping
    public ApiResponse<PageResult<AnnouncementVO>> page(@ModelAttribute AnnouncementQuery query) {
        return ApiResponse.ok(announcementService.page(query));
    }

    @GetMapping("/{id}")
    public ApiResponse<AnnouncementVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(announcementService.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "新建公告", resourceType = "小区公告", summary = "新建公告")
    public ApiResponse<AnnouncementVO> create(@Valid @RequestBody AnnouncementRequest request) {
        return ApiResponse.ok(announcementService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "编辑公告", resourceType = "小区公告", summary = "编辑公告")
    public ApiResponse<AnnouncementVO> update(@PathVariable Long id,
                                              @Valid @RequestBody AnnouncementRequest request) {
        return ApiResponse.ok(announcementService.update(id, request));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "发布公告", resourceType = "小区公告", summary = "发布公告")
    public ApiResponse<AnnouncementVO> publish(@PathVariable Long id) {
        return ApiResponse.ok(announcementService.publish(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('STAFF','ADMIN')")
    @Audit(action = "删除公告", resourceType = "小区公告", summary = "删除公告")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        announcementService.delete(id);
        return ApiResponse.ok();
    }
}
