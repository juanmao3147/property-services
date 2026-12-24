package com.community.property.repair.service;

import com.community.property.common.api.PageResult;
import com.community.property.common.constant.LabelMaps;
import com.community.property.common.constant.NotificationTypes;
import com.community.property.common.constant.RoleCodes;
import com.community.property.common.exception.BusinessException;
import com.community.property.notification.service.NotificationService;
import com.community.property.repair.config.RepairSlaProperties;
import com.community.property.repair.constant.RepairConstants;
import com.community.property.repair.dto.RepairAcceptRequest;
import com.community.property.repair.dto.RepairCompleteRequest;
import com.community.property.repair.dto.RepairCreateRequest;
import com.community.property.repair.dto.RepairEscalateRequest;
import com.community.property.repair.dto.RepairEvaluateRequest;
import com.community.property.repair.dto.RepairQuery;
import com.community.property.repair.dto.RepairRejectRequest;
import com.community.property.repair.dto.RepairRoomRef;
import com.community.property.repair.dto.RepairSlaScanResult;
import com.community.property.repair.dto.RepairVO;
import com.community.property.repair.entity.RepairEvent;
import com.community.property.repair.entity.RepairOrder;
import com.community.property.repair.mapper.RepairEventMapper;
import com.community.property.repair.mapper.RepairOrderMapper;
import com.community.property.repair.mapper.RepairRoomMapper;
import com.community.property.security.LoginUser;
import com.community.property.security.SecurityUtils;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 报修工单闭环服务：提交 → 受理派工 → 开始维修 → 完工 → 业主确认/退回返工 → 评价。
 *
 * 状态迁移全部通过带当前状态条件的 UPDATE 完成（影响行数为 0 即 409），
 * 工单更新、流转事件与站内通知在同一事务内完成。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RepairService {

    private static final DateTimeFormatter ORDER_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter ORDER_TIME_FORMAT = DateTimeFormatter.ofPattern("HHmmssSSS");
    private static final int ORDER_NO_MAX_ATTEMPTS = 5;
    private static final int EVENT_DESCRIPTION_MAX_LENGTH = 1000;

    private static final Set<String> PENDING_ONLY = Set.of(RepairConstants.STATUS_PENDING);
    private static final Set<String> STARTABLE_STATUSES = Set.of(
            RepairConstants.STATUS_ASSIGNED, RepairConstants.STATUS_REWORK);
    private static final Set<String> PROCESSING_ONLY = Set.of(RepairConstants.STATUS_PROCESSING);
    private static final Set<String> PENDING_CONFIRM_ONLY = Set.of(RepairConstants.STATUS_PENDING_CONFIRM);
    private static final Set<String> CONFIRMED_ONLY = Set.of(RepairConstants.STATUS_CONFIRMED);

    private final RepairOrderMapper repairOrderMapper;
    private final RepairEventMapper repairEventMapper;
    private final RepairRoomMapper repairRoomMapper;
    private final RepairAssembler repairAssembler;
    private final RepairSlaService repairSlaService;
    private final RepairSlaProperties slaProperties;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    public PageResult<RepairVO> page(RepairQuery query) {
        LoginUser current = SecurityUtils.currentUser();
        RepairQuery condition = query == null ? new RepairQuery() : query;
        if (!canManage(current)) {
            // OWNER 强制仅本人数据，忽略任何前端传入的 ownerUserId。
            condition.setOwnerUserId(current.getId());
        }
        condition.setStatus(trimToNull(condition.getStatus()));
        condition.setUrgency(trimToNull(condition.getUrgency()));
        condition.setKeyword(trimToNull(condition.getKeyword()));
        LocalDateTime now = LocalDateTime.now();
        List<RepairOrder> orders = repairOrderMapper.selectPage(condition, now);
        long total = repairOrderMapper.countPage(condition, now);
        return PageResult.of(repairAssembler.toVOList(orders, now), total,
                condition.getSafePage(), condition.getSafeSize());
    }

    public RepairVO detail(Long id) {
        LoginUser current = SecurityUtils.currentUser();
        RepairOrder order = requireOrder(id);
        if (!canManage(current) && !order.getOwnerUserId().equals(current.getId())) {
            throw BusinessException.forbidden("无权查看该报修工单");
        }
        return toDetailVO(order);
    }

    // ------------------------------------------------------------------
    // 状态机
    // ------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class)
    public RepairVO submit(RepairCreateRequest request) {
        LoginUser current = SecurityUtils.currentUser();
        RepairRoomRef room = repairRoomMapper.findById(request.getRoomId());
        if (room == null) {
            throw BusinessException.notFound("房屋不存在");
        }
        if (room.getOwnerUserId() == null || !room.getOwnerUserId().equals(current.getId())) {
            throw BusinessException.forbidden("只能为本人名下的房屋提交报修");
        }

        String urgency = normalizeUrgency(request.getUrgency());
        List<String> images = normalizeImages(request.getImages(), "报修图片");
        LocalDateTime now = LocalDateTime.now();
        RepairOrder order = RepairOrder.builder()
                .communityId(room.getCommunityId())
                .buildingId(room.getBuildingId())
                .roomId(room.getId())
                .ownerUserId(current.getId())
                .category(request.getCategory().trim())
                .title(request.getTitle().trim())
                .description(request.getDescription().trim())
                .contactName(request.getContactName().trim())
                .contactPhone(request.getContactPhone().trim())
                .urgency(urgency)
                .status(RepairConstants.STATUS_PENDING)
                .images(writeImageJson(images))
                .reworkCount(0)
                .reminderCount(0)
                .escalated(false)
                .escalationLevel(0)
                .acceptDeadline(now.plusMinutes(slaProperties.getAcceptSlaMinutes()))
                .createdAt(now)
                .updatedAt(now)
                .build();
        insertWithUniqueOrderNo(order, now);

        addEvent(order.getId(), RepairConstants.EVENT_SUBMITTED, "业主提交报修工单，等待物业受理。", current, now);
        notificationService.sendToStaffAndAdmins(order.getCommunityId(), NotificationTypes.REPAIR,
                "新的报修工单待受理",
                "业主" + operatorName(current) + "提交了「" + order.getTitle() + "」，请及时受理。",
                RepairConstants.BIZ_TYPE, order.getId(), detailLink(order.getId()));
        return toDetailVO(requireOrder(order.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public RepairVO accept(Long id, RepairAcceptRequest request) {
        LoginUser current = SecurityUtils.currentUser();
        RepairOrder order = requireOrder(id);
        requireStatus(order, PENDING_ONLY, "受理");

        String workerName = resolveWorkerName(request == null ? null : request.getWorkerName(), current);
        String acceptorName = operatorName(current);
        LocalDateTime now = LocalDateTime.now();
        int updated = repairOrderMapper.accept(id, current.getId(), acceptorName, workerName, now,
                now.plusMinutes(slaProperties.getHandleSlaMinutes()));
        if (updated == 0) {
            throw stateChanged();
        }
        addEvent(id, RepairConstants.EVENT_ACCEPTED, "物业已接单并派工，维修人员：" + workerName + "。", current, now);
        notificationService.sendToUser(order.getOwnerUserId(), NotificationTypes.REPAIR, "报修已受理",
                "您的报修「" + order.getTitle() + "」已受理，维修人员：" + workerName + "，请留意上门时间。",
                RepairConstants.BIZ_TYPE, id, detailLink(id));
        return toDetailVO(requireOrder(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public RepairVO start(Long id) {
        LoginUser current = SecurityUtils.currentUser();
        RepairOrder order = requireOrder(id);
        requireStatus(order, STARTABLE_STATUSES, "开始维修");
        boolean rework = RepairConstants.STATUS_REWORK.equals(order.getStatus());
        LocalDateTime now = LocalDateTime.now();
        int updated = repairOrderMapper.start(id, now,
                now.plusMinutes(slaProperties.getHandleSlaMinutes()), rework);
        if (updated == 0) {
            throw stateChanged();
        }

        addEvent(id, RepairConstants.EVENT_STARTED,
                rework ? "业主申请重新处理，维修人员已开始返工维修。" : "维修人员已到达现场，开始处理。",
                current, now);
        String title = rework ? "返工维修已开始" : "维修已开始";
        String content = rework
                ? "您申请重新处理的报修「" + order.getTitle() + "」已开始返工维修，请留意进度。"
                : "维修人员已开始处理您的报修「" + order.getTitle() + "」，请保持电话畅通。";
        notificationService.sendToUser(order.getOwnerUserId(), NotificationTypes.REPAIR, title, content,
                RepairConstants.BIZ_TYPE, id, detailLink(id));
        return toDetailVO(requireOrder(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public RepairVO complete(Long id, RepairCompleteRequest request) {
        LoginUser current = SecurityUtils.currentUser();
        RepairOrder order = requireOrder(id);
        requireStatus(order, PROCESSING_ONLY, "提交维修完成");

        String repairResult = request.getRepairResult().trim();
        List<String> completeImages = normalizeImages(request.getCompleteImages(), "完工图片");
        LocalDateTime now = LocalDateTime.now();
        int updated = repairOrderMapper.complete(id, repairResult, writeImageJson(completeImages), now);
        if (updated == 0) {
            throw stateChanged();
        }

        addEvent(id, RepairConstants.EVENT_COMPLETED, "维修完成：" + repairResult, current, now);
        notificationService.sendToUser(order.getOwnerUserId(), NotificationTypes.REPAIR, "报修已完成，请确认",
                "工单「" + order.getTitle() + "」已维修完成，请确认处理结果并进行服务评价。",
                RepairConstants.BIZ_TYPE, id, detailLink(id));
        return toDetailVO(requireOrder(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public RepairVO confirm(Long id) {
        LoginUser current = SecurityUtils.currentUser();
        RepairOrder order = requireOrder(id);
        assertOwner(order, current);
        requireStatus(order, PENDING_CONFIRM_ONLY, "确认维修结果");

        LocalDateTime now = LocalDateTime.now();
        if (repairOrderMapper.confirm(id, now) == 0) {
            throw stateChanged();
        }
        addEvent(id, RepairConstants.EVENT_CONFIRMED, "业主确认维修结果。", current, now);
        notifyAcceptor(order, "业主已确认维修完成",
                "工单「" + order.getTitle() + "」已获业主确认，请关注后续服务评价。");
        return toDetailVO(requireOrder(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public RepairVO evaluate(Long id, RepairEvaluateRequest request) {
        LoginUser current = SecurityUtils.currentUser();
        RepairOrder order = requireOrder(id);
        assertOwner(order, current);
        requireStatus(order, CONFIRMED_ONLY, "提交服务评价");

        String comment = trimToNull(request.getComment());
        LocalDateTime now = LocalDateTime.now();
        if (repairOrderMapper.evaluate(id, request.getScore(), comment, now) == 0) {
            throw stateChanged();
        }
        String description = "业主完成服务评价：" + request.getScore() + " 星"
                + (comment == null ? "。" : "，" + comment + "。");
        addEvent(id, RepairConstants.EVENT_EVALUATED, description, current, now);
        notifyAcceptor(order, "业主已完成服务评价",
                "工单「" + order.getTitle() + "」已收到业主 " + request.getScore() + " 星评价"
                        + (comment == null ? "。" : "：" + comment + "。"));
        return toDetailVO(requireOrder(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public RepairVO reject(Long id, RepairRejectRequest request) {
        LoginUser current = SecurityUtils.currentUser();
        RepairOrder order = requireOrder(id);
        assertOwner(order, current);
        requireStatus(order, PENDING_CONFIRM_ONLY, "申请重新处理");

        String reason = request.getReason().trim();
        LocalDateTime now = LocalDateTime.now();
        int updated = repairOrderMapper.reject(id, reason, now,
                now.plusMinutes(slaProperties.getHandleSlaMinutes()));
        if (updated == 0) {
            throw stateChanged();
        }
        addEvent(id, RepairConstants.EVENT_REJECTED, "业主不认可处理结果，申请重新处理：" + reason, current, now);
        notifyStaffAndAcceptor(order, "报修被退回，需重新处理",
                "业主对工单「" + order.getTitle() + "」的维修结果不满意，申请重新处理：" + reason + "。");
        return toDetailVO(requireOrder(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public RepairVO escalate(Long id, RepairEscalateRequest request) {
        LoginUser current = SecurityUtils.currentUser();
        RepairOrder order = requireOrder(id);
        if (!RepairConstants.ACTIVE_STATUSES.contains(order.getStatus())) {
            throw BusinessException.conflict("当前工单状态为「"
                    + LabelMaps.label(LabelMaps.REPAIR_STATUS, order.getStatus()) + "」，无法升级");
        }
        if (isEscalated(order)) {
            throw BusinessException.conflict("该报修工单已升级，请勿重复操作");
        }

        String reason = trimToNull(request == null ? null : request.getReason());
        LocalDateTime now = LocalDateTime.now();
        int updated = repairOrderMapper.escalateManually(id, now);
        if (updated == 0) {
            RepairOrder latest = repairOrderMapper.findById(id);
            if (latest != null && isEscalated(latest)) {
                throw BusinessException.conflict("该报修工单已升级，请勿重复操作");
            }
            throw BusinessException.conflict("工单状态已发生变化，无法升级，请刷新后重试");
        }

        String description = reason == null
                ? "管理员手动升级报修工单，要求优先督办处理。"
                : "管理员手动升级报修工单：" + reason;
        addEvent(id, RepairConstants.EVENT_ESCALATED, description, current, now);
        notificationService.sendToStaffAndAdmins(order.getCommunityId(), NotificationTypes.REPAIR,
                "报修工单已升级督办",
                "工单「" + order.getTitle() + "」（" + order.getOrderNo() + "）已被管理员升级督办"
                        + (reason == null ? "，请尽快处理。" : "：" + reason + "。"),
                RepairConstants.BIZ_TYPE, id, detailLink(id));
        if (order.getOwnerUserId() != null && !order.getOwnerUserId().equals(current.getId())) {
            notificationService.sendToUser(order.getOwnerUserId(), NotificationTypes.REPAIR, "报修工单已升级督办",
                    "您的报修「" + order.getTitle() + "」已升级督办，物业将优先为您处理。",
                    RepairConstants.BIZ_TYPE, id, detailLink(id));
        }
        return toDetailVO(requireOrder(id));
    }

    /**
     * 手动/定时 SLA 扫描的统一入口；是否写系统审计由调度器根据扫描结果决定。
     */
    @Transactional(rollbackFor = Exception.class)
    public RepairSlaScanResult scanSlaTimeouts() {
        return repairSlaService.scanSlaTimeouts();
    }

    // ------------------------------------------------------------------
    // 内部辅助
    // ------------------------------------------------------------------

    private RepairVO toDetailVO(RepairOrder order) {
        List<RepairEvent> events = repairEventMapper.findByRepairId(order.getId());
        return repairAssembler.toVO(order, events, LocalDateTime.now());
    }

    private RepairOrder requireOrder(Long id) {
        RepairOrder order = repairOrderMapper.findById(id);
        if (order == null) {
            throw BusinessException.notFound("报修工单不存在");
        }
        return order;
    }

    private boolean canManage(LoginUser user) {
        return user != null && user.hasAnyRole(RoleCodes.STAFF, RoleCodes.ADMIN);
    }

    private void assertOwner(RepairOrder order, LoginUser current) {
        if (order.getOwnerUserId() == null || !order.getOwnerUserId().equals(current.getId())) {
            throw BusinessException.forbidden("无权操作该报修工单");
        }
    }

    private void requireStatus(RepairOrder order, Set<String> allowed, String action) {
        if (!allowed.contains(order.getStatus())) {
            throw BusinessException.conflict("当前工单状态为「"
                    + LabelMaps.label(LabelMaps.REPAIR_STATUS, order.getStatus()) + "」，无法" + action);
        }
    }

    private BusinessException stateChanged() {
        return BusinessException.conflict("工单状态已发生变化，请刷新后重试");
    }

    private boolean isEscalated(RepairOrder order) {
        return Boolean.TRUE.equals(order.getEscalated())
                || (order.getEscalationLevel() != null && order.getEscalationLevel() > 0);
    }

    private void addEvent(Long repairId, String eventType, String description, LoginUser operator, LocalDateTime now) {
        RepairEvent event = RepairEvent.builder()
                .repairId(repairId)
                .eventType(eventType)
                .description(cutText(description, EVENT_DESCRIPTION_MAX_LENGTH))
                .operatorId(operator == null ? null : operator.getId())
                .operatorName(operator == null ? RepairConstants.SYSTEM_OPERATOR_NAME : operatorName(operator))
                .operatorRole(operator == null ? RepairConstants.SYSTEM_OPERATOR_ROLE : operatorRole(operator))
                .createdAt(now)
                .build();
        repairEventMapper.insert(event);
    }

    private void notifyAcceptor(RepairOrder order, String title, String content) {
        if (order.getAcceptorId() == null) {
            return;
        }
        notificationService.sendToUser(order.getAcceptorId(), NotificationTypes.REPAIR, title, content,
                RepairConstants.BIZ_TYPE, order.getId(), detailLink(order.getId()));
    }

    /**
     * 通知 STAFF+ADMIN 与受理人：若受理人本身已包含在 STAFF+ADMIN 的本小区广播范围内，
     * 则不再重复单发（跨小区受理人或非 STAFF/ADMIN 受理人仍单独通知）。
     */
    private void notifyStaffAndAcceptor(RepairOrder order, String title, String content) {
        notificationService.sendToStaffAndAdmins(order.getCommunityId(), NotificationTypes.REPAIR, title, content,
                RepairConstants.BIZ_TYPE, order.getId(), detailLink(order.getId()));
        Long acceptorId = order.getAcceptorId();
        if (acceptorId == null || acceptorId.equals(order.getOwnerUserId())) {
            return;
        }
        if (!acceptorCoveredByStaffBroadcast(order, acceptorId)) {
            notificationService.sendToUser(acceptorId, NotificationTypes.REPAIR, title, content,
                    RepairConstants.BIZ_TYPE, order.getId(), detailLink(order.getId()));
        }
    }

    private boolean acceptorCoveredByStaffBroadcast(RepairOrder order, Long acceptorId) {
        List<String> roles = repairOrderMapper.findRoleCodesByUserId(acceptorId);
        boolean staffOrAdmin = roles.contains(RoleCodes.STAFF) || roles.contains(RoleCodes.ADMIN);
        if (!staffOrAdmin) {
            return false;
        }
        Long communityId = repairOrderMapper.findUserCommunityId(acceptorId);
        return communityId == null || communityId.equals(order.getCommunityId());
    }

    private String resolveWorkerName(String requested, LoginUser current) {
        String workerName = trimToNull(requested);
        return workerName == null ? operatorName(current) : workerName;
    }

    private String normalizeUrgency(String urgency) {
        String value = trimToNull(urgency);
        if (value == null) {
            return RepairConstants.URGENCY_NORMAL;
        }
        value = value.toUpperCase(Locale.ROOT);
        if (!RepairConstants.URGENCY_VALUES.contains(value)) {
            throw BusinessException.badRequest("紧急程度取值不合法，仅支持 NORMAL 或 URGENT");
        }
        return value;
    }

    private List<String> normalizeImages(List<String> images, String fieldLabel) {
        List<String> result = new ArrayList<>();
        if (images == null) {
            return result;
        }
        for (String image : images) {
            if (image == null || image.isBlank()) {
                continue;
            }
            String trimmed = image.trim();
            if (trimmed.length() > 500) {
                throw BusinessException.badRequest(fieldLabel + "链接长度不能超过 500 个字符");
            }
            result.add(trimmed);
        }
        return result;
    }

    private String writeImageJson(List<String> images) {
        try {
            return objectMapper.writeValueAsString(images == null ? List.of() : images);
        } catch (JsonProcessingException e) {
            throw BusinessException.badRequest("图片列表格式不正确");
        }
    }

    private void insertWithUniqueOrderNo(RepairOrder order, LocalDateTime now) {
        String prefix = "RP" + now.format(ORDER_DATE_FORMAT) + "-";
        for (int attempt = 0; attempt < ORDER_NO_MAX_ATTEMPTS; attempt++) {
            String orderNo;
            if (attempt == 0) {
                orderNo = prefix + String.format("%04d", repairOrderMapper.selectMaxDailySequence(prefix) + 1);
            } else {
                // 并发冲突后的兜底：日期 + 时间 + 随机串，避免同一事务快照下重复生成同一序号。
                String random = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
                orderNo = prefix + now.format(ORDER_TIME_FORMAT) + random;
            }
            order.setOrderNo(orderNo);
            try {
                repairOrderMapper.insert(order);
                return;
            } catch (DuplicateKeyException ex) {
                order.setId(null);
                log.warn("Repair order number collision, orderNo={}, attempt={}", orderNo, attempt + 1);
            }
        }
        throw BusinessException.conflict("报修工单号生成冲突，请稍后重试");
    }

    private String operatorName(LoginUser user) {
        if (user == null) {
            return RepairConstants.SYSTEM_OPERATOR_NAME;
        }
        String name = firstNonBlank(user.getRealName(), user.getNickname(), user.getUsername());
        return name == null ? "用户" + user.getId() : name;
    }

    private String operatorRole(LoginUser user) {
        if (user == null) {
            return RepairConstants.SYSTEM_OPERATOR_ROLE;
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
        return user.getRoles() == null || user.getRoles().isEmpty()
                ? "USER" : String.join(",", user.getRoles());
    }

    private String detailLink(Long id) {
        return RepairConstants.DETAIL_LINK_PREFIX + id;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String cutText(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
