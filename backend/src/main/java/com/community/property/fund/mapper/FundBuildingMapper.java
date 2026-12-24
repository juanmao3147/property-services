package com.community.property.fund.mapper;

import com.community.property.fund.dto.BuildingRef;
import com.community.property.fund.dto.FundBuildingRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface FundBuildingMapper {

    BuildingRef findBuildingById(@Param("id") Long id);

    /**
     * 按小区范围查询全部楼栋并同时带出台账余额与流水汇总，避免逐楼栋 N+1 查询。
     */
    List<FundBuildingRow> selectBuildingFundRows(@Param("communityId") Long communityId,
                                                 @Param("buildingId") Long buildingId);
}
