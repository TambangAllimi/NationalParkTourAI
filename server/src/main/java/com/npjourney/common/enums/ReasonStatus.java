package com.npjourney.common.enums;

public enum ReasonStatus implements DbValueEnum {

    PENDING("PENDING"),
    DONE("DONE"),
    FAILED("FAILED");

    private final String dbValue;

    ReasonStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
