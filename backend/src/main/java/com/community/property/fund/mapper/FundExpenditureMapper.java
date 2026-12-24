package com.community.property.fund.mapper;

import com.community.property.fund.dto.FundQuery;
import com.community.property.fund.entity.FundExpenditure;
import com.community.property.fund.vo.FundExpenditureVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface FundExpenditureMapper {

    int insert(FundExpenditure expenditure);

    FundExpenditureVO findById(@Param("id") Long id);

    List<FundExpenditureVO> selectPage(FundQuery query);

    long countPage(FundQuery query);

    List<FundExpenditureVO> selectPublicList(@Param("communityId") Long communityId,
                                             @Param("buildingId") Long buildingId);
}
