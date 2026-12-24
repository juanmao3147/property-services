package com.community.property.repair.service;

import com.community.property.common.constant.LabelMaps;
import com.community.property.repair.constant.RepairConstants;
import com.community.property.repair.dto.RepairEventVO;
import com.community.property.repair.dto.RepairVO;
import com.community.property.repair.entity.RepairEvent;
import com.community.property.repair.entity.RepairOrder;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 将 repair_orders / repair_events 实体装配为对外的 RepairVO：
 * 状态/紧急程度中文标签、图片 JSON 数组反序列化、overdue 计算结果。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RepairAssembler {

    private final ObjectMapper objectMapper;

    public RepairVO toVO(RepairOrder order, List<RepairEvent> events, LocalDateTime now) {
        if (order == null) {
            return null;
        }
        List<RepairEventVO> eventVOs = new ArrayList<>();
        if (events != null) {
            for (RepairEvent event : events) {
                if (event != null) {
                    eventVOs.add(RepairEventVO.from(event));
                }
            }
        }
        return RepairVO.builder()
                .id(order.getId())
                .orderNo(order.getOrderNo())
                .communityId(order.getCommunityId())
                .communityName(order.getCommunityName())
                .buildingId(order.getBuildingId())
                .buildingName(order.getBuildingName())
                .roomId(order.getRoomId())
                .roomNo(order.getRoomNo())
                .ownerUserId(order.getOwnerUserId())
                .ownerName(order.getOwnerName())
                .ownerPhone(order.getOwnerPhone())
                .category(order.getCategory())
                .title(order.getTitle())
                .description(order.getDescription())
                .contactName(order.getContactName())
                .contactPhone(order.getContactPhone())
                .urgency(order.getUrgency())
                .urgencyLabel(LabelMaps.label(LabelMaps.URGENCY, order.getUrgency()))
                .status(order.getStatus())
                .statusLabel(LabelMaps.label(LabelMaps.REPAIR_STATUS, order.getStatus()))
                .images(readUrlList(order.getImages()))
                .acceptorId(order.getAcceptorId())
                .acceptorName(order.getAcceptorName())
                .workerName(order.getWorkerName())
                .assignedAt(order.getAssignedAt())
                .acceptedAt(order.getAcceptedAt())
                .startedAt(order.getStartedAt())
                .completedAt(order.getCompletedAt())
                .repairResult(order.getRepairResult())
                .completeImages(readUrlList(order.getCompleteImages()))
                .confirmedAt(order.getConfirmedAt())
                .evaluationScore(order.getEvaluationScore())
                .evaluationComment(order.getEvaluationComment())
                .evaluatedAt(order.getEvaluatedAt())
                .reworkCount(order.getReworkCount() == null ? 0 : order.getReworkCount())
                .reworkReason(order.getReworkReason())
                .acceptDeadline(order.getAcceptDeadline())
                .processDeadline(order.getProcessDeadline())
                .reminderCount(order.getReminderCount() == null ? 0 : order.getReminderCount())
                .escalated(Boolean.TRUE.equals(order.getEscalated()))
                .escalatedAt(order.getEscalatedAt())
                .escalationLevel(order.getEscalationLevel() == null ? 0 : order.getEscalationLevel())
                .overdue(isOverdue(order, now))
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .events(eventVOs)
                .build();
    }

    public List<RepairVO> toVOList(List<RepairOrder> orders, LocalDateTime now) {
        if (orders == null || orders.isEmpty()) {
            return new ArrayList<>();
        }
        List<RepairVO> list = new ArrayList<>(orders.size());
        for (RepairOrder order : orders) {
            // 列表不返回时间线，events 固定为空数组。
            list.add(toVO(order, List.of(), now));
        }
        return list;
    }

    /**
     * overdue 口径（docs/API.md 6.2）：
     * PENDING 且 acceptDeadline < now；ASSIGNED/PROCESSING/REWORK 且 processDeadline < now；其它状态 false。
     */
    public boolean isOverdue(RepairOrder order, LocalDateTime now) {
        if (order == null || order.getStatus() == null || now == null) {
            return false;
        }
        String status = order.getStatus();
        if (RepairConstants.STATUS_PENDING.equals(status)) {
            return order.getAcceptDeadline() != null && order.getAcceptDeadline().isBefore(now);
        }
        if (RepairConstants.PROCESS_STATUSES.contains(status)) {
            return order.getProcessDeadline() != null && order.getProcessDeadline().isBefore(now);
        }
        return false;
    }

    public List<String> readUrlList(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<String> parsed = objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
            if (parsed == null) {
                return new ArrayList<>();
            }
            List<String> result = new ArrayList<>(parsed.size());
            for (String item : parsed) {
                if (item != null && !item.isBlank()) {
                    result.add(item);
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("Failed to parse repair image JSON array: {}", json, e);
            return new ArrayList<>();
        }
    }
}
