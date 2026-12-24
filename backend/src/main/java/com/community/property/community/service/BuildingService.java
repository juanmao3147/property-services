package com.community.property.community.service;

import com.community.property.common.exception.BusinessException;
import com.community.property.community.dto.BuildingRequest;
import com.community.property.community.dto.BuildingVO;
import com.community.property.community.entity.Building;
import com.community.property.community.mapper.BuildingMapper;
import com.community.property.community.mapper.CommunityMapper;
import com.community.property.community.mapper.RoomMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 楼栋维护。
 */
@Service
@RequiredArgsConstructor
public class BuildingService {

    private final BuildingMapper buildingMapper;
    private final CommunityMapper communityMapper;
    private final RoomMapper roomMapper;

    public List<BuildingVO> list(Long communityId, String keyword) {
        return buildingMapper.selectList(communityId, trimToNull(keyword)).stream()
                .map(BuildingVO::from)
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public BuildingVO create(BuildingRequest request) {
        if (request.getCommunityId() == null) {
            throw BusinessException.badRequest("所属小区不能为空");
        }
        Long communityId = request.getCommunityId();
        ensureCommunity(communityId);
        String code = requireText(request.getCode(), "楼栋编码不能为空");
        String name = requireText(request.getName(), "楼栋名称不能为空");
        int floors = request.getFloors() == null ? 1 : request.getFloors();
        int totalUnits = request.getTotalUnits() == null ? 0 : request.getTotalUnits();
        validateFloorsAndUnits(floors, totalUnits);
        ensureUnique(communityId, code, name, null);

        Building building = Building.builder()
                .communityId(communityId)
                .code(code)
                .name(name)
                .floors(floors)
                .totalUnits(totalUnits)
                .build();
        try {
            buildingMapper.insert(building);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("同一小区内楼栋编码或名称已存在");
        }
        return BuildingVO.from(buildingMapper.findById(building.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public BuildingVO update(Long id, BuildingRequest request) {
        Building existing = buildingMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("楼栋不存在");
        }
        Long communityId = existing.getCommunityId();
        if (request.getCommunityId() != null) {
            ensureCommunity(request.getCommunityId());
            communityId = request.getCommunityId();
        }
        String code = existing.getCode();
        if (request.getCode() != null) {
            code = requireText(request.getCode(), "楼栋编码不能为空");
        }
        String name = existing.getName();
        if (request.getName() != null) {
            name = requireText(request.getName(), "楼栋名称不能为空");
        }
        int floors = request.getFloors() == null ? existing.getFloors() : request.getFloors();
        int totalUnits = request.getTotalUnits() == null ? existing.getTotalUnits() : request.getTotalUnits();
        validateFloorsAndUnits(floors, totalUnits);
        ensureUnique(communityId, code, name, id);

        Building update = Building.builder()
                .id(id)
                .communityId(communityId)
                .code(code)
                .name(name)
                .floors(floors)
                .totalUnits(totalUnits)
                .build();
        try {
            buildingMapper.update(update);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("同一小区内楼栋编码或名称已存在");
        }
        if (!communityId.equals(existing.getCommunityId())) {
            // 楼栋换小区时同步 rooms 的冗余 community_id，保证冗余字段一致。
            roomMapper.updateCommunityByBuildingId(id, communityId);
        }
        return BuildingVO.from(buildingMapper.findById(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Building existing = buildingMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("楼栋不存在");
        }
        if (roomMapper.countByBuildingId(id) > 0) {
            throw BusinessException.conflict("该楼栋下存在房屋，无法删除");
        }
        try {
            buildingMapper.deleteById(id);
        } catch (DataIntegrityViolationException e) {
            throw BusinessException.conflict("该楼栋存在关联数据，无法删除");
        }
    }

    private void ensureCommunity(Long communityId) {
        if (communityMapper.findById(communityId) == null) {
            throw BusinessException.badRequest("所属小区不存在");
        }
    }

    private void ensureUnique(Long communityId, String code, String name, Long excludeId) {
        if (buildingMapper.countByCommunityAndCode(communityId, code, excludeId) > 0) {
            throw BusinessException.conflict("同一小区内楼栋编码已存在");
        }
        if (buildingMapper.countByCommunityAndName(communityId, name, excludeId) > 0) {
            throw BusinessException.conflict("同一小区内楼栋名称已存在");
        }
    }

    private void validateFloorsAndUnits(int floors, int totalUnits) {
        if (floors < 1) {
            throw BusinessException.badRequest("楼层数必须大于等于1");
        }
        if (totalUnits < 0) {
            throw BusinessException.badRequest("总户数不能小于0");
        }
    }

    private String requireText(String value, String message) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw BusinessException.badRequest(message);
        }
        return trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
