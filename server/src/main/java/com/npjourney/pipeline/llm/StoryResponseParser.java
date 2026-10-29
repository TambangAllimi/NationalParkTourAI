package com.npjourney.pipeline.llm;

import java.util.Objects;

/**
 * Step F LLM 응답({"story": "본문"})을 검증·정규화한다(환각 2차 방어). 규칙을 정해진 순서로 적용해 처음 걸린
 * 규칙으로 거절하고, 잘라내기·고쳐 쓰기는 하지 않는다. 예외를 던지지 않는다(잘못된 응답도 {@link RejectRule#MALFORMED}).
 */
final class StoryResponseParser {

    static final int MAX_STORY_CODE_POINTS = 2000;
    static final double MIN_HANGUL_RATIO = 0.8;

    private StoryResponseParser() {
    }

    /** 응답 본문을 Handoff 2.9 규칙 순서대로 검증한다. */
    static ParsedStory parse(String body) {
        throw new UnsupportedOperationException("S4");
    }

    /** 거절 사유. */
    enum RejectRule {
        MALFORMED, BLANK, TOO_LONG, NOT_KOREAN
    }

    /** 검증 결과. 채택이면 정규화된 story 만, 거절이면 rejectRule 만 있다. */
    record ParsedStory(String story, RejectRule rejectRule) {

        ParsedStory {
            if ((story == null) == (rejectRule == null)) {
                throw new IllegalArgumentException("story 와 rejectRule 중 정확히 하나만 있어야 합니다.");
            }
        }

        static ParsedStory accepted(String story) {
            return new ParsedStory(Objects.requireNonNull(story, "story"), null);
        }

        static ParsedStory rejected(RejectRule rejectRule) {
            return new ParsedStory(null, Objects.requireNonNull(rejectRule, "rejectRule"));
        }

        boolean accepted() {
            return rejectRule == null;
        }
    }
}
