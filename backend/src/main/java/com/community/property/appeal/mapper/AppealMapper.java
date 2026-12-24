package com.community.property.appeal.mapper;

import com.community.property.appeal.dto.AppealQuery;
import com.community.property.appeal.entity.Appeal;
import com.community.property.appeal.entity.RoomRef;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 便民诉求/投诉主表访问。状态迁移全部使用带当前状态条件的 UPDATE，返回 0 表示并发冲突或状态不合法。
 */
@Mapper
public interface AppealMapper {

    Appeal findById(@Param("id") Long id);

    List<Appeal> selectPage(@Param("q") AppealQuery query, @Param("ownerUserId") Long ownerUserId);

    long countPage(@Param("q") AppealQuery query, @Param("ownerUserId") Long ownerUserId);

    RoomRef findRoomById(@Param("roomId") Long roomId);

    int insert(Appeal appeal);

    int updateAppealNo(@Param("id") Long id, @Param("appealNo") String appealNo, @Param("updatedAt") LocalDateTime updatedAt);

    int accept(@Param("id") Long id, @Param("handlerId") Long handlerId, @Param("handlerName") String handlerName,
               @Param("now") LocalDateTime now);

    int startProcessing(@Param("id") Long id, @Param("now") LocalDateTime now);

    int reply(@Param("id") Long id, @Param("result") String result, @Param("now") LocalDateTime now);

    int complete(@Param("id") Long id, @Param("now") LocalDateTime now);

    int supervise(@Param("id") Long id, @Param("now") LocalDateTime now);
}
