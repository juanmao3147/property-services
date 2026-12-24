package com.community.property.common.constant;

import java.util.List;

public final class RoleCodes {

    public static final String ADMIN = "ADMIN";
    public static final String STAFF = "STAFF";
    public static final String OWNER = "OWNER";

    public static final List<String> ALL = List.of(ADMIN, STAFF, OWNER);
    public static final List<String> STAFF_AND_ADMIN = List.of(STAFF, ADMIN);

    private RoleCodes() {
    }
}
