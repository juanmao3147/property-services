package com.community.property.community.service;

import com.community.property.common.api.PageResult;
import com.community.property.common.constant.LabelMaps;
import com.community.property.common.exception.BusinessException;
import com.community.property.community.dto.RoomQuery;
import com.community.property.community.dto.RoomRequest;
import com.community.property.community.dto.RoomVO;
import com.community.property.community.entity.Building;
import com.community.property.community.entity.Room;
import com.community.property.community.mapper.BuildingMapper;
import com.community.property.community.mapper.RoomMapper;
import com.community.property.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * 房屋查询与维护。community 始终由楼栋推导，不信任前端传值。
 */
@Service
@RequiredArgsConstructor
public class RoomService {

    private static final String DEFAULT_OCCUPANCY = "OCCUPIED";
    private static final Set<String> OCCUPANCY_CODES = LabelMaps.OCCUPANCY.keySet();

    private final RoomMapper roomMapper;
    private final BuildingMapper buildingMapper;

    public PageResult<RoomVO> page(RoomQuery query) {
        query.setKeyword(trimToNull(query.getKeyword()));
        query.setOccupancyStatus(trimToNull(query.getOccupancyStatus()));
        List<Room> rooms = roomMapper.selectPage(query);
        long total = roomMapper.countPage(query);
        List<RoomVO> list = rooms.stream().map(RoomVO::from).toList();
        return PageResult.of(list, total, query.getSafePage(), query.getSafeSize());
    }

    public List<RoomVO> mine() {
        Long userId = SecurityUtils.currentUserId();
        return roomMapper.selectMine(userId).stream().map(RoomVO::from).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public RoomVO create(RoomRequest request) {
        if (request.getBuildingId() == null) {
            throw BusinessException.badRequest("楼栋不能为空");
        }
        Building building = buildingMapper.findById(request.getBuildingId());
        if (building == null) {
            throw BusinessException.badRequest("楼栋不存在");
        }
        String roomNo = requireText(request.getRoomNo(), "房号不能为空");
        BigDecimal area = requireArea(request.getArea());
        String occupancy = resolveOccupancy(request.getOccupancyStatus(), DEFAULT_OCCUPANCY);
        Long ownerUserId = request.getOwnerUserId();
        validateOwner(ownerUserId);
        if (roomMapper.countByBuildingAndRoomNo(building.getId(), roomNo, null) > 0) {
            throw BusinessException.conflict("该楼栋下房号已存在");
        }
        Room room = Room.builder()
                .communityId(building.getCommunityId())
                .buildingId(building.getId())
                .roomNo(roomNo)
                .area(area)
                .ownerUserId(ownerUserId)
                .occupancyStatus(occupancy)
                .build();
        try {
            roomMapper.insert(room);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("该楼栋下房号已存在");
        }
        return RoomVO.from(roomMapper.findById(room.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public RoomVO update(Long id, RoomRequest request) {
        Room existing = roomMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("房屋不存在");
        }
        Long buildingId = existing.getBuildingId();
        if (request.getBuildingId() != null) {
            buildingId = request.getBuildingId();
        }
        Building building = buildingMapper.findById(buildingId);
        if (building == null) {
            throw BusinessException.badRequest("楼栋不存在");
        }
        String roomNo = existing.getRoomNo();
        if (request.getRoomNo() != null) {
            roomNo = requireText(request.getRoomNo(), "房号不能为空");
        }
        BigDecimal area = existing.getArea();
        if (request.getArea() != null) {
            area = requireArea(request.getArea());
        }
        String occupancy = existing.getOccupancyStatus();
        if (request.getOccupancyStatus() != null) {
            occupancy = resolveOccupancy(request.getOccupancyStatus(), existing.getOccupancyStatus());
        }
        Long ownerUserId = existing.getOwnerUserId();
        if (request.isOwnerUserIdPresent()) {
            ownerUserId = request.getOwnerUserId();
            validateOwner(ownerUserId);
        }
        if (roomMapper.countByBuildingAndRoomNo(building.getId(), roomNo, id) > 0) {
            throw BusinessException.conflict("该楼栋下房号已存在");
        }
        Room update = Room.builder()
                .id(id)
                .communityId(building.getCommunityId())
                .buildingId(building.getId())
                .roomNo(roomNo)
                .area(area)
                .ownerUserId(ownerUserId)
                .occupancyStatus(occupancy)
                .build();
        try {
            roomMapper.update(update);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("该楼栋下房号已存在");
        }
        return RoomVO.from(roomMapper.findById(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Room existing = roomMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("房屋不存在");
        }
        if (roomMapper.countRepairByRoomId(id) > 0
                || roomMapper.countAppealByRoomId(id) > 0
                || roomMapper.countBillByRoomId(id) > 0) {
            throw BusinessException.conflict("该房屋存在关联的报修、诉求或账单，无法删除");
        }
        try {
            roomMapper.deleteById(id);
        } catch (DataIntegrityViolationException e) {
            throw BusinessException.conflict("该房屋存在关联数据，无法删除");
        }
    }

    private void validateOwner(Long ownerUserId) {
        if (ownerUserId == null) {
            return;
        }
        if (roomMapper.countEnabledUser(ownerUserId) == 0) {
            throw BusinessException.badRequest("业主用户不存在或已停用");
        }
    }

    private BigDecimal requireArea(BigDecimal area) {
        if (area == null) {
            throw BusinessException.badRequest("房屋面积不能为空");
        }
        if (area.compareTo(BigDecimal.ZERO) <= 0) {
            throw BusinessException.badRequest("房屋面积必须大于0");
        }
        return area;
    }

    private String resolveOccupancy(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        if (!OCCUPANCY_CODES.contains(trimmed)) {
            throw BusinessException.badRequest("入住状态不合法");
        }
        return trimmed;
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
