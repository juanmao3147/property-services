package com.community.property.repair.service;

import com.community.property.common.constant.NotificationTypes;
import com.community.property.notification.service.NotificationService;
import com.community.property.repair.config.RepairSlaProperties;
import com.community.property.repair.constant.RepairConstants;
import com.community.property.repair.dto.RepairSlaScanResult;
import com.community.property.repair.entity.RepairEvent;
import com.community.property.repair.entity.RepairOrder;
import com.community.property.repair.mapper.RepairEventMapper;
import com.community.property.repair.mapper.RepairOrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 报修 SLA 超时扫描：超时提醒（每个工单仅一次）与超时自动升级（每个工单仅一次）。
 *
 * 并发/幂等保障：先查候选，再用带 reminder_count=0 / escalated=0 条件的 UPDATE 原子抢占，
 * 只有影响行数为 1 的实例才写入事件与通知，因此重复扫描或多实例并发不会重复提醒/升级。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RepairSlaService {

    private final RepairOrderMapper repairOrderMapper;
    private final RepairEventMapper repairEventMapper;
    private final RepairSlaProperties slaProperties;
    private final NotificationService notificationService;

    @Transactional(rollbackFor = Exception.class)
    public RepairSlaScanResult scanSlaTimeouts() {
        LocalDateTime now = LocalDateTime.now();
        int reminded = remindOverdueOrders(now);
        LocalDateTime threshold = now.minusMinutes(slaProperties.getEscalateAfterMinutes());
        int escalated = escalateUnhandledOrders(now, threshold);
        return RepairSlaScanResult.builder()
                .reminded(reminded)
                .escalated(escalated)
                .scannedAt(now)
                .build();
    }

    private int remindOverdueOrders(LocalDateTime now) {
        int reminded = 0;
        List<RepairOrder> candidates = repairOrderMapper.findReminderCandidates(now);
        for (RepairOrder candidate : candidates) {
            if (repairOrderMapper.claimReminder(candidate.getId(), now) != 1) {
                continue;
            }
            RepairOrder order = repairOrderMapper.findById(candidate.getId());
            if (order == null) {
                continue;
            }
            boolean pending = RepairConstants.STATUS_PENDING.equals(order.getStatus());
            String description = pending
                    ? "报修工单已超过受理时限，系统自动提醒物业及时受理。"
                    : "报修工单已超过维修处理时限，系统自动提醒物业及时处理。";
            insertSystemEvent(order.getId(), RepairConstants.EVENT_REMINDER, description, now);

            String title = "报修工单超时提醒";
            String content = pending
                    ? "工单「" + order.getTitle() + "」（" + order.getOrderNo() + "）已超过受理时限，请尽快受理并派工。"
                    : "工单「" + order.getTitle() + "」（" + order.getOrderNo() + "）已超过维修处理时限，请尽快完成维修。";
            notificationService.sendToStaffAndAdmins(order.getCommunityId(), NotificationTypes.REPAIR, title, content,
                    RepairConstants.BIZ_TYPE, order.getId(), detailLink(order.getId()));
            reminded++;
        }
        return reminded;
    }

    private int escalateUnhandledOrders(LocalDateTime now, LocalDateTime threshold) {
        int escalated = 0;
        List<RepairOrder> candidates = repairOrderMapper.findEscalationCandidates(threshold);
        for (RepairOrder candidate : candidates) {
            if (repairOrderMapper.claimEscalation(candidate.getId(), threshold, now) != 1) {
                continue;
            }
            RepairOrder order = repairOrderMapper.findById(candidate.getId());
            if (order == null) {
                continue;
            }
            boolean pending = RepairConstants.STATUS_PENDING.equals(order.getStatus());
            String description = pending
                    ? "报修工单超时未受理，系统自动升级督办。"
                    : "报修工单超时未完成处理，系统自动升级督办。";
            insertSystemEvent(order.getId(), RepairConstants.EVENT_ESCALATED, description, now);

            notificationService.sendToStaffAndAdmins(order.getCommunityId(), NotificationTypes.REPAIR,
                    "报修工单超时升级督办",
                    "工单「" + order.getTitle() + "」（" + order.getOrderNo() + "）超时未处理，已自动升级督办，请尽快处理。",
                    RepairConstants.BIZ_TYPE, order.getId(), detailLink(order.getId()));
            notificationService.sendToUser(order.getOwnerUserId(), NotificationTypes.REPAIR,
                    "报修工单已升级督办",
                    "您的报修「" + order.getTitle() + "」已超时，物业已升级督办，将尽快为您处理。",
                    RepairConstants.BIZ_TYPE, order.getId(), detailLink(order.getId()));
            escalated++;
        }
        return escalated;
    }

    private void insertSystemEvent(Long repairId, String eventType, String description, LocalDateTime now) {
        RepairEvent event = RepairEvent.builder()
                .repairId(repairId)
                .eventType(eventType)
                .description(description)
                .operatorId(null)
                .operatorName(RepairConstants.SYSTEM_OPERATOR_NAME)
                .operatorRole(RepairConstants.SYSTEM_OPERATOR_ROLE)
                .createdAt(now)
                .build();
        repairEventMapper.insert(event);
    }

    private String detailLink(Long id) {
        return RepairConstants.DETAIL_LINK_PREFIX + id;
    }
}
