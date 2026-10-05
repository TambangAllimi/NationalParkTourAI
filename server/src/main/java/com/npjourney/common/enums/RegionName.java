package com.npjourney.common.enums;

public enum RegionName implements DbValueEnum {

    JEONGEUP("정읍"),
    MUJU("무주");

    private final String dbValue;

    RegionName(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
