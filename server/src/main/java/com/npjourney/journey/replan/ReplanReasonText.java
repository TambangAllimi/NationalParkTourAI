package com.npjourney.journey.replan;

import com.npjourney.common.enums.ReplanReason;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** 사유 코드별 변경 이유 문장(LLM 미호출)을 한 곳에 모은다. 여러 코드는 선언 순서대로 공백 한 칸으로 잇는다. */
public final class ReplanReasonText {

    private static final String SEPARATOR = " ";
    private static final Map<ReplanReason, String> SENTENCES = sentences();

    private ReplanReasonText() {
    }

    /** 문장이 없는 코드(UNAVAILABLE)는 건너뛴다. 입력 순서·중복과 무관하게 선언 순서로 만든다. */
    public static String of(List<ReplanReason> normalizedCodes) {
        return Arrays.stream(ReplanReason.values())
                .filter(normalizedCodes::contains)
                .map(SENTENCES::get)
                .filter(Objects::nonNull)
                .collect(Collectors.joining(SEPARATOR));
    }

    private static Map<ReplanReason, String> sentences() {
        Map<ReplanReason, String> sentences = new EnumMap<>(ReplanReason.class);
        sentences.put(ReplanReason.REDUCE_WALK, "걷는 거리를 줄이도록 쉬운 코스 위주로 바꿨어요.");
        sentences.put(ReplanReason.ADD_REST, "휴식 시간을 넉넉히 넣었어요.");
        sentences.put(ReplanReason.PREFER_TRANSIT, "대중교통으로 이동하는 기준으로 다시 계산했어요.");
        sentences.put(ReplanReason.DELAY, "현재 시각부터 남은 일정을 다시 짰어요.");
        sentences.put(ReplanReason.WEATHER, "날씨를 고려해 실내 위주로 바꿨어요.");
        return Collections.unmodifiableMap(sentences);
    }
}
