package com.community.property.billing.mapper;

import com.community.property.billing.dto.BuildingRef;
import com.community.property.billing.dto.UserRef;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 计费相关基础数据引用查询（小区 / 楼栋 / 用户），用于校验与关联展示。
 */
@Mapper
public interface BillingRefMapper {

    String selectCommunityName(@Param("id") Long id);

    BuildingRef selectBuilding(@Param("id") Long id);

    UserRef selectUser(@Param("id") Long id);
}
