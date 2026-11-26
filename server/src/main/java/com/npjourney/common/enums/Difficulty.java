package com.npjourney.common.enums;

public enum Difficulty implements DbValueEnum {

    EASY("쉬움"),
    NORMAL("보통"),
    HARD("어려움");

    private final String dbValue;

    Difficulty(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
