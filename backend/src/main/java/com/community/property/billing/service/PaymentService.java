package com.community.property.billing.service;

import com.community.property.billing.dto.PaymentQuery;
import com.community.property.billing.dto.PaymentVO;
import com.community.property.billing.mapper.PaymentMapper;
import com.community.property.billing.support.BillingHelper;
import com.community.property.common.api.PageResult;
import com.community.property.common.constant.LabelMaps;
import com.community.property.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 缴费记录查询：OWNER 仅本人，STAFF/ADMIN 全部；按 paidAt 倒序。
 */
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentMapper paymentMapper;

    @Transactional(readOnly = true)
    public PageResult<PaymentVO> page(PaymentQuery query) {
        query.setKeyword(BillingHelper.trimToNull(query.getKeyword()));
        query.setFeeType(BillingHelper.normalizeFeeTypeFilter(query.getFeeType()));
        query.setPeriod(BillingHelper.normalizePeriodFilter(query.getPeriod()));
        if (!BillingHelper.isStaffOrAdmin()) {
            // 业主强制仅本人：忽略前端传入的 ownerUserId
            query.setOwnerUserId(SecurityUtils.currentUserId());
        }
        List<PaymentVO> list = paymentMapper.selectPage(query);
        list.forEach(this::enrich);
        long total = paymentMapper.countPage(query);
        return PageResult.of(list, total, query.getSafePage(), query.getSafeSize());
    }

    private void enrich(PaymentVO vo) {
        vo.setFeeTypeLabel(LabelMaps.label(LabelMaps.FEE_TYPE, vo.getFeeType()));
        vo.setPayMethodLabel(LabelMaps.label(LabelMaps.PAY_METHOD, vo.getPayMethod()));
    }
}
