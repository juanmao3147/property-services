package com.community.property.billing.service;

import com.community.property.billing.constant.BillingConstants;
import com.community.property.billing.dto.BillingBuildingRef;
import com.community.property.billing.dto.ParkingSpaceRequest;
import com.community.property.billing.dto.ParkingSpaceVO;
import com.community.property.billing.dto.BillingUserRef;
import com.community.property.billing.entity.ParkingSpace;
import com.community.property.billing.mapper.BillingRefMapper;
import com.community.property.billing.mapper.ParkingSpaceMapper;
import com.community.property.billing.support.BillingHelper;
import com.community.property.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 停车位维护：同小区 spaceNo 唯一；存在账单的停车位不可删除。
 */
@Service
@RequiredArgsConstructor
public class ParkingSpaceService {

    private final ParkingSpaceMapper parkingSpaceMapper;
    private final BillingRefMapper billingRefMapper;

    @Transactional(readOnly = true)
    public List<ParkingSpaceVO> list(Long communityId, String keyword) {
        return parkingSpaceMapper.selectVoList(communityId, BillingHelper.trimToNull(keyword));
    }

    @Transactional(rollbackFor = Exception.class)
    public ParkingSpaceVO create(ParkingSpaceRequest request) {
        validate(request, null);
        ParkingSpace entity = ParkingSpace.builder()
                .communityId(request.getCommunityId())
                .buildingId(request.getBuildingId())
                .spaceNo(request.getSpaceNo().trim())
                .ownerUserId(request.getOwnerUserId())
                .plateNumber(BillingHelper.trimToNull(request.getPlateNumber()))
                .status(resolveStatus(request.getStatus(), BillingConstants.STATUS_ACTIVE))
                .build();
        try {
            parkingSpaceMapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("该小区已存在相同编号的停车位");
        }
        return requireVo(entity.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public ParkingSpaceVO update(Long id, ParkingSpaceRequest request) {
        ParkingSpace existing = parkingSpaceMapper.selectById(id);
        if (existing == null) {
            throw BusinessException.notFound("停车位不存在");
        }
        validate(request, id);
        existing.setCommunityId(request.getCommunityId());
        existing.setBuildingId(request.getBuildingId());
        existing.setSpaceNo(request.getSpaceNo().trim());
        existing.setOwnerUserId(request.getOwnerUserId());
        existing.setPlateNumber(BillingHelper.trimToNull(request.getPlateNumber()));
        existing.setStatus(resolveStatus(request.getStatus(), existing.getStatus()));
        try {
            parkingSpaceMapper.update(existing);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("该小区已存在相同编号的停车位");
        }
        return requireVo(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        ParkingSpace existing = parkingSpaceMapper.selectById(id);
        if (existing == null) {
            throw BusinessException.notFound("停车位不存在");
        }
        if (parkingSpaceMapper.countBillsBySpaceId(id) > 0) {
            throw BusinessException.conflict("该停车位存在关联账单，无法删除");
        }
        try {
            parkingSpaceMapper.deleteById(id);
        } catch (DataIntegrityViolationException e) {
            throw BusinessException.conflict("该停车位存在关联账单，无法删除");
        }
    }

    private void validate(ParkingSpaceRequest request, Long excludeId) {
        Long communityId = request.getCommunityId();
        if (communityId == null) {
            throw BusinessException.badRequest("小区不能为空");
        }
        if (billingRefMapper.selectCommunityName(communityId) == null) {
            throw BusinessException.badRequest("小区不存在");
        }
        if (request.getBuildingId() != null) {
            BillingBuildingRef building = billingRefMapper.selectBuilding(request.getBuildingId());
            if (building == null) {
                throw BusinessException.badRequest("楼栋不存在");
            }
            if (!communityId.equals(building.getCommunityId())) {
                throw BusinessException.badRequest("楼栋不属于所选小区");
            }
        }
        if (request.getOwnerUserId() != null) {
            BillingUserRef owner = billingRefMapper.selectUser(request.getOwnerUserId());
            if (owner == null || owner.getStatus() == null || owner.getStatus() != 1) {
                throw BusinessException.badRequest("业主不存在或已停用");
            }
        }
        String spaceNo = request.getSpaceNo() == null ? null : request.getSpaceNo().trim();
        if (spaceNo == null || spaceNo.isEmpty()) {
            throw BusinessException.badRequest("车位编号不能为空");
        }
        ParkingSpace duplicate = parkingSpaceMapper.selectByCommunityAndSpaceNo(communityId, spaceNo);
        if (duplicate != null && !duplicate.getId().equals(excludeId)) {
            throw BusinessException.conflict("该小区已存在相同编号的停车位");
        }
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

    private ParkingSpaceVO requireVo(Long id) {
        ParkingSpaceVO vo = parkingSpaceMapper.selectVoById(id);
        if (vo == null) {
            throw BusinessException.notFound("停车位不存在");
        }
        return vo;
    }
}
