package com.npjourney.common.enums;

public enum DataSource implements DbValueEnum {

    PLAN_A_OFFICIAL("PLAN_A_공단"),
    PLAN_B_PUBLIC("PLAN_B_공공"),
    PLAN_B_TEAM("PLAN_B_팀조사");

    private final String dbValue;

    DataSource(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }

    /** F05 정렬 기준: 값이 작을수록 우선한다. */
    public int priority() {
        return ordinal();
    }
}
