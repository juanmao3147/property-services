package com.community.property.appeal.mapper;

import com.community.property.appeal.entity.AppealSupervision;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AppealSupervisionMapper {

    int insert(AppealSupervision supervision);

    List<AppealSupervision> findByAppealId(@Param("appealId") Long appealId);
}
