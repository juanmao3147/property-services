package com.community.property.announcement.service;

import com.community.property.announcement.dto.AnnouncementQuery;
import com.community.property.announcement.dto.AnnouncementRequest;
import com.community.property.announcement.dto.AnnouncementVO;
import com.community.property.announcement.entity.Announcement;
import com.community.property.announcement.mapper.AnnouncementMapper;
import com.community.property.common.api.PageResult;
import com.community.property.common.constant.LabelMaps;
import com.community.property.common.constant.NotificationTypes;
import com.community.property.common.constant.RoleCodes;
import com.community.property.common.exception.BusinessException;
import com.community.property.notification.service.NotificationService;
import com.community.property.security.LoginUser;
import com.community.property.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 公告与装修通知：OWNER 仅可见本小区已发布公告；STAFF/ADMIN 可管理全部。
 * 草稿 → 发布时通过 NotificationService 通知该小区业主，且每次发布只通知一次。
 */
@Service
@RequiredArgsConstructor
public class AnnouncementService {

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String CATEGORY_RENOVATION = "RENOVATION";

    private final AnnouncementMapper announcementMapper;
    private final NotificationService notificationService;

    public PageResult<AnnouncementVO> page(AnnouncementQuery query) {
        query.setKeyword(trimToNull(query.getKeyword()));
        query.setCategory(trimToNull(query.getCategory()));
        query.setStatus(trimToNull(query.getStatus()));
        if (!isManager()) {
            Long communityId = SecurityUtils.currentUser().getCommunityId();
            if (communityId == null) {
                // 业主未归属任何小区：无可见公告
                return PageResult.empty(query.getSafePage(), query.getSafeSize());
            }
            // OWNER 强制仅本小区 + PUBLISHED，忽略前端传入的 communityId/status 筛选
            query.setCommunityId(communityId);
            query.setStatus(STATUS_PUBLISHED);
        }
        List<Announcement> rows = announcementMapper.selectPage(query);
        long total = announcementMapper.countPage(query);
        List<AnnouncementVO> list = rows.stream().map(AnnouncementVO::from).toList();
        return PageResult.of(list, total, query.getSafePage(), query.getSafeSize());
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementVO detail(Long id) {
        Announcement announcement = announcementMapper.findById(id);
        if (announcement == null) {
            throw BusinessException.notFound("公告不存在");
        }
        if (!isManager()) {
            LoginUser current = SecurityUtils.currentUser();
            Long ownerCommunityId = current.getCommunityId();
            if (ownerCommunityId == null
                    || !ownerCommunityId.equals(announcement.getCommunityId())
                    || !STATUS_PUBLISHED.equals(announcement.getStatus())) {
                throw BusinessException.notFound("公告不存在");
            }
        }
        if (STATUS_PUBLISHED.equals(announcement.getStatus())) {
            // 已发布公告每次读取浏览量 +1，并返回最新值；view_count 原子自增。
            announcementMapper.incrementViewCount(id);
            announcement = announcementMapper.findById(id);
            if (announcement == null) {
                throw BusinessException.notFound("公告不存在");
            }
        }
        return AnnouncementVO.from(announcement);
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementVO create(AnnouncementRequest request) {
        if (request.getCommunityId() == null) {
            throw BusinessException.badRequest("所属小区不能为空");
        }
        ensureCommunity(request.getCommunityId());
        String category = normalizeCategory(request.getCategory());
        String title = requireText(request.getTitle(), "公告标题不能为空");
        String content = requireText(request.getContent(), "公告内容不能为空");
        String status = request.getStatus() == null ? STATUS_DRAFT : normalizeStatus(request.getStatus());
        boolean pinned = Boolean.TRUE.equals(request.getIsPinned());
        LoginUser current = SecurityUtils.currentUser();
        boolean publish = STATUS_PUBLISHED.equals(status);

        Announcement announcement = Announcement.builder()
                .communityId(request.getCommunityId())
                .category(category)
                .title(title)
                .content(content)
                .isPinned(pinned)
                .status(status)
                .publishedAt(publish ? LocalDateTime.now() : null)
                .publisherId(current.getId())
                .viewCount(0)
                .build();
        announcementMapper.insert(announcement);
        Announcement saved = announcementMapper.findById(announcement.getId());
        if (publish) {
            notifyOwners(saved);
        }
        return AnnouncementVO.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementVO update(Long id, AnnouncementRequest request) {
        Announcement existing = announcementMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("公告不存在");
        }
        LoginUser current = SecurityUtils.currentUser();

        Long communityId = existing.getCommunityId();
        if (request.getCommunityId() != null) {
            ensureCommunity(request.getCommunityId());
            communityId = request.getCommunityId();
        }
        String category = request.getCategory() == null
                ? existing.getCategory()
                : normalizeCategory(request.getCategory());
        String title = request.getTitle() == null
                ? existing.getTitle()
                : requireText(request.getTitle(), "公告标题不能为空");
        String content = request.getContent() == null
                ? existing.getContent()
                : requireText(request.getContent(), "公告内容不能为空");
        boolean pinned = request.getIsPinned() == null
                ? Boolean.TRUE.equals(existing.getIsPinned())
                : request.getIsPinned();
        String status = request.getStatus() == null
                ? existing.getStatus()
                : normalizeStatus(request.getStatus());

        LocalDateTime publishedAt = existing.getPublishedAt();
        Long publisherId = existing.getPublisherId();
        boolean transitionToPublished = STATUS_DRAFT.equals(existing.getStatus())
                && STATUS_PUBLISHED.equals(status);
        if (transitionToPublished) {
            publishedAt = LocalDateTime.now();
            publisherId = current.getId();
        } else if (STATUS_PUBLISHED.equals(existing.getStatus()) && STATUS_DRAFT.equals(status)) {
            // 已发布撤回为草稿时清空发布时间；再次发布将视为一次新的发布。
            publishedAt = null;
        }

        Announcement update = Announcement.builder()
                .id(id)
                .communityId(communityId)
                .category(category)
                .title(title)
                .content(content)
                .isPinned(pinned)
                .status(status)
                .publishedAt(publishedAt)
                .publisherId(publisherId)
                .viewCount(existing.getViewCount())
                .build();
        int rows;
        try {
            rows = announcementMapper.update(update, existing.getStatus());
        } catch (DataIntegrityViolationException e) {
            throw BusinessException.badRequest("公告数据不合法，请检查所属小区");
        }
        if (rows == 0) {
            throw BusinessException.conflict("公告状态已变更，请刷新后重试");
        }
        Announcement saved = announcementMapper.findById(id);
        if (transitionToPublished) {
            notifyOwners(saved);
        }
        return AnnouncementVO.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public AnnouncementVO publish(Long id) {
        Announcement existing = announcementMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("公告不存在");
        }
        if (STATUS_PUBLISHED.equals(existing.getStatus())) {
            // 已发布：幂等返回，不重复通知
            return AnnouncementVO.from(existing);
        }
        LoginUser current = SecurityUtils.currentUser();
        LocalDateTime now = LocalDateTime.now();
        int rows = announcementMapper.publishIfDraft(id, now, current.getId());
        if (rows == 0) {
            Announcement latest = announcementMapper.findById(id);
            if (latest == null) {
                throw BusinessException.notFound("公告不存在");
            }
            if (STATUS_PUBLISHED.equals(latest.getStatus())) {
                return AnnouncementVO.from(latest);
            }
            throw BusinessException.conflict("公告状态已变更，请刷新后重试");
        }
        Announcement saved = announcementMapper.findById(id);
        notifyOwners(saved);
        return AnnouncementVO.from(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Announcement existing = announcementMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("公告不存在");
        }
        announcementMapper.deleteById(id);
    }

    private void notifyOwners(Announcement announcement) {
        String prefix = CATEGORY_RENOVATION.equals(announcement.getCategory()) ? "装修通知：" : "小区公告：";
        String content = summarize(announcement.getContent());
        notificationService.sendToOwners(
                announcement.getCommunityId(),
                NotificationTypes.ANNOUNCEMENT,
                prefix + announcement.getTitle(),
                content,
                NotificationTypes.ANNOUNCEMENT,
                announcement.getId(),
                "/pages/announcements/detail?id=" + announcement.getId());
    }

    private String summarize(String content) {
        if (content == null) {
            return "";
        }
        String plain = content.replaceAll("\\s+", " ").trim();
        if (plain.length() > 100) {
            return plain.substring(0, 100) + "…";
        }
        return plain;
    }

    private void ensureCommunity(Long communityId) {
        if (announcementMapper.countCommunityById(communityId) == 0) {
            throw BusinessException.badRequest("所属小区不存在");
        }
    }

    private String normalizeCategory(String category) {
        String value = trimToNull(category);
        if (value == null) {
            throw BusinessException.badRequest("公告分类不能为空");
        }
        if (!LabelMaps.ANNOUNCEMENT_CATEGORY.containsKey(value)) {
            throw BusinessException.badRequest("公告分类不合法");
        }
        return value;
    }

    private String normalizeStatus(String status) {
        String value = trimToNull(status);
        if (value == null) {
            throw BusinessException.badRequest("公告状态不能为空");
        }
        if (!LabelMaps.ANNOUNCEMENT_STATUS.containsKey(value)) {
            throw BusinessException.badRequest("公告状态不合法");
        }
        return value;
    }

    private boolean isManager() {
        return SecurityUtils.hasRole(RoleCodes.ADMIN) || SecurityUtils.hasRole(RoleCodes.STAFF);
    }

    private String requireText(String value, String message) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw BusinessException.badRequest(message);
        }
        return trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
