package com.community.property.repair.constant;

import java.util.Set;

/**
 * 报修工单状态、事件类型等常量（与 docs/API.md 第 6 节保持一致）。
 */
public final class RepairConstants {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ASSIGNED = "ASSIGNED";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_PENDING_CONFIRM = "PENDING_CONFIRM";
    public static final String STATUS_REWORK = "REWORK";
    public static final String STATUS_CONFIRMED = "CONFIRMED";
    public static final String STATUS_EVALUATED = "EVALUATED";

    /** 仍处于闭环处理中、可能超时的状态。 */
    public static final Set<String> ACTIVE_STATUSES = Set.of(
            STATUS_PENDING, STATUS_ASSIGNED, STATUS_PROCESSING, STATUS_REWORK);

    /** 使用 process_deadline 判定的处理中状态。 */
    public static final Set<String> PROCESS_STATUSES = Set.of(
            STATUS_ASSIGNED, STATUS_PROCESSING, STATUS_REWORK);

    public static final String URGENCY_NORMAL = "NORMAL";
    public static final String URGENCY_URGENT = "URGENT";
    public static final Set<String> URGENCY_VALUES = Set.of(URGENCY_NORMAL, URGENCY_URGENT);

    public static final String EVENT_SUBMITTED = "SUBMITTED";
    public static final String EVENT_ACCEPTED = "ACCEPTED";
    public static final String EVENT_STARTED = "STARTED";
    public static final String EVENT_COMPLETED = "COMPLETED";
    public static final String EVENT_CONFIRMED = "CONFIRMED";
    public static final String EVENT_EVALUATED = "EVALUATED";
    public static final String EVENT_REJECTED = "REJECTED";
    public static final String EVENT_REMINDER = "REMINDER";
    public static final String EVENT_ESCALATED = "ESCALATED";

    public static final String RESOURCE_TYPE = "报修工单";
    public static final String BIZ_TYPE = "REPAIR";
    public static final String DETAIL_LINK_PREFIX = "/pages/repairs/detail?id=";

    public static final String SYSTEM_OPERATOR_NAME = "系统";
    public static final String SYSTEM_OPERATOR_ROLE = "SYSTEM";

    private RepairConstants() {
    }
}
