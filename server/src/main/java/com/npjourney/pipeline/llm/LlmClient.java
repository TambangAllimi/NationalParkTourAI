package com.npjourney.pipeline.llm;

/**
 * LLM 1회 호출(pipeline/llm 내부 계약, 공용 포트 아님).
 * 반환값은 비어 있지 않은 응답 본문이다. 호출 실패·타임아웃·빈 응답은
 * {@code BusinessException(ErrorCode.LLM_CALL_FAILED)} 로 던진다.
 */
public interface LlmClient {

    String complete(LlmStep step, String systemPrompt, String userPrompt);
}
