package com.npjourney.common.enums;

public enum PlaceCategory implements DbValueEnum {

    TRAIL("탐방"),
    FOOD("식음"),
    SIGHTSEEING("관광"),
    EXPERIENCE("체험"),
    LODGING("숙박"),
    COMMERCIAL("상권");

    private final String dbValue;

    PlaceCategory(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }

    public static PlaceCategory from(PoiCategory category) {
        return switch (category) {
            case FOOD -> FOOD;
            case SIGHTSEEING -> SIGHTSEEING;
            case EXPERIENCE -> EXPERIENCE;
            case LODGING -> LODGING;
            case COMMERCIAL -> COMMERCIAL;
        };
    }
}
