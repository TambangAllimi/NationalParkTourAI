package com.npjourney.common.enums;

public enum PoiCategory implements DbValueEnum {

    FOOD("식음"),
    SIGHTSEEING("관광"),
    EXPERIENCE("체험"),
    LODGING("숙박"),
    COMMERCIAL("상권");

    private final String dbValue;

    PoiCategory(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
