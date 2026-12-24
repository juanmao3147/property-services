package com.community.property.appeal.mapper;

import com.community.property.appeal.entity.AppealEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AppealEventMapper {

    int insert(AppealEvent event);

    List<AppealEvent> findByAppealId(@Param("appealId") Long appealId);
}
