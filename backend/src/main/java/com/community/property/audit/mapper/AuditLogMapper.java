package com.community.property.audit.mapper;

import com.community.property.audit.dto.AuditLogQuery;
import com.community.property.audit.entity.AuditLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AuditLogMapper {

    int insert(AuditLog log);

    List<AuditLog> selectPage(@Param("q") AuditLogQuery query);

    long countPage(@Param("q") AuditLogQuery query);

    List<String> selectDistinctActions();
}
