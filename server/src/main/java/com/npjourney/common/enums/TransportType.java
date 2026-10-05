package com.npjourney.common.enums;

public enum TransportType implements DbValueEnum {

    PRIVATE_CAR("자차"),
    PUBLIC_TRANSPORT("대중교통");

    private final String dbValue;

    TransportType(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
