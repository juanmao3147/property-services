package com.community.property.fund.mapper;

import com.community.property.fund.dto.FundQuery;
import com.community.property.fund.entity.FundDeposit;
import com.community.property.fund.vo.FundDepositVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface FundDepositMapper {

    int insert(FundDeposit deposit);

    FundDepositVO findById(@Param("id") Long id);

    List<FundDepositVO> selectPage(FundQuery query);

    long countPage(FundQuery query);

    List<FundDepositVO> selectPublicList(@Param("communityId") Long communityId,
                                         @Param("buildingId") Long buildingId);
}
