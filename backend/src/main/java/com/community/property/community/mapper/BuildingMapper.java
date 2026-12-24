package com.community.property.community.mapper;

import com.community.property.community.entity.Building;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface BuildingMapper {

    List<Building> selectList(@Param("communityId") Long communityId, @Param("keyword") String keyword);

    Building findById(@Param("id") Long id);

    int countByCommunityId(@Param("communityId") Long communityId);

    int countByCommunityAndCode(@Param("communityId") Long communityId,
                                @Param("code") String code,
                                @Param("excludeId") Long excludeId);

    int countByCommunityAndName(@Param("communityId") Long communityId,
                                @Param("name") String name,
                                @Param("excludeId") Long excludeId);

    int insert(Building building);

    int update(Building building);

    int deleteById(@Param("id") Long id);
}
