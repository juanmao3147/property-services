package com.community.property.billing.mapper;

import com.community.property.billing.dto.ParkingSpaceVO;
import com.community.property.billing.entity.ParkingSpace;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ParkingSpaceMapper {

    List<ParkingSpaceVO> selectVoList(@Param("communityId") Long communityId, @Param("keyword") String keyword);

    ParkingSpaceVO selectVoById(@Param("id") Long id);

    ParkingSpace selectById(@Param("id") Long id);

    ParkingSpace selectByCommunityAndSpaceNo(@Param("communityId") Long communityId, @Param("spaceNo") String spaceNo);

    int insert(ParkingSpace parkingSpace);

    int update(ParkingSpace parkingSpace);

    int deleteById(@Param("id") Long id);

    long countBillsBySpaceId(@Param("spaceId") Long spaceId);
}
