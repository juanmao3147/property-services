package com.community.property.audit.service;

import com.community.property.audit.dto.AuditLogQuery;
import com.community.property.audit.entity.AuditLog;
import com.community.property.audit.mapper.AuditLogMapper;
import com.community.property.common.api.PageResult;
import com.community.property.common.exception.BusinessException;
import com.community.property.security.LoginUser;
import com.community.property.security.SecurityUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;

    /**
     * 持久化一条审计日志；审计失败不影响主业务。
     */
    public void save(AuditLog auditLog) {
        if (auditLog == null) {
            return;
        }
        try {
            normalize(auditLog);
            auditLogMapper.insert(auditLog);
        } catch (Exception e) {
            log.error("Failed to save audit log, action={}", auditLog.getAction(), e);
        }
    }

    /**
     * 系统/定时任务审计（无登录上下文）。
     */
    public void recordSystem(String action, String resourceType, Object resourceId, String summary, Object detail) {
        AuditLog auditLog = AuditLog.builder()
                .username("system")
                .operatorName("系统任务")
                .userRole("SYSTEM")
                .action(action)
                .resourceType(resourceType)
                .resourceId(resourceId == null ? null : String.valueOf(resourceId))
                .summary(summary)
                .detail(toJson(detail))
                .result("SUCCESS")
                .createdAt(LocalDateTime.now())
                .build();
        save(auditLog);
    }

    /**
     * 当前登录用户主动记录的业务审计（Controller 已标注 @Audit 时无需重复调用）。
     */
    public void recordUser(String action, String resourceType, Object resourceId, String summary, Object detail) {
        LoginUser current = SecurityUtils.currentUserOrNull();
        AuditLog auditLog = AuditLog.builder()
                .userId(current == null ? null : current.getId())
                .username(current == null ? "system" : current.getUsername())
                .operatorName(current == null ? "系统任务" : current.getRealName())
                .userRole(current == null ? "SYSTEM" : String.join(",", current.getRoles()))
                .action(action)
                .resourceType(resourceType)
                .resourceId(resourceId == null ? null : String.valueOf(resourceId))
                .summary(summary)
                .detail(toJson(detail))
                .result("SUCCESS")
                .createdAt(LocalDateTime.now())
                .build();
        save(auditLog);
    }

    public PageResult<AuditLog> page(AuditLogQuery query) {
        validateDateRange(query.getStartDate(), query.getEndDate());
        query.setKeyword(trimToNull(query.getKeyword()));
        query.setAction(trimToNull(query.getAction()));
        query.setResourceType(trimToNull(query.getResourceType()));
        query.setResult(trimToNull(query.getResult()));
        List<AuditLog> list = auditLogMapper.selectPage(query);
        long total = auditLogMapper.countPage(query);
        return PageResult.of(list, total, query.getSafePage(), query.getSafeSize());
    }

    public List<String> actions() {
        return auditLogMapper.selectDistinctActions();
    }

    public String toJson(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            return s.length() > 8000 ? s.substring(0, 8000) : s;
        }
        try {
            String json = objectMapper.writeValueAsString(value);
            return json.length() > 8000 ? json.substring(0, 8000) : json;
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private void normalize(AuditLog log) {
        log.setAction(cut(log.getAction(), 100));
        log.setResourceType(cut(log.getResourceType(), 50));
        log.setResourceId(cut(log.getResourceId(), 64));
        log.setSummary(cut(log.getSummary(), 250));
        log.setDetail(cut(log.getDetail(), 8000));
        log.setUsername(cut(log.getUsername(), 50));
        log.setOperatorName(cut(log.getOperatorName(), 50));
        log.setUserRole(cut(log.getUserRole(), 100));
        log.setPath(cut(log.getPath(), 250));
        log.setIp(cut(log.getIp(), 64));
        log.setUserAgent(cut(log.getUserAgent(), 250));
        if (log.getResult() == null || log.getResult().isBlank()) {
            log.setResult("SUCCESS");
        }
        if (log.getCreatedAt() == null) {
            log.setCreatedAt(LocalDateTime.now());
        }
    }

    private void validateDateRange(String startDate, String endDate) {
        try {
            if (startDate != null && !startDate.isBlank()) {
                LocalDate.parse(startDate);
            }
            if (endDate != null && !endDate.isBlank()) {
                LocalDate.parse(endDate);
            }
        } catch (DateTimeParseException e) {
            throw BusinessException.badRequest("日期格式应为 yyyy-MM-dd");
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String cut(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
