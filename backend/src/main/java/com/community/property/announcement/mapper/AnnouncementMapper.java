package com.community.property.announcement.mapper;

import com.community.property.announcement.dto.AnnouncementQuery;
import com.community.property.announcement.entity.Announcement;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AnnouncementMapper {

    List<Announcement> selectPage(@Param("q") AnnouncementQuery query);

    long countPage(@Param("q") AnnouncementQuery query);

    Announcement findById(@Param("id") Long id);

    int countCommunityById(@Param("id") Long id);

    int insert(Announcement announcement);

    /**
     * 条件更新：仅当数据库中的 status 仍等于 expectedStatus 时更新，避免并发下重复发布/重复通知。
     */
    int update(@Param("a") Announcement announcement, @Param("expectedStatus") String expectedStatus);

    int publishIfDraft(@Param("id") Long id,
                       @Param("publishedAt") LocalDateTime publishedAt,
                       @Param("publisherId") Long publisherId);

    int incrementViewCount(@Param("id") Long id);

    int deleteById(@Param("id") Long id);
}
