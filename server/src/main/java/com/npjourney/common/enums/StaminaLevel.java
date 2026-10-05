package com.npjourney.common.enums;

public enum StaminaLevel implements DbValueEnum {

    LIGHT("가볍게"),
    NORMAL("보통"),
    ACTIVE("적극적");

    private final String dbValue;

    StaminaLevel(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
