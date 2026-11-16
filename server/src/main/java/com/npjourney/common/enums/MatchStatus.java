package com.npjourney.common.enums;

public enum MatchStatus implements DbValueEnum {

    AUTO("auto"),
    MANUAL("manual"),
    UNMATCHED("unmatched");

    private final String dbValue;

    MatchStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }
}
