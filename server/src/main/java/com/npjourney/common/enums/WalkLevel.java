package com.npjourney.common.enums;

import java.util.List;

public enum WalkLevel implements DbValueEnum {

    EASY("쉬움"),
    NORMAL("보통"),
    HARD("어려움");

    private final String dbValue;

    WalkLevel(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }

    /** Step B 난이도 필터 값: 보행 선호 이하의 난이도만 허용한다. */
    public List<Difficulty> allowedDifficulties() {
        return switch (this) {
            case EASY -> List.of(Difficulty.EASY);
            case NORMAL -> List.of(Difficulty.EASY, Difficulty.NORMAL);
            case HARD -> List.of(Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD);
        };
    }
}
