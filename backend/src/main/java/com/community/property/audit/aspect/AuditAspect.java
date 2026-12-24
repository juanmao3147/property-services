package com.community.property.audit.aspect;

import com.community.property.audit.annotation.Audit;
import com.community.property.audit.entity.AuditLog;
import com.community.property.audit.service.AuditService;
import com.community.property.common.api.ApiResponse;
import com.community.property.security.LoginUser;
import com.community.property.security.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindingResult;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.HandlerMapping;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 自动审计 Controller 上标注 @Audit 的写操作：记录操作者、路径、IP、请求参数与成功/失败结果。
 * 请求参数中的 password / token / secret 等敏感字段会被脱敏。
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AuditAspect {

    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    @Around("@annotation(audit)")
    public Object around(ProceedingJoinPoint joinPoint, Audit audit) throws Throwable {
        HttpServletRequest request = currentRequest();
        AuditLog.AuditLogBuilder builder = AuditLog.builder()
                .action(audit.action())
                .resourceType(audit.resourceType())
                .result("SUCCESS")
                .createdAt(LocalDateTime.now());
        fillActor(builder, joinPoint.getArgs());
        fillRequest(builder, request);
        String baseSummary = audit.summary() == null || audit.summary().isBlank() ? audit.action() : audit.summary();
        builder.summary(baseSummary);
        try {
            Object result = joinPoint.proceed();
            fillResourceId(builder, request, result);
            builder.detail(buildDetail(joinPoint.getArgs(), null));
            auditService.save(builder.build());
            return result;
        } catch (Throwable ex) {
            try {
                builder.result("FAILURE");
                builder.summary(baseSummary + "（失败）");
                builder.detail(buildDetail(joinPoint.getArgs(), ex));
                auditService.save(builder.build());
            } catch (Exception auditError) {
                log.warn("Failed to compose failure audit log", auditError);
            }
            throw ex;
        }
    }

    private void fillActor(AuditLog.AuditLogBuilder builder, Object[] args) {
        LoginUser actor = SecurityUtils.currentUserOrNull();
        if (actor != null) {
            builder.userId(actor.getId())
                    .username(actor.getUsername())
                    .operatorName(actor.getRealName())
                    .userRole(actor.getRoles() == null ? "" : String.join(",", actor.getRoles()));
            return;
        }
        String attemptedUsername = extractUsername(args);
        builder.username(attemptedUsername == null ? "anonymous" : attemptedUsername)
                .operatorName(attemptedUsername == null ? "匿名用户" : attemptedUsername)
                .userRole("ANONYMOUS");
    }

    private void fillRequest(AuditLog.AuditLogBuilder builder, HttpServletRequest request) {
        if (request == null) {
            return;
        }
        builder.method(request.getMethod())
                .path(request.getRequestURI())
                .ip(resolveIp(request))
                .userAgent(truncate(request.getHeader("User-Agent"), 250));
    }

    private String resolveIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private void fillResourceId(AuditLog.AuditLogBuilder builder, HttpServletRequest request, Object result) {
        try {
            if (request != null) {
                Object vars = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
                if (vars instanceof Map<?, ?> map) {
                    for (String key : new String[]{"id", "billId", "repairId", "appealId"}) {
                        Object value = map.get(key);
                        if (value != null) {
                            builder.resourceId(String.valueOf(value));
                            return;
                        }
                    }
                }
            }
            Object data = result instanceof ApiResponse<?> response ? response.getData() : result;
            String id = extractId(data);
            if (id != null) {
                builder.resourceId(id);
            }
        } catch (Exception ignored) {
            // 资源 ID 解析失败不影响业务与审计
        }
    }

    private String extractId(Object data) {
        if (data == null) {
            return null;
        }
        if (data instanceof Map<?, ?> map) {
            Object id = map.get("id");
            return id == null ? null : String.valueOf(id);
        }
        try {
            Method getId = data.getClass().getMethod("getId");
            Object value = getId.invoke(data);
            return value == null ? null : String.valueOf(value);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String extractUsername(Object[] args) {
        if (args == null) {
            return null;
        }
        for (Object arg : args) {
            if (arg == null || arg instanceof Map<?, ?> || arg instanceof ServletRequest) {
                continue;
            }
            try {
                Method getter = arg.getClass().getMethod("getUsername");
                Object value = getter.invoke(arg);
                if (value != null && !String.valueOf(value).isBlank()) {
                    return String.valueOf(value).trim();
                }
            } catch (Exception ignored) {
                // ignore non-login DTOs
            }
        }
        return null;
    }

    private String buildDetail(Object[] args, Throwable error) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            List<Object> payload = new ArrayList<>();
            if (args != null) {
                for (Object arg : args) {
                    if (arg == null || arg instanceof ServletRequest || arg instanceof ServletResponse
                            || arg instanceof BindingResult || arg instanceof MultipartFile) {
                        continue;
                    }
                    payload.add(arg);
                }
            }
            if (payload.size() == 1) {
                JsonNode node = objectMapper.valueToTree(payload.get(0));
                mask(node);
                root.set("request", node);
            } else if (payload.size() > 1) {
                ArrayNode array = objectMapper.createArrayNode();
                for (Object item : payload) {
                    JsonNode node = objectMapper.valueToTree(item);
                    mask(node);
                    array.add(node);
                }
                root.set("request", array);
            }
            if (error != null) {
                root.put("error", error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            }
            String json = objectMapper.writeValueAsString(root);
            return json.length() > 8000 ? json.substring(0, 8000) : json;
        } catch (Exception e) {
            return error == null ? null : truncate("{\"error\":\"" + error.getMessage() + "\"}", 8000);
        }
    }

    private void mask(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            ObjectNode object = (ObjectNode) node;
            Iterator<String> fields = object.fieldNames();
            List<String> names = new ArrayList<>();
            fields.forEachRemaining(names::add);
            for (String name : names) {
                String lower = name.toLowerCase();
                if (lower.contains("password") || lower.contains("secret") || lower.contains("token")) {
                    object.put(name, "***");
                } else {
                    mask(object.get(name));
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                mask(child);
            }
        }
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
