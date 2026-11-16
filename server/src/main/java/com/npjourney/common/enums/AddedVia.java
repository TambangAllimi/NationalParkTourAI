package com.npjourney.common.enums;

public enum AddedVia implements DbValueEnum {

    INITIAL("initial"),
    LOCAL_ADD("local_add"),
    EDIT("edit"),
    REPLAN("replan");

    private final String dbValue;

    AddedVia(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
