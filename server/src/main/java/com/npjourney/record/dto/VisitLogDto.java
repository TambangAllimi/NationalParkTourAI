package com.npjourney.record.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Step F 입력(근거 데이터). 방문한 장소(일정 순서), 여행 메모, 일기, 여행 날짜. 메모·일기는 strip 된 값이고 공백뿐이면
 * null 이다. 여행 날짜는 Journey 시작일이며 없으면 null 이다.
 * 트랜잭션 안에서 조립되어 트랜잭션 밖 LLM 호출로 넘어가는 불변 값이다.
 */
public record VisitLogDto(List<VisitLogItemDto> items, String tripMemo, String diary, LocalDate travelDate) {

    public VisitLogDto {
        items = List.copyOf(items);
    }

    /** 여행 날짜를 모르는 기록. */
    public VisitLogDto(List<VisitLogItemDto> items, String tripMemo, String diary) {
        this(items, tripMemo, diary, null);
    }

    /** 방문 장소·여행 메모·일기가 모두 없으면 근거 없음(날짜만으로는 근거가 아니다). */
    public boolean isEmpty() {
        return items.isEmpty() && tripMemo == null && diary == null;
    }
}
