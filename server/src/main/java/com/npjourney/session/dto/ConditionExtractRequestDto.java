package com.npjourney.session.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * SES-02 요청(D-4 보완 입력). 사용자는 토큰으로 정하므로 userId·themeId 를 받지 않으며 정의되지 않은 필드는 무시된다.
 * quickAnswers 원소(코드) 검증은 서비스가 한다. null 원소를 허용하는 방어적 복사를 쓴다(List.copyOf 는 null 원소에서 NPE).
 */
public record ConditionExtractRequestDto(

        @NotBlank
        String sessionId,

        String userText,

        List<String> quickAnswers) {

    public ConditionExtractRequestDto {
        quickAnswers = quickAnswers == null
                ? List.of()
                : Collections.unmodifiableList(new ArrayList<>(quickAnswers));
    }

    /** userText 는 개인 상황 정보라 길이만 출력한다. */
    @Override
    public String toString() {
        String userTextLength = userText == null ? "null" : "<" + userText.length() + "자>";
        return "ConditionExtractRequestDto[sessionId=" + sessionId
                + ", userText=" + userTextLength
                + ", quickAnswers=" + quickAnswers + "]";
    }
}
