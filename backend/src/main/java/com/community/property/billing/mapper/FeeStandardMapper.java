package com.community.property.billing.mapper;

import com.community.property.billing.dto.FeeStandardVO;
import com.community.property.billing.entity.FeeStandard;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface FeeStandardMapper {

    List<FeeStandardVO> selectVoList(@Param("communityId") Long communityId);

    FeeStandardVO selectVoById(@Param("id") Long id);

    FeeStandard selectById(@Param("id") Long id);

    FeeStandard selectByCommunityAndType(@Param("communityId") Long communityId, @Param("feeType") String feeType);

    int insert(FeeStandard feeStandard);

    int update(FeeStandard feeStandard);
}
