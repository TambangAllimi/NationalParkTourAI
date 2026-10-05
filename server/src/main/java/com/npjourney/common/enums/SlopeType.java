package com.npjourney.common.enums;

public enum SlopeType implements DbValueEnum {

    FLAT("평지"),
    GENTLE("완경사"),
    STEEP("급경사");

    private final String dbValue;

    SlopeType(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
