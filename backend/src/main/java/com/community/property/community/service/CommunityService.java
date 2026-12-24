package com.community.property.community.service;

import com.community.property.common.exception.BusinessException;
import com.community.property.community.dto.CommunityRequest;
import com.community.property.community.dto.CommunityVO;
import com.community.property.community.entity.Community;
import com.community.property.community.mapper.BuildingMapper;
import com.community.property.community.mapper.CommunityMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 小区维护。
 */
@Service
@RequiredArgsConstructor
public class CommunityService {

    private final CommunityMapper communityMapper;
    private final BuildingMapper buildingMapper;

    public List<CommunityVO> list() {
        return communityMapper.selectList().stream().map(CommunityVO::from).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public CommunityVO create(CommunityRequest request) {
        String code = requireText(request.getCode(), "小区编码不能为空");
        String name = requireText(request.getName(), "小区名称不能为空");
        String address = requireText(request.getAddress(), "小区地址不能为空");
        if (communityMapper.countByCode(code, null) > 0) {
            throw BusinessException.conflict("小区编码已存在");
        }
        Community community = Community.builder()
                .code(code)
                .name(name)
                .address(address)
                .propertyCompany(trimToNull(request.getPropertyCompany()))
                .contactPhone(trimToNull(request.getContactPhone()))
                .build();
        try {
            communityMapper.insert(community);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("小区编码已存在");
        }
        return CommunityVO.from(communityMapper.findById(community.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public CommunityVO update(Long id, CommunityRequest request) {
        Community existing = communityMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("小区不存在");
        }
        String code = existing.getCode();
        if (request.getCode() != null) {
            code = requireText(request.getCode(), "小区编码不能为空");
        }
        String name = existing.getName();
        if (request.getName() != null) {
            name = requireText(request.getName(), "小区名称不能为空");
        }
        String address = existing.getAddress();
        if (request.getAddress() != null) {
            address = requireText(request.getAddress(), "小区地址不能为空");
        }
        String propertyCompany = existing.getPropertyCompany();
        if (request.getPropertyCompany() != null) {
            propertyCompany = trimToNull(request.getPropertyCompany());
        }
        String contactPhone = existing.getContactPhone();
        if (request.getContactPhone() != null) {
            contactPhone = trimToNull(request.getContactPhone());
        }
        if (!code.equals(existing.getCode()) && communityMapper.countByCode(code, id) > 0) {
            throw BusinessException.conflict("小区编码已存在");
        }
        Community update = Community.builder()
                .id(id)
                .code(code)
                .name(name)
                .address(address)
                .propertyCompany(propertyCompany)
                .contactPhone(contactPhone)
                .build();
        try {
            communityMapper.update(update);
        } catch (DuplicateKeyException e) {
            throw BusinessException.conflict("小区编码已存在");
        }
        return CommunityVO.from(communityMapper.findById(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Community existing = communityMapper.findById(id);
        if (existing == null) {
            throw BusinessException.notFound("小区不存在");
        }
        if (buildingMapper.countByCommunityId(id) > 0) {
            throw BusinessException.conflict("该小区下存在楼栋，无法删除");
        }
        try {
            communityMapper.deleteById(id);
        } catch (DataIntegrityViolationException e) {
            throw BusinessException.conflict("该小区存在关联数据，无法删除");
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
