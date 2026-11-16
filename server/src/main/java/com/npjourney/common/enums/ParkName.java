package com.npjourney.common.enums;

public enum ParkName implements DbValueEnum {

    NAEJANGSAN("내장산"),
    DEOGYUSAN("덕유산");

    private final String dbValue;

    ParkName(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }

    public RegionName region() {
        return this == NAEJANGSAN ? RegionName.JEONGEUP : RegionName.MUJU;
    }
}
