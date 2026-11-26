package com.npjourney.common.enums;

public enum EditType implements DbValueEnum {

    MANUAL_EDIT("manual_edit"),
    REPLAN("replan"),
    LOCAL_ADD("local_add");

    private final String dbValue;

    EditType(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
