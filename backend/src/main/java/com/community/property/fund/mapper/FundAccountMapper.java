package com.community.property.fund.mapper;

import com.community.property.fund.entity.FundAccount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FundAccountMapper {

    /**
     * 初始化楼栋台账（已存在则不做任何变更）。使用 INSERT ... ON DUPLICATE KEY UPDATE
     * 在唯一键 building_id 上取得排他锁，避免 INSERT IGNORE 共享锁 + SELECT FOR UPDATE 升级导致死锁。
     */
    int initAccount(@Param("communityId") Long communityId, @Param("buildingId") Long buildingId);

    /**
     * 事务内锁定并读取楼栋台账行。
     */
    FundAccount selectForUpdate(@Param("buildingId") Long buildingId);

    int updateTotals(FundAccount account);
}
