package com.community.property.system.mapper;

import com.community.property.system.dto.UserOptionVO;
import com.community.property.system.dto.UserQuery;
import com.community.property.system.entity.Role;
import com.community.property.system.entity.User;
import com.community.property.system.entity.UserRoleRow;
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

    // ---------- 用户管理（system 模块扩展，注意保持认证查询行为不变） ----------

    List<User> selectUserPage(@Param("q") UserQuery query);

    long countUserPage(@Param("q") UserQuery query);

    List<UserOptionVO> selectUserOptions(@Param("role") String role, @Param("communityId") Long communityId);

    List<Role> findAllRoles();

    List<UserRoleRow> findRolesByUserIds(@Param("userIds") List<Long> userIds);

    int countCommunityById(@Param("id") Long id);

    /**
     * 锁定当前所有启用状态的 ADMIN 用户，用于“至少保留一名启用 ADMIN”校验（事务内调用）。
     */
    List<Long> lockEnabledAdminIds();

    int updateUser(User user);

    int updatePassword(@Param("id") Long id, @Param("passwordHash") String passwordHash);

    int deleteUserRoles(@Param("userId") Long userId);
}
