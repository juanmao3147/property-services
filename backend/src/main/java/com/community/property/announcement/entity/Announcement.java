package com.community.property.announcement.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Announcement {

    private Long id;
    private Long communityId;
    private String communityName;
    private String category;
    private String title;
    private String content;
    private Boolean isPinned;
    private String status;
    private LocalDateTime publishedAt;
    private Long publisherId;
    private String publisherName;
    private Integer viewCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
