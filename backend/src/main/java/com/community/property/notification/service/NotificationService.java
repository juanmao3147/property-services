package com.community.property.notification.service;

import com.community.property.common.api.PageResult;
import com.community.property.common.constant.RoleCodes;
import com.community.property.common.exception.BusinessException;
import com.community.property.notification.dto.NotificationRecipient;
import com.community.property.notification.dto.NotificationVO;
import com.community.property.notification.entity.Notification;
import com.community.property.notification.mapper.NotificationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 统一消息服务：写入站内消息 + 触发小程序订阅消息推送（mock / 微信真实接口）。
 *
 * 常用方法：
 * - sendToUser(userId, type, title, content, bizType, bizId, link)
 * - sendToOwners(communityId, ...)：通知某小区全体业主
 * - sendToStaffAndAdmins(communityId, ...)：通知物业工作人员与管理员
 * - sendToRoles(roleCodes, communityId, ...)：自定义角色范围
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationMapper notificationMapper;
    private final WeChatPushService weChatPushService;

    public void sendToUser(Long userId, String type, String title, String content,
                           String bizType, Long bizId, String link) {
        if (userId == null) {
            return;
        }
        NotificationRecipient recipient = notificationMapper.findRecipientById(userId);
        if (recipient == null) {
            log.debug("Skip notification for missing/inactive user {}", userId);
            return;
        }
        dispatch(recipient, type, title, content, bizType, bizId, link);
    }

    public void sendToUsers(Collection<Long> userIds, String type, String title, String content,
                            String bizType, Long bizId, String link) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        Set<Long> distinct = new LinkedHashSet<>(userIds);
        for (Long userId : distinct) {
            sendToUser(userId, type, title, content, bizType, bizId, link);
        }
    }

    public void sendToRole(String roleCode, Long communityId, String type, String title, String content,
                           String bizType, Long bizId, String link) {
        if (roleCode == null || roleCode.isBlank()) {
            return;
        }
        sendToRoles(List.of(roleCode), communityId, type, title, content, bizType, bizId, link);
    }

    public void sendToRoles(Collection<String> roleCodes, Long communityId, String type, String title,
                            String content, String bizType, Long bizId, String link) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            return;
        }
        List<NotificationRecipient> recipients = notificationMapper.findRecipientsByRoles(new ArrayList<>(roleCodes), communityId);
        Set<Long> sent = new LinkedHashSet<>();
        for (NotificationRecipient recipient : recipients) {
            if (recipient.getId() != null && sent.add(recipient.getId())) {
                dispatch(recipient, type, title, content, bizType, bizId, link);
            }
        }
    }

    public void sendToOwners(Long communityId, String type, String title, String content,
                             String bizType, Long bizId, String link) {
        sendToRole(RoleCodes.OWNER, communityId, type, title, content, bizType, bizId, link);
    }

    public void sendToStaffAndAdmins(Long communityId, String type, String title, String content,
                                     String bizType, Long bizId, String link) {
        sendToRoles(RoleCodes.STAFF_AND_ADMIN, communityId, type, title, content, bizType, bizId, link);
    }

    public PageResult<NotificationVO> page(Long userId, int page, int size, boolean unreadOnly) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = (safePage - 1) * safeSize;
        List<Notification> rows = notificationMapper.selectPage(userId, unreadOnly, offset, safeSize);
        long total = notificationMapper.countPage(userId, unreadOnly);
        List<NotificationVO> list = rows.stream().map(NotificationVO::from).toList();
        return PageResult.of(list, total, safePage, safeSize);
    }

    public int unreadCount(Long userId) {
        return notificationMapper.countUnread(userId);
    }

    public void markRead(Long userId, Long id) {
        Notification notification = notificationMapper.findById(id);
        if (notification == null || !userId.equals(notification.getUserId())) {
            throw BusinessException.notFound("消息不存在");
        }
        if (!Boolean.TRUE.equals(notification.getIsRead())) {
            notificationMapper.markRead(id, userId, LocalDateTime.now());
        }
    }

    public int markAllRead(Long userId) {
        return notificationMapper.markAllRead(userId, LocalDateTime.now());
    }

    private void dispatch(NotificationRecipient recipient, String type, String title, String content,
                          String bizType, Long bizId, String link) {
        Notification notification = Notification.builder()
                .userId(recipient.getId())
                .type(cut(type, 30))
                .title(cut(title, 150))
                .content(cut(content, 1000))
                .bizType(cut(bizType, 30))
                .bizId(bizId)
                .link(cut(link, 255))
                .isRead(false)
                .pushStatus("PENDING")
                .build();
        notificationMapper.insert(notification);
        try {
            String status = weChatPushService.push(notification, recipient);
            notification.setPushStatus(status);
            notificationMapper.updatePushStatus(notification.getId(), status);
        } catch (Exception e) {
            log.warn("Notification push failed, notificationId={}", notification.getId(), e);
            notificationMapper.updatePushStatus(notification.getId(), "FAILED");
        }
    }

    private String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
