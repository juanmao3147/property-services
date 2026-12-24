package com.community.property.system.mapper;

import com.community.property.system.entity.Role;
import com.community.property.system.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户基础查询（认证使用）。用户管理相关查询由 system 模块在其上扩展。
 */
@Mapper
public interface UserMapper {

    User findByUsername(@Param("username") String username);

    User findById(@Param("id") Long id);

    User findByOpenid(@Param("openid") String openid);

    List<Role> findRolesByUserId(@Param("userId") Long userId);

    Long findRoleIdByCode(@Param("code") String code);

    int countByUsername(@Param("username") String username);

    int insert(User user);

    int insertUserRole(@Param("userId") Long userId, @Param("roleId") Long roleId);

    int updateLastLogin(@Param("id") Long id, @Param("loginAt") LocalDateTime loginAt);
}
