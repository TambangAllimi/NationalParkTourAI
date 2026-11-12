package com.npjourney.record.service;

import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.record.config.PhotoMatchProperties;
import com.npjourney.record.entity.Photo;
import java.util.List;
import java.util.Map;

/**
 * 자동 매칭 규칙(PHO-02). 촬영시간이 항목의 도착~출발(± 여유) 안이고 GPS 가 임계 거리 안이면 매칭한다.
 * 순수 계산이다: 입력을 바꾸지 않고 photoId → 항목 결과만 돌려준다.
 */
public final class PhotoMatcher {

    private final PhotoMatchProperties properties;

    public PhotoMatcher(PhotoMatchProperties properties) {
        this.properties = properties;
    }

    public Map<Long, JourneyItem> match(List<Photo> unmatched, List<JourneyItem> items) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
