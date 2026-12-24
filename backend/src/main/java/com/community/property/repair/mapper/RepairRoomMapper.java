package com.community.property.repair.mapper;

import com.community.property.repair.dto.RepairRoomRef;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RepairRoomMapper {

    RepairRoomRef findById(@Param("id") Long id);
}
