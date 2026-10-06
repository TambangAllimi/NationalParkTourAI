package com.npjourney.pipeline.dto;

/** Step E 결과: 슬롯(seqNo)별 추천 이유. reason 은 필수. */
public record ReasonResultDto(int seqNo, String reason) {
}
