package com.community.property.billing.constant;

import java.time.ZoneId;
import java.util.Set;

/**
 * 费用与缴费（billing）模块共享常量。
 */
public final class BillingConstants {

    public static final String FEE_TYPE_PROPERTY = "PROPERTY";
    public static final String FEE_TYPE_PARKING = "PARKING";
    public static final Set<String> FEE_TYPES = Set.of(FEE_TYPE_PROPERTY, FEE_TYPE_PARKING);

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_INACTIVE = "INACTIVE";
    public static final Set<String> STANDARD_STATUSES = Set.of(STATUS_ACTIVE, STATUS_INACTIVE);

    public static final String BILL_UNPAID = "UNPAID";
    public static final String BILL_PAID = "PAID";
    public static final String BILL_OVERDUE = "OVERDUE";
    public static final Set<String> BILL_STATUSES = Set.of(BILL_UNPAID, BILL_PAID, BILL_OVERDUE);

    public static final Set<String> PAY_METHODS = Set.of("WECHAT", "ALIPAY", "BANK");
    public static final String PAYMENT_SUCCESS = "SUCCESS";

    public static final ZoneId BILLING_ZONE = ZoneId.of("Asia/Shanghai");

    public static final String BILL_LIST_LINK = "/pages/bills/list";
    public static final String BILL_DETAIL_LINK_PREFIX = "/pages/bills/detail?id=";

    public static final String TITLE_BILL_GENERATED = "新的费用账单已生成";
    public static final String TITLE_BILL_OVERDUE = "费用逾期提醒";
    public static final String TITLE_PAYMENT_SUCCESS = "缴费成功";

    private BillingConstants() {
    }
}
