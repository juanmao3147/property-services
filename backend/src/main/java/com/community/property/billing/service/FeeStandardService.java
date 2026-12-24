package com.community.property.billing.service;

import com.community.property.billing.constant.BillingConstants;
import com.community.property.billing.dto.FeeStandardRequest;
import com.community.property.billing.dto.FeeStandardUpdateRequest;
import com.community.property.billing.dto.FeeStandardVO;
import com.community.property.billing.entity.FeeStandard;
import com.community.property.billing.mapper.BillingRefMapper;
import com.community.property.billing.mapper.FeeStandardMapper;
import com.community.property.common.constant.LabelMaps;
import com.community.property.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;
import java.util.List;

/**
 * 收费标准：按小区 + 收费类型唯一，STAFF/ADMIN 维护，生效标准参与月度账单生成。
 */
@Service
@RequiredArgsConstructor
public class FeeStandardService {

    private final FeeStandardMapper feeStandardMapper;
    private final BillingRefMapper billingRefMapper;

    @Transactional(readOnly = true)
    public List<FeeStandardVO> list(Long communityId) {
        List<FeeStandardVO> list = feeStandardMapper.selectVoList(communityId);
        list.forEach(this::fillLabels);
        return list;
    }

    @Transactional(rollbackFor = Exception.class)
    public FeeStandardVO create(FeeStandardRequest request) {
        Long communityId = request.getCommunityId();
        requireCommunity(communityId);
        String feeType = normalizeFeeType(request.getFeeType());
        String status = resolveStatus(request.getStatus(), BillingConstants.STATUS_ACTIVE);
        String name = request.getName().trim();
        String unit = request.getUnit().trim();
        if (feeStandardMapper.selectByCommunityAndType(communityId, feeType) != null) {
            throw BusinessException.conflict("该小区已存在相同类型的收费标准");
        }
        FeeStandard entity = FeeStandard.builder()
                .communityId(communityId)
                .feeType(feeType)
                .name(name)
                .unitPrice(request.getUnitPrice().setScale(2, RoundingMode.HALF_UP))
                .unit(unit)
                .effectiveDate(request.getEffectiveDate())
                .status(status)
                .build();
        try {
            feeStandardMapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("该小区已存在相同类型的收费标准");
        }
        return requireVo(entity.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public FeeStandardVO update(Long id, FeeStandardUpdateRequest request) {
        FeeStandard existing = feeStandardMapper.selectById(id);
        if (existing == null) {
            throw BusinessException.notFound("收费标准不存在");
        }
        existing.setName(request.getName().trim());
        existing.setUnitPrice(request.getUnitPrice().setScale(2, RoundingMode.HALF_UP));
        existing.setUnit(request.getUnit().trim());
        existing.setEffectiveDate(request.getEffectiveDate());
        existing.setStatus(resolveStatus(request.getStatus(), existing.getStatus()));
        feeStandardMapper.update(existing);
        return requireVo(id);
    }

    private void requireCommunity(Long communityId) {
        if (communityId == null) {
            throw BusinessException.badRequest("小区不能为空");
        }
        if (billingRefMapper.selectCommunityName(communityId) == null) {
            throw BusinessException.badRequest("小区不存在");
        }
    }

    private String normalizeFeeType(String raw) {
        String feeType = raw == null ? null : raw.trim();
        if (feeType == null || !BillingConstants.FEE_TYPES.contains(feeType)) {
            throw BusinessException.badRequest("收费类型只能是 PROPERTY 或 PARKING");
        }
        return feeType;
    }

    private String resolveStatus(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String status = raw.trim();
        if (!BillingConstants.STANDARD_STATUSES.contains(status)) {
            throw BusinessException.badRequest("状态只能是 ACTIVE 或 INACTIVE");
        }
        return status;
    }

    private FeeStandardVO requireVo(Long id) {
        FeeStandardVO vo = feeStandardMapper.selectVoById(id);
        if (vo == null) {
            throw BusinessException.notFound("收费标准不存在");
        }
        fillLabels(vo);
        return vo;
    }

    private void fillLabels(FeeStandardVO vo) {
        vo.setFeeTypeLabel(LabelMaps.label(LabelMaps.FEE_TYPE, vo.getFeeType()));
    }
}
