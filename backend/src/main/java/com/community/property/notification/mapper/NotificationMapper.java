package com.community.property.notification.mapper;

import com.community.property.notification.dto.NotificationRecipient;
import com.community.property.notification.entity.Notification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface NotificationMapper {

    int insert(Notification notification);

    Notification findById(@Param("id") Long id);

    List<Notification> selectPage(@Param("userId") Long userId,
                                  @Param("unreadOnly") boolean unreadOnly,
                                  @Param("offset") int offset,
                                  @Param("size") int size);

    long countPage(@Param("userId") Long userId, @Param("unreadOnly") boolean unreadOnly);

    int countUnread(@Param("userId") Long userId);

    int markRead(@Param("id") Long id, @Param("userId") Long userId, @Param("readAt") LocalDateTime readAt);

    int markAllRead(@Param("userId") Long userId, @Param("readAt") LocalDateTime readAt);

    int updatePushStatus(@Param("id") Long id, @Param("pushStatus") String pushStatus);

    NotificationRecipient findRecipientById(@Param("userId") Long userId);

    List<NotificationRecipient> findRecipientsByRoles(@Param("roles") List<String> roles,
                                                      @Param("communityId") Long communityId);
}
