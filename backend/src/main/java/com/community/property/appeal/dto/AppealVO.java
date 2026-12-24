package com.community.property.appeal.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 便民诉求/投诉视图，字段与 docs/API.md 7.2 完全一致。
 * 列表接口返回 events/supervisions 为空数组；详情接口返回完整轨迹与督办记录。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppealVO {

    private Long id;
    private String appealNo;
    private Long communityId;
    private String communityName;
    private Long buildingId;
    private String buildingName;
    private Long roomId;
    private String roomNo;
    private Long ownerUserId;
    private String ownerName;
    private String ownerPhone;
    private String contactPhone;
    private String type;
    private String typeLabel;
    private String category;
    private String title;
    private String content;
    private String status;
    private String statusLabel;
    private Long handlerId;
    private String handlerName;
    private String result;
    private LocalDateTime repliedAt;
    private LocalDateTime completedAt;
    private Integer superviseCount;
    private LocalDateTime lastSupervisedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @Builder.Default
    private List<AppealEventVO> events = List.of();
    @Builder.Default
    private List<AppealSupervisionVO> supervisions = List.of();
}
