package com.community.property.billing.mapper;

import com.community.property.billing.dto.PaymentQuery;
import com.community.property.billing.dto.PaymentVO;
import com.community.property.billing.entity.Payment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface PaymentMapper {

    int insert(Payment payment);

    PaymentVO selectVoById(@Param("id") Long id);

    List<PaymentVO> selectPage(@Param("q") PaymentQuery query);

    long countPage(@Param("q") PaymentQuery query);
}
