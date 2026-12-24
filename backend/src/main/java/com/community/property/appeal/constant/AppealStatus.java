package com.community.property.appeal.constant;

/**
 * 便民诉求/投诉状态机：
 * PENDING -> ACCEPTED -> PROCESSING -> REPLIED -> COMPLETED。
 */
public final class AppealStatus {

    public static final String PENDING = "PENDING";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String PROCESSING = "PROCESSING";
    public static final String REPLIED = "REPLIED";
    public static final String COMPLETED = "COMPLETED";

    private AppealStatus() {
    }
}
