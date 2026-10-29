package com.npjourney.record.service;

import com.npjourney.journey.entity.Journey;
import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.entity.Photo;
import java.util.List;

/**
 * Step F 근거 수집. Journey 항목 중 완료했거나 매칭 사진이 있는 곳만 일정 순서로 담고, 사진 메모·여행 메모·일기를
 * strip 해 넣는다(공백뿐이면 null·제외). DB 를 직접 읽지 않는다 — 호출자가 트랜잭션 안에서 읽은 엔티티를 넘긴다.
 */
final class VisitLogAssembler {

    private VisitLogAssembler() {
    }

    static VisitLogDto assemble(Journey journey, List<Photo> photos, String diaryContent) {
        throw new UnsupportedOperationException("S4");
    }
}
