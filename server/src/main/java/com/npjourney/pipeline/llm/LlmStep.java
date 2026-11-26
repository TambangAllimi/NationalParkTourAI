package com.npjourney.pipeline.llm;

/**
 * LLM 호출 단계. {@code eventValue} 는 event_log(llm_call).payload.step 값이고,
 * {@code maxOutputTokens} 는 Ollama num_predict 상한이다(JSON 모드가 공백을 길게 출력해도 지연을 묶는다).
 */
public enum LlmStep {

    CONDITION_EXTRACTION("A", 256),
    REPLAN_INTERPRETATION("A-replan", 64),
    REASON_GENERATION("E", 128),
    STORY_GENERATION("F", 1024);

    private final String eventValue;
    private final int maxOutputTokens;

    LlmStep(String eventValue, int maxOutputTokens) {
        this.eventValue = eventValue;
        this.maxOutputTokens = maxOutputTokens;
    }

    public String eventValue() {
        return eventValue;
    }

    public int maxOutputTokens() {
        return maxOutputTokens;
    }
}
