package com.npjourney.journey.service;

import com.npjourney.journey.dto.JourneyResponseDto;

/**
 * JRN-01 스텁 고정값(docs/contracts/journey.stub.json). 스텁 데이터는 이 클래스에만 둔다.
 * Spring 의존·상태가 없다. orchestration 슬라이스가 삭제한다.
 */
public final class StubJourneyFactory {

    private StubJourneyFactory() {
    }

    public static JourneyResponseDto naejangsanDayTrip() {
        throw new UnsupportedOperationException("S4");
    }
}
