package com.community.property.appeal.constant;

/**
 * 诉求办理轨迹事件类型，与 docs/API.md 7.2 一致。
 */
public final class AppealEventTypes {

    public static final String SUBMITTED = "SUBMITTED";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String PROCESSING = "PROCESSING";
    public static final String SUPERVISED = "SUPERVISED";
    public static final String REPLIED = "REPLIED";
    public static final String COMPLETED = "COMPLETED";

    private AppealEventTypes() {
    }
}
