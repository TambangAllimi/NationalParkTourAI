package com.npjourney.common.enums;

public enum PlaceType implements DbValueEnum {

    PARK_COURSE("park_course"),
    LOCAL_POI("local_poi");

    private final String dbValue;

    PlaceType(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
