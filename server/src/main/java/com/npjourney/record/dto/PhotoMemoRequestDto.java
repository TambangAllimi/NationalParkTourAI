package com.npjourney.record.dto;

import jakarta.validation.constraints.Size;

/** PHO-04 요청. memo 가 null 이거나 키가 없으면 메모를 지운다. */
public record PhotoMemoRequestDto(@Size(max = 255, message = "메모는 255자 이하여야 합니다.") String memo) {
}
