package com.npjourney.pipeline.llm;

import com.npjourney.common.enums.DbValueEnum;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * LLM JSON 응답을 허용값만 남기도록 검증·정규화한다. 본문이 JSON 객체가 아니면
 * {@code BusinessException(ErrorCode.LLM_CALL_FAILED)}, 필드 단위 이상은 해당 필드만 null 이다.
 */
@Slf4j
final class ExtractionResponseParser {

    static final int MAX_TOKEN_LENGTH = 20;
    static final int MAX_TOKENS = 3;
    static final String TOKEN_SEPARATOR = ",";

    private static final String NULL_LITERAL = "null";
    private static final String REASONS_KEY = "reasons";
    private static final Pattern TOKEN_SPLITTER = Pattern.compile(Pattern.quote(TOKEN_SEPARATOR));
    private static final Pattern CONTROL_CHARACTER = Pattern.compile("\\p{Cntrl}");
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private ExtractionResponseParser() {
    }

    /** 요청 필드만 읽는다. 요청 밖 필드는 항상 null. */
    static ExtractedConditionDto parseCondition(String body, Set<ConditionField> requested) {
        RequestedFields fields = new RequestedFields(readObject(body, LlmStep.CONDITION_EXTRACTION), requested);
        return new ExtractedConditionDto(
                enumValue(fields.text(ConditionField.REGION), ParkName.class),
                companion(fields.text(ConditionField.COMPANION)),
                enumValue(fields.text(ConditionField.DURATION_TYPE), DurationType.class),
                enumValue(fields.text(ConditionField.TRANSPORT), TransportType.class),
                enumValue(fields.text(ConditionField.MAX_WALK_LEVEL), WalkLevel.class),
                freeTokens(fields.node(ConditionField.FOOD_PREF)),
                freeTokens(fields.node(ConditionField.TRAVEL_STYLE)),
                enumValue(fields.text(ConditionField.REST_LEVEL), RestLevel.class));
    }

    /** ReplanReason 상수 이름과 정확히 일치하는 원소만, 중복 없이 선언 순서로 담은 불변 목록. */
    static List<ReplanReason> parseReplan(String body) {
        JsonNode reasons = readObject(body, LlmStep.REPLAN_INTERPRETATION).get(REASONS_KEY);
        if (reasons == null || !reasons.isArray()) {
            return List.of();
        }
        EnumSet<ReplanReason> found = EnumSet.noneOf(ReplanReason.class);
        for (JsonNode element : reasons) {
            if (element.isString()) {
                String name = element.stringValue().strip();
                Arrays.stream(ReplanReason.values()).filter(reason -> reason.name().equals(name))
                        .forEach(found::add);
            }
        }
        return List.copyOf(found);
    }

    private static JsonNode readObject(String body, LlmStep step) {
        JsonNode root;
        try {
            root = JSON_MAPPER.readTree(body);
        } catch (JacksonException e) {
            throw malformed(step);
        }
        if (root == null || !root.isObject()) {
            throw malformed(step);
        }
        return root;
    }

    /** 본문·예외 메시지는 로그에 남기지 않는다(사용자 텍스트가 섞일 수 있음). */
    private static BusinessException malformed(LlmStep step) {
        log.warn("llm.response.malformed step={}", step.eventValue());
        return new BusinessException(ErrorCode.LLM_CALL_FAILED);
    }

    private static <E extends Enum<E> & DbValueEnum> E enumValue(String text, Class<E> enumType) {
        if (text == null) {
            return null;
        }
        return Arrays.stream(enumType.getEnumConstants()).filter(constant -> constant.dbValue().equals(text))
                .findFirst().orElse(null);
    }

    private static String companion(String text) {
        return text != null && ExtractionPrompts.COMPANION_VOCABULARY.contains(text) ? text : null;
    }

    /** 문자열은 쉼표로 나누고 배열은 문자열 원소만 취해, 허용 토큰을 중복 없이 앞 MAX_TOKENS 개만 잇는다. */
    private static String freeTokens(JsonNode node) {
        List<String> tokens = rawTokens(node).stream().map(String::strip)
                .filter(ExtractionResponseParser::isAcceptableToken).distinct().limit(MAX_TOKENS).toList();
        return tokens.isEmpty() ? null : String.join(TOKEN_SEPARATOR, tokens);
    }

    private static List<String> rawTokens(JsonNode node) {
        if (node == null) {
            return List.of();
        }
        if (node.isString()) {
            return List.of(TOKEN_SPLITTER.split(node.stringValue()));
        }
        List<String> tokens = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode element : node) {
                if (element.isString()) {
                    tokens.add(element.stringValue());
                }
            }
        }
        return tokens;
    }

    private static boolean isAcceptableToken(String token) {
        return !token.isEmpty()
                && !NULL_LITERAL.equalsIgnoreCase(token)
                && token.codePointCount(0, token.length()) <= MAX_TOKEN_LENGTH
                && !CONTROL_CHARACTER.matcher(token).find();
    }

    /** 요청 필드만 노출하는 응답 객체 보기. 요청 밖 필드는 읽지 않는다. */
    private record RequestedFields(JsonNode root, Set<ConditionField> requested) {

        JsonNode node(ConditionField field) {
            return requested.contains(field) ? root.get(field.jsonKey()) : null;
        }

        /** 문자열 값을 strip 해 돌려준다. 빈 값·"null"(대소문자 무시)·비문자열·요청 밖이면 null. */
        String text(ConditionField field) {
            JsonNode node = node(field);
            if (node == null || !node.isString()) {
                return null;
            }
            String text = node.stringValue().strip();
            return text.isEmpty() || NULL_LITERAL.equalsIgnoreCase(text) ? null : text;
        }
    }
}
