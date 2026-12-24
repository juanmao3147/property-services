package com.community.property.announcement.dto;

import com.community.property.announcement.entity.Announcement;
import com.community.property.common.constant.LabelMaps;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AnnouncementVO {

    private Long id;
    private Long communityId;
    private String communityName;
    private String category;
    private String categoryLabel;
    private String title;
    private String content;
    private Boolean isPinned;
    private String status;
    private String statusLabel;
    private LocalDateTime publishedAt;
    private Long publisherId;
    private String publisherName;
    private Integer viewCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static AnnouncementVO from(Announcement announcement) {
        if (announcement == null) {
            return null;
        }
        return AnnouncementVO.builder()
                .id(announcement.getId())
                .communityId(announcement.getCommunityId())
                .communityName(announcement.getCommunityName())
                .category(announcement.getCategory())
                .categoryLabel(LabelMaps.label(LabelMaps.ANNOUNCEMENT_CATEGORY, announcement.getCategory()))
                .title(announcement.getTitle())
                .content(announcement.getContent())
                .isPinned(Boolean.TRUE.equals(announcement.getIsPinned()))
                .status(announcement.getStatus())
                .statusLabel(LabelMaps.label(LabelMaps.ANNOUNCEMENT_STATUS, announcement.getStatus()))
                .publishedAt(announcement.getPublishedAt())
                .publisherId(announcement.getPublisherId())
                .publisherName(announcement.getPublisherName())
                .viewCount(announcement.getViewCount() == null ? 0 : announcement.getViewCount())
                .createdAt(announcement.getCreatedAt())
                .updatedAt(announcement.getUpdatedAt())
                .build();
    }
}
