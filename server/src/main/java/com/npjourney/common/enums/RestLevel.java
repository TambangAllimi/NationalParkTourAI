package com.npjourney.common.enums;

public enum RestLevel implements DbValueEnum {

    BASIC("보통"),
    OFTEN("자주");

    private final String dbValue;

    RestLevel(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
