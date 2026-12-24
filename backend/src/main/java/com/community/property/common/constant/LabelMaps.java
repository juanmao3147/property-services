package com.community.property.common.constant;

import java.util.Map;

/**
 * 枚举编码 → 中文标签的统一映射，VO 的 xxxLabel 字段使用这些值。
 */
public final class LabelMaps {

    public static final Map<String, String> REPAIR_STATUS = Map.of(
            "PENDING", "待受理",
            "ASSIGNED", "已派工",
            "PROCESSING", "维修中",
            "PENDING_CONFIRM", "待业主确认",
            "REWORK", "重新处理中",
            "CONFIRMED", "已确认",
            "EVALUATED", "已评价"
    );

    public static final Map<String, String> URGENCY = Map.of(
            "NORMAL", "普通",
            "URGENT", "紧急"
    );

    public static final Map<String, String> APPEAL_TYPE = Map.of(
            "APPEAL", "便民诉求",
            "COMPLAINT", "投诉"
    );

    public static final Map<String, String> APPEAL_STATUS = Map.of(
            "PENDING", "待受理",
            "ACCEPTED", "已受理",
            "PROCESSING", "处理中",
            "REPLIED", "待确认办结",
            "COMPLETED", "已办结"
    );

    public static final Map<String, String> BILL_STATUS = Map.of(
            "UNPAID", "待缴费",
            "PAID", "已缴清",
            "OVERDUE", "已逾期"
    );

    public static final Map<String, String> FEE_TYPE = Map.of(
            "PROPERTY", "物业费",
            "PARKING", "停车费"
    );

    public static final Map<String, String> PAY_METHOD = Map.of(
            "WECHAT", "微信支付",
            "ALIPAY", "支付宝",
            "BANK", "银行卡"
    );

    public static final Map<String, String> ANNOUNCEMENT_CATEGORY = Map.of(
            "NOTICE", "小区公告",
            "RENOVATION", "装修通知"
    );

    public static final Map<String, String> ANNOUNCEMENT_STATUS = Map.of(
            "DRAFT", "草稿",
            "PUBLISHED", "已发布"
    );

    public static final Map<String, String> OCCUPANCY = Map.of(
            "OCCUPIED", "已入住",
            "VACANT", "空置",
            "RENOVATING", "装修中"
    );

    private LabelMaps() {
    }

    public static String label(Map<String, String> map, String code) {
        if (code == null) {
            return "";
        }
        return map.getOrDefault(code, code);
    }
}
