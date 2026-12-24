package com.community.property.community.mapper;

import com.community.property.community.entity.Community;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface CommunityMapper {

    List<Community> selectList();

    Community findById(@Param("id") Long id);

    int countByCode(@Param("code") String code, @Param("excludeId") Long excludeId);

    int insert(Community community);

    int update(Community community);

    int deleteById(@Param("id") Long id);
}
