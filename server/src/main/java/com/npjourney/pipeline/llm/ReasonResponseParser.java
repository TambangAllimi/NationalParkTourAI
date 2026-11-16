package com.npjourney.pipeline.llm;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Step E LLM 응답을 검증·정규화한다(환각 2차 방어). 규칙을 정해진 순서로 적용해 처음 걸린 규칙으로 폐기하고,
 * 잘라내기·고쳐 쓰기는 하지 않는다. 예외를 던지지 않는다(잘못된 응답도 {@link DiscardRule#MALFORMED} 폐기).
 */
final class ReasonResponseParser {

    static final int MAX_REASON_CODE_POINTS = 150;
    static final List<String> BLOCKED_WORDS =
            List.of("경치", "경관", "풍경", "역사", "문화", "메뉴", "가격", "요금", "운영시간", "영업시간");

    private static final String REASON_KEY = "reason";
    private static final String SINGLE_SPACE = " ";
    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");
    private static final Pattern DIGIT_RUN = Pattern.compile("[0-9]+");
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private ReasonResponseParser() {
    }

    /** 응답 본문을 검증한다. 숫자 검사는 userPrompt 에 보인 숫자열만 허용한다. */
    static ParsedReason parse(String body, String userPrompt) {
        String raw = readReason(body);
        if (raw == null) {
            return ParsedReason.discarded(DiscardRule.MALFORMED);
        }
        String reason = WHITESPACE_RUN.matcher(raw).replaceAll(SINGLE_SPACE).strip();
        DiscardRule rule = firstViolation(reason, userPrompt);
        return rule == null ? ParsedReason.accepted(reason) : ParsedReason.discarded(rule);
    }

    /** 최상위 객체의 문자열 reason 값. 형식이 맞지 않으면 null. */
    private static String readReason(String body) {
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
        JsonNode reason = root.get(REASON_KEY);
        return reason != null && reason.isString() ? reason.stringValue() : null;
    }

    /** 정규화된 문장에 규칙 3~7 을 순서대로 적용해 처음 걸린 규칙을 돌려준다. 모두 통과하면 null. */
    private static DiscardRule firstViolation(String reason, String userPrompt) {
        if (reason.isEmpty()) {
            return DiscardRule.BLANK;
        }
        if (reason.codePoints().anyMatch(Character::isISOControl)) {
            return DiscardRule.MALFORMED;
        }
        if (reason.codePointCount(0, reason.length()) > MAX_REASON_CODE_POINTS) {
            return DiscardRule.TOO_LONG;
        }
        if (!digitRuns(userPrompt).containsAll(digitRuns(reason))) {
            return DiscardRule.UNKNOWN_NUMBER;
        }
        if (BLOCKED_WORDS.stream().anyMatch(reason::contains)) {
            return DiscardRule.BLOCKED_WORD;
        }
        return null;
    }

    private static Set<String> digitRuns(String text) {
        return DIGIT_RUN.matcher(text).results().map(match -> match.group()).collect(Collectors.toSet());
    }

    /** 폐기 사유. */
    enum DiscardRule {
        MALFORMED, BLANK, TOO_LONG, UNKNOWN_NUMBER, BLOCKED_WORD
    }

    /** 검증 결과. 채택이면 정규화된 reason 만, 폐기면 discardRule 만 있다. */
    record ParsedReason(String reason, DiscardRule discardRule) {

        ParsedReason {
            if ((reason == null) == (discardRule == null)) {
                throw new IllegalArgumentException("reason 과 discardRule 중 정확히 하나만 있어야 합니다.");
            }
        }

        static ParsedReason accepted(String reason) {
            return new ParsedReason(Objects.requireNonNull(reason, "reason"), null);
        }

        static ParsedReason discarded(DiscardRule discardRule) {
            return new ParsedReason(null, Objects.requireNonNull(discardRule, "discardRule"));
        }

        boolean accepted() {
            return discardRule == null;
        }
    }
}
