package com.npjourney.pipeline.llm;

import java.util.Objects;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Step F LLM 응답({"story": "본문"})을 검증·정규화한다(환각 2차 방어). 규칙을 정해진 순서로 적용해 처음 걸린
 * 규칙으로 거절하고, 잘라내기·고쳐 쓰기는 하지 않는다. 예외를 던지지 않는다(잘못된 응답도 {@link RejectRule#MALFORMED}).
 */
final class StoryResponseParser {

    static final int MAX_STORY_CODE_POINTS = 2000;
    static final double MIN_HANGUL_RATIO = 0.8;

    private static final String STORY_KEY = "story";
    private static final char NEWLINE = '\n';
    private static final char HANGUL_SYLLABLE_FIRST = '가';
    private static final char HANGUL_SYLLABLE_LAST = '힣';
    private static final Pattern CARRIAGE_RETURN = Pattern.compile("\\r\\n?");
    private static final Pattern TRAILING_BLANKS = Pattern.compile("[ \\t]+\\n");
    private static final Pattern EXTRA_NEWLINES = Pattern.compile("\\n{3,}");
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private StoryResponseParser() {
    }

    /** 응답 본문을 Handoff 2.9 규칙 순서대로 검증한다. */
    static ParsedStory parse(String body) {
        String raw = readStory(body);
        if (raw == null) {
            return ParsedStory.rejected(RejectRule.MALFORMED);
        }
        String story = normalize(raw);
        RejectRule rule = firstViolation(story);
        return rule == null ? ParsedStory.accepted(story) : ParsedStory.rejected(rule);
    }

    /** 최상위 객체의 문자열 story 값. 형식이 맞지 않으면 null(여분 키는 무시). */
    private static String readStory(String body) {
        if (body == null) {
            return null;
        }
        JsonNode root;
        try {
            root = JSON_MAPPER.readTree(body);
        } catch (JacksonException e) {
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        JsonNode story = root.get(STORY_KEY);
        return story != null && story.isString() ? story.stringValue() : null;
    }

    /** 줄바꿈을 \n 으로 통일하고, 줄 끝 공백·탭을 지우고, 3개 이상 연속 줄바꿈을 빈 줄 하나로 줄인 뒤 strip. */
    private static String normalize(String raw) {
        String unified = CARRIAGE_RETURN.matcher(raw).replaceAll("\n");
        String trimmedLines = TRAILING_BLANKS.matcher(unified).replaceAll("\n");
        return EXTRA_NEWLINES.matcher(trimmedLines).replaceAll("\n\n").strip();
    }

    /** 정규화된 본문에 규칙 3~6 을 순서대로 적용해 처음 걸린 규칙을 돌려준다. 모두 통과하면 null. */
    private static RejectRule firstViolation(String story) {
        if (story.isEmpty()) {
            return RejectRule.BLANK;
        }
        if (story.codePoints().anyMatch(c -> c != NEWLINE && Character.isISOControl(c))) {
            return RejectRule.MALFORMED;
        }
        if (story.codePointCount(0, story.length()) > MAX_STORY_CODE_POINTS) {
            return RejectRule.TOO_LONG;
        }
        return isMostlyKorean(story) ? null : RejectRule.NOT_KOREAN;
    }

    /** 글자(Character.isLetter) 중 한글 음절 비율이 MIN_HANGUL_RATIO 이상. 글자가 없으면 false. 숫자·문장부호는 세지 않는다. */
    private static boolean isMostlyKorean(String story) {
        long letters = story.codePoints().filter(Character::isLetter).count();
        if (letters == 0) {
            return false;
        }
        long hangul = story.codePoints().filter(c -> c >= HANGUL_SYLLABLE_FIRST && c <= HANGUL_SYLLABLE_LAST).count();
        return (double) hangul / letters >= MIN_HANGUL_RATIO;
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
