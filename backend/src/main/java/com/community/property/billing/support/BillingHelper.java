package com.community.property.billing.support;

import com.community.property.billing.constant.BillingConstants;
import com.community.property.common.constant.RoleCodes;
import com.community.property.common.exception.BusinessException;
import com.community.property.security.SecurityUtils;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/**
 * 费用与缴费模块通用校验/格式化工具。
 */
public final class BillingHelper {

    private static final DateTimeFormatter PERIOD_FORMATTER = DateTimeFormatter
            .ofPattern("uuuu-MM")
            .withResolverStyle(ResolverStyle.STRICT);

    private BillingHelper() {
    }

    /**
     * 解析并严格校验 yyyy-MM 账期（例如 2026-12）。
     */
    public static YearMonth parsePeriod(String raw) {
        if (raw == null || raw.isBlank()) {
            throw BusinessException.badRequest("账期不能为空");
        }
        try {
            return YearMonth.parse(raw.trim(), PERIOD_FORMATTER);
        } catch (DateTimeParseException e) {
            throw BusinessException.badRequest("账期格式应为 yyyy-MM");
        }
    }

    /**
     * 过滤条件中的账期：空值返回 null，非法格式 400。
     */
    public static String normalizePeriodFilter(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        parsePeriod(value);
        return value;
    }

    public static String normalizeFeeTypeFilter(String raw) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        if (!BillingConstants.FEE_TYPES.contains(value)) {
            throw BusinessException.badRequest("收费类型只能是 PROPERTY 或 PARKING");
        }
        return value;
    }

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 是否具备物业工作人员/管理员视角（可跨业主查看与登记）。
     */
    public static boolean isStaffOrAdmin() {
        return SecurityUtils.hasRole(RoleCodes.STAFF) || SecurityUtils.hasRole(RoleCodes.ADMIN);
    }
}
