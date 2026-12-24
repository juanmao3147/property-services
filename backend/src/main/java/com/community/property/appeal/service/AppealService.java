package com.community.property.appeal.service;

import com.community.property.appeal.constant.AppealEventTypes;
import com.community.property.appeal.constant.AppealStatus;
import com.community.property.appeal.constant.AppealTypes;
import com.community.property.appeal.dto.AppealCreateRequest;
import com.community.property.appeal.dto.AppealEventVO;
import com.community.property.appeal.dto.AppealQuery;
import com.community.property.appeal.dto.AppealReplyRequest;
import com.community.property.appeal.dto.AppealSuperviseRequest;
import com.community.property.appeal.dto.AppealSupervisionVO;
import com.community.property.appeal.dto.AppealVO;
import com.community.property.appeal.entity.Appeal;
import com.community.property.appeal.entity.AppealEvent;
import com.community.property.appeal.entity.AppealSupervision;
import com.community.property.appeal.entity.RoomRef;
import com.community.property.appeal.mapper.AppealEventMapper;
import com.community.property.appeal.mapper.AppealMapper;
import com.community.property.appeal.mapper.AppealSupervisionMapper;
import com.community.property.common.api.PageResult;
import com.community.property.common.constant.LabelMaps;
import com.community.property.common.constant.NotificationTypes;
import com.community.property.common.constant.RoleCodes;
import com.community.property.common.exception.BusinessException;
import com.community.property.notification.service.NotificationService;
import com.community.property.security.LoginUser;
import com.community.property.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 便民诉求与投诉闭环：
 * PENDING --accept--> ACCEPTED --process--> PROCESSING --reply--> REPLIED --complete--> COMPLETED。
 *
 * <p>所有状态迁移均通过带当前状态条件的 UPDATE 完成（影响行数为 0 即 409），
 * 事件、督办记录、督办次数与状态更新处于同一事务；OWNER 的数据归属在 Service 层显式校验。</p>
 */
@Service
@RequiredArgsConstructor
public class AppealService {

    private static final String BIZ_TYPE = "APPEAL";
    private static final String NOTIFICATION_TYPE = NotificationTypes.APPEAL;
    private static final DateTimeFormatter APPEAL_NO_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^[0-9+\\-() ]{6,20}$");

    private static final int TITLE_MAX = 120;
    private static final int CATEGORY_MAX = 40;
    private static final int CONTENT_MAX = 2000;
    private static final int PHONE_MAX = 20;
    private static final int RESULT_MAX = 1000;
    private static final int REASON_MAX = 500;
    private static final int EVENT_DESC_MAX = 1000;

    private final AppealMapper appealMapper;
    private final AppealEventMapper appealEventMapper;
    private final AppealSupervisionMapper appealSupervisionMapper;
    private final NotificationService notificationService;

    // ------------------------------------------------------------------ 查询

    @Transactional(readOnly = true)
    public PageResult<AppealVO> page(AppealQuery query) {
        AppealQuery q = query == null ? new AppealQuery() : query;
        normalizeQuery(q);
        LoginUser user = SecurityUtils.currentUser();
        // OWNER 仅本人；STAFF/ADMIN 可查看全部（含跨小区）
        Long ownerUserId = isStaffOrAdmin(user) ? null : user.getId();
        int page = q.getSafePage();
        int size = q.getSafeSize();
        List<Appeal> rows = appealMapper.selectPage(q, ownerUserId);
        long total = appealMapper.countPage(q, ownerUserId);
        List<AppealVO> list = rows.stream().map(a -> toVO(a, List.of(), List.of())).toList();
        return PageResult.of(list, total, page, size);
    }

    @Transactional(readOnly = true)
    public AppealVO detail(Long id) {
        Appeal appeal = requireAppeal(id);
        LoginUser user = SecurityUtils.currentUser();
        if (!isStaffOrAdmin(user) && !isOwnerSelf(user, appeal)) {
            throw BusinessException.forbidden("无权查看该诉求");
        }
        return detailVO(appeal);
    }

    // ------------------------------------------------------------------ 写操作

    @Transactional(rollbackFor = Exception.class)
    public AppealVO create(AppealCreateRequest request) {
        LoginUser user = SecurityUtils.currentUser();
        if (!user.hasRole(RoleCodes.OWNER)) {
            throw BusinessException.forbidden("仅业主可提交诉求");
        }
        if (request == null) {
            throw BusinessException.badRequest("请求参数不能为空");
        }
        if (request.getRoomId() == null) {
            throw BusinessException.badRequest("请选择房屋");
        }
        String type = requiredTrim(request.getType(), "诉求类型不能为空");
        if (!AppealTypes.APPEAL.equals(type) && !AppealTypes.COMPLAINT.equals(type)) {
            throw BusinessException.badRequest("诉求类型不合法");
        }
        String category = requiredTrim(request.getCategory(), "诉求分类不能为空");
        if (category.length() > CATEGORY_MAX) {
            throw BusinessException.badRequest("诉求分类不能超过" + CATEGORY_MAX + "个字符");
        }
        String title = requiredTrim(request.getTitle(), "标题不能为空");
        if (title.length() > TITLE_MAX) {
            throw BusinessException.badRequest("标题不能超过" + TITLE_MAX + "个字符");
        }
        String content = requiredTrim(request.getContent(), "内容不能为空");
        if (content.length() > CONTENT_MAX) {
            throw BusinessException.badRequest("内容不能超过" + CONTENT_MAX + "个字符");
        }
        String contactPhone = requiredTrim(request.getContactPhone(), "联系电话不能为空");
        if (contactPhone.length() > PHONE_MAX) {
            throw BusinessException.badRequest("联系电话不能超过" + PHONE_MAX + "个字符");
        }
        if (!PHONE_PATTERN.matcher(contactPhone).matches()) {
            throw BusinessException.badRequest("联系电话格式不正确");
        }

        RoomRef room = appealMapper.findRoomById(request.getRoomId());
        if (room == null) {
            throw BusinessException.notFound("房屋不存在");
        }
        if (room.getOwnerUserId() == null || !room.getOwnerUserId().equals(user.getId())) {
            throw BusinessException.forbidden("只能为本人名下的房屋提交诉求");
        }

        LocalDateTime now = LocalDateTime.now();
        Appeal appeal = new Appeal();
        // 先写入唯一占位单号，拿到自增主键后在同一事务内回填正式单号（APyyyyMMdd-序号），并发下天然唯一。
        appeal.setAppealNo("TMP-" + UUID.randomUUID().toString().replace("-", ""));
        appeal.setCommunityId(room.getCommunityId());
        appeal.setBuildingId(room.getBuildingId());
        appeal.setRoomId(room.getId());
        appeal.setOwnerUserId(user.getId());
        appeal.setContactPhone(contactPhone);
        appeal.setType(type);
        appeal.setCategory(category);
        appeal.setTitle(title);
        appeal.setContent(content);
        appeal.setStatus(AppealStatus.PENDING);
        appeal.setSuperviseCount(0);
        appeal.setCreatedAt(now);
        appeal.setUpdatedAt(now);
        appealMapper.insert(appeal);

        String appealNo = "AP" + now.format(APPEAL_NO_DATE) + "-" + String.format("%04d", appeal.getId());
        appealMapper.updateAppealNo(appeal.getId(), appealNo, now);

        String fullType = fullTypeName(type);
        appendEvent(appeal.getId(), AppealEventTypes.SUBMITTED,
                "业主提交" + fullType + "，等待物业受理。", user, now);
        sendStaffNotification(appeal.getId(), appeal.getCommunityId(),
                "新的" + fullType + "待受理",
                "业主" + displayName(user) + "提交了" + fullType + "「" + title + "」，请及时受理。");
        return detailVO(requireAppeal(appeal.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppealVO accept(Long id) {
        LoginUser user = SecurityUtils.currentUser();
        requireStaffOrAdmin(user);
        Appeal appeal = requireAppeal(id);
        ensureStatus(appeal, AppealStatus.PENDING, "当前诉求状态不允许受理");

        LocalDateTime now = LocalDateTime.now();
        String handlerName = displayName(user);
        int updated = appealMapper.accept(id, user.getId(), handlerName, now);
        if (updated == 0) {
            throw BusinessException.conflict("诉求状态已变化，请刷新后重试");
        }
        appendEvent(id, AppealEventTypes.ACCEPTED,
                "物业已受理" + shortTypeName(appeal.getType()) + "，处理人：" + handlerName + "。", user, now);
        String fullType = fullTypeName(appeal.getType());
        notifyOwner(appeal, fullType + "已受理",
                "物业已受理您的" + fullType + "「" + appeal.getTitle() + "」，处理人：" + handlerName + "。");
        return detailVO(requireAppeal(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppealVO process(Long id) {
        LoginUser user = SecurityUtils.currentUser();
        requireStaffOrAdmin(user);
        Appeal appeal = requireAppeal(id);
        ensureStatus(appeal, AppealStatus.ACCEPTED, "当前诉求状态不允许开始处理");

        LocalDateTime now = LocalDateTime.now();
        int updated = appealMapper.startProcessing(id, now);
        if (updated == 0) {
            throw BusinessException.conflict("诉求状态已变化，请刷新后重试");
        }
        appendEvent(id, AppealEventTypes.PROCESSING,
                "物业已开始处理" + shortTypeName(appeal.getType()) + "，处理人：" + displayName(user) + "。", user, now);
        String fullType = fullTypeName(appeal.getType());
        notifyOwner(appeal, fullType + "处理中",
                "物业已开始处理您的" + fullType + "「" + appeal.getTitle() + "」，请留意后续进展。");
        return detailVO(requireAppeal(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppealVO reply(Long id, AppealReplyRequest request) {
        LoginUser user = SecurityUtils.currentUser();
        requireStaffOrAdmin(user);
        Appeal appeal = requireAppeal(id);
        String result = requiredTrim(request == null ? null : request.getResult(), "处理结果不能为空");
        if (result.length() > RESULT_MAX) {
            throw BusinessException.badRequest("处理结果不能超过" + RESULT_MAX + "个字符");
        }
        ensureStatus(appeal, AppealStatus.PROCESSING, "当前诉求状态不允许反馈处理结果");

        LocalDateTime now = LocalDateTime.now();
        int updated = appealMapper.reply(id, result, now);
        if (updated == 0) {
            throw BusinessException.conflict("诉求状态已变化，请刷新后重试");
        }
        appendEvent(id, AppealEventTypes.REPLIED,
                truncate("物业反馈处理结果：" + result, EVENT_DESC_MAX), user, now);
        String fullType = fullTypeName(appeal.getType());
        notifyOwner(appeal, fullType + "处理结果待确认",
                "物业已反馈您的" + fullType + "「" + appeal.getTitle() + "」处理结果，请查看并确认办结。");
        return detailVO(requireAppeal(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppealVO complete(Long id) {
        LoginUser user = SecurityUtils.currentUser();
        Appeal appeal = requireAppeal(id);
        boolean staff = isStaffOrAdmin(user);
        if (!staff && !isOwnerSelf(user, appeal)) {
            throw BusinessException.forbidden("无权办结该诉求");
        }
        ensureStatus(appeal, AppealStatus.REPLIED, "当前诉求状态不允许办结");

        boolean ownerConfirm = !staff;
        LocalDateTime now = LocalDateTime.now();
        int updated = appealMapper.complete(id, now);
        if (updated == 0) {
            throw BusinessException.conflict("诉求状态已变化，请刷新后重试");
        }
        appendEvent(id, AppealEventTypes.COMPLETED, ownerConfirm ? "业主确认办结。" : "物业确认办结。", user, now);
        String fullType = fullTypeName(appeal.getType());
        String content = ownerConfirm
                ? "您已确认办结" + fullType + "「" + appeal.getTitle() + "」，感谢您的反馈。"
                : "物业已确认办结您的" + fullType + "「" + appeal.getTitle() + "」，感谢您的理解与支持。";
        notifyOwner(appeal, fullType + "已办结", content);
        return detailVO(requireAppeal(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public AppealVO supervise(Long id, AppealSuperviseRequest request) {
        LoginUser user = SecurityUtils.currentUser();
        Appeal appeal = requireAppeal(id);
        boolean admin = user.hasRole(RoleCodes.ADMIN);
        boolean ownerSelf = isOwnerSelf(user, appeal);
        if (!admin && !ownerSelf) {
            throw BusinessException.forbidden("无权督办该诉求");
        }
        if (AppealStatus.COMPLETED.equals(appeal.getStatus())) {
            throw BusinessException.conflict("已办结的诉求不能督办");
        }
        String reason = trimToNull(request == null ? null : request.getReason());
        if (reason != null && reason.length() > REASON_MAX) {
            throw BusinessException.badRequest("督办原因不能超过" + REASON_MAX + "个字符");
        }

        LocalDateTime now = LocalDateTime.now();
        // 条件 UPDATE 同时累计次数并刷新时间；仅未办结可督办，重复督办允许并持续累计。
        int updated = appealMapper.supervise(id, now);
        if (updated == 0) {
            throw BusinessException.conflict("诉求已办结或状态已变化，无法督办");
        }
        String userName = displayName(user);
        String userRole = primaryRole(user);
        AppealSupervision supervision = AppealSupervision.builder()
                .appealId(id)
                .userId(user.getId())
                .userName(userName)
                .userRole(userRole)
                .reason(reason)
                .createdAt(now)
                .build();
        appealSupervisionMapper.insert(supervision);

        String actor = admin ? "管理员" : "业主";
        String description = actor + "发起督办" + (reason == null ? "。" : "：" + reason);
        appendEvent(id, AppealEventTypes.SUPERVISED, truncate(description, EVENT_DESC_MAX), user, now);

        String fullType = fullTypeName(appeal.getType());
        String actorLabel = admin ? userName : "业主" + userName;
        String staffContent = actorLabel + "对" + fullType + "「" + appeal.getTitle() + "」发起督办"
                + (reason == null ? "" : "：" + reason) + "，请尽快处理。";
        sendStaffNotification(id, appeal.getCommunityId(), fullType + "督办提醒", staffContent);
        // 管理员督办时可选通知业主（业主本人督办不再重复通知自己）。
        if (admin && !ownerSelf) {
            notifyOwner(appeal, "您的" + fullType + "被督办",
                    "物业管理员对您的" + fullType + "「" + appeal.getTitle() + "」发起督办，我们将尽快跟进处理。");
        }
        return detailVO(requireAppeal(id));
    }

    // ------------------------------------------------------------------ 组装与工具

    private Appeal requireAppeal(Long id) {
        if (id == null) {
            throw BusinessException.badRequest("诉求ID不能为空");
        }
        Appeal appeal = appealMapper.findById(id);
        if (appeal == null) {
            throw BusinessException.notFound("诉求不存在");
        }
        return appeal;
    }

    private AppealVO detailVO(Appeal appeal) {
        List<AppealEvent> events = appealEventMapper.findByAppealId(appeal.getId());
        List<AppealSupervision> supervisions = appealSupervisionMapper.findByAppealId(appeal.getId());
        return toVO(appeal, events, supervisions);
    }

    private AppealVO toVO(Appeal appeal, List<AppealEvent> events, List<AppealSupervision> supervisions) {
        return AppealVO.builder()
                .id(appeal.getId())
                .appealNo(appeal.getAppealNo())
                .communityId(appeal.getCommunityId())
                .communityName(appeal.getCommunityName())
                .buildingId(appeal.getBuildingId())
                .buildingName(appeal.getBuildingName())
                .roomId(appeal.getRoomId())
                .roomNo(appeal.getRoomNo())
                .ownerUserId(appeal.getOwnerUserId())
                .ownerName(appeal.getOwnerName())
                .ownerPhone(appeal.getOwnerPhone())
                .contactPhone(appeal.getContactPhone())
                .type(appeal.getType())
                .typeLabel(LabelMaps.label(LabelMaps.APPEAL_TYPE, appeal.getType()))
                .category(appeal.getCategory())
                .title(appeal.getTitle())
                .content(appeal.getContent())
                .status(appeal.getStatus())
                .statusLabel(LabelMaps.label(LabelMaps.APPEAL_STATUS, appeal.getStatus()))
                .handlerId(appeal.getHandlerId())
                .handlerName(appeal.getHandlerName())
                .result(appeal.getResult())
                .repliedAt(appeal.getRepliedAt())
                .completedAt(appeal.getCompletedAt())
                .superviseCount(appeal.getSuperviseCount())
                .lastSupervisedAt(appeal.getLastSupervisedAt())
                .createdAt(appeal.getCreatedAt())
                .updatedAt(appeal.getUpdatedAt())
                .events(events == null ? List.of() : events.stream().map(AppealEventVO::from).toList())
                .supervisions(supervisions == null ? List.of()
                        : supervisions.stream().map(AppealSupervisionVO::from).toList())
                .build();
    }

    private void appendEvent(Long appealId, String eventType, String description, LoginUser operator, LocalDateTime now) {
        AppealEvent event = AppealEvent.builder()
                .appealId(appealId)
                .eventType(eventType)
                .description(description)
                .operatorId(operator == null ? null : operator.getId())
                .operatorName(operator == null ? null : displayName(operator))
                .operatorRole(operator == null ? null : primaryRole(operator))
                .createdAt(now)
                .build();
        appealEventMapper.insert(event);
    }

    private void notifyOwner(Appeal appeal, String title, String content) {
        notificationService.sendToUser(appeal.getOwnerUserId(), NOTIFICATION_TYPE, title, content,
                BIZ_TYPE, appeal.getId(), detailLink(appeal.getId()));
    }

    private void sendStaffNotification(Long appealId, Long communityId, String title, String content) {
        notificationService.sendToStaffAndAdmins(communityId, NOTIFICATION_TYPE, title, content,
                BIZ_TYPE, appealId, detailLink(appealId));
    }

    private String detailLink(Long appealId) {
        return "/pages/appeals/detail?id=" + appealId;
    }

    private void ensureStatus(Appeal appeal, String expected, String message) {
        if (!expected.equals(appeal.getStatus())) {
            throw BusinessException.conflict(message);
        }
    }

    private void normalizeQuery(AppealQuery q) {
        q.setType(upperOrNull(q.getType()));
        q.setStatus(upperOrNull(q.getStatus()));
        q.setCategory(trimToNull(q.getCategory()));
        q.setKeyword(trimToNull(q.getKeyword()));
    }

    private boolean isStaffOrAdmin(LoginUser user) {
        return user.hasAnyRole(RoleCodes.STAFF, RoleCodes.ADMIN);
    }

    private void requireStaffOrAdmin(LoginUser user) {
        if (!isStaffOrAdmin(user)) {
            throw BusinessException.forbidden("仅物业工作人员或管理员可执行该操作");
        }
    }

    private boolean isOwnerSelf(LoginUser user, Appeal appeal) {
        return user.getId() != null && user.getId().equals(appeal.getOwnerUserId());
    }

    private String displayName(LoginUser user) {
        if (user == null) {
            return "系统";
        }
        if (user.getRealName() != null && !user.getRealName().isBlank()) {
            return user.getRealName().trim();
        }
        if (user.getNickname() != null && !user.getNickname().isBlank()) {
            return user.getNickname().trim();
        }
        return user.getUsername() == null ? "用户" : user.getUsername();
    }

    private String primaryRole(LoginUser user) {
        if (user == null) {
            return null;
        }
        if (user.hasRole(RoleCodes.ADMIN)) {
            return RoleCodes.ADMIN;
        }
        if (user.hasRole(RoleCodes.STAFF)) {
            return RoleCodes.STAFF;
        }
        if (user.hasRole(RoleCodes.OWNER)) {
            return RoleCodes.OWNER;
        }
        return user.getRoles() == null || user.getRoles().isEmpty() ? null : user.getRoles().get(0);
    }

    private String fullTypeName(String type) {
        return LabelMaps.label(LabelMaps.APPEAL_TYPE, type);
    }

    private String shortTypeName(String type) {
        return AppealTypes.COMPLAINT.equals(type) ? "投诉" : "诉求";
    }

    private String requiredTrim(String value, String message) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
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

    private String upperOrNull(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? null : trimmed.toUpperCase(Locale.ROOT);
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
