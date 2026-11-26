package com.npjourney.common.enums;

public enum JourneyStatus implements DbValueEnum {

    PLANNING("계획중"),
    IN_PROGRESS("진행중"),
    COMPLETED("종료");

    private final String dbValue;

    JourneyStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }

    /** 계획중 → 진행중 → 종료 순서만 허용한다. */
    public boolean canChangeTo(JourneyStatus next) {
        return next != null && next.ordinal() == this.ordinal() + 1;
    }
}
