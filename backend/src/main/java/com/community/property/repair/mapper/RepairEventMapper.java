package com.community.property.repair.mapper;

import com.community.property.repair.entity.RepairEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface RepairEventMapper {

    int insert(RepairEvent event);

    List<RepairEvent> findByRepairId(@Param("repairId") Long repairId);
}
