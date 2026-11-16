package com.npjourney.common.enums;

public enum DurationType implements DbValueEnum {

    DAY_TRIP("당일"),
    ONE_NIGHT("1박2일");

    private final String dbValue;

    DurationType(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
