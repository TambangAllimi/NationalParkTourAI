package com.npjourney.record.service;

import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.dto.VisitLogItemDto;
import com.npjourney.record.entity.Photo;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Step F 근거 수집. Journey 항목 중 완료했거나 매칭 사진이 있는 곳만 일정 순서로 담고, 사진 메모·여행 메모·일기를
 * strip 해 넣는다(공백뿐이면 null·제외). DB 를 직접 읽지 않는다 — 호출자가 트랜잭션 안에서 읽은 엔티티를 넘긴다.
 */
final class VisitLogAssembler {

    /** 같은 항목 사진의 순서: 촬영 시각 오름차순(null 뒤), 같으면 photoId 오름차순. */
    private static final Comparator<Photo> PHOTO_ORDER = Comparator
            .comparing(Photo::getTakenAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Photo::getPhotoId, Comparator.nullsLast(Comparator.naturalOrder()));

    private VisitLogAssembler() {
    }

    static VisitLogDto assemble(Journey journey, List<Photo> photos, String diaryContent) {
        Map<Long, List<Photo>> photosByItemId = matchedPhotosByItemId(photos);
        List<VisitLogItemDto> items = new ArrayList<>();
        for (JourneyItem item : journey.getItems()) {
            List<Photo> itemPhotos = photosByItemId.getOrDefault(item.getItemId(), List.of());
            if (item.isCompleted() || !itemPhotos.isEmpty()) {
                items.add(toVisitLogItem(item, itemPhotos));
            }
        }
        return new VisitLogDto(items, stripToNull(journey.getMemo()), stripToNull(diaryContent), journey.getStartDate());
    }

    /** UNMATCHED·항목 없는 사진은 버리고(방어적 재필터) 항목별로 묶는다. 각 묶음은 PHOTO_ORDER 순서다. */
    private static Map<Long, List<Photo>> matchedPhotosByItemId(List<Photo> photos) {
        return photos.stream()
                .filter(photo -> photo.getMatchStatus() != MatchStatus.UNMATCHED && photo.getJourneyItem() != null)
                .sorted(PHOTO_ORDER)
                .collect(Collectors.groupingBy(photo -> photo.getJourneyItem().getItemId()));
    }

    /** visitedAt = 가장 이른 촬영 시각(정렬상 첫 non-null), 없으면 계획 도착 시각. */
    private static VisitLogItemDto toVisitLogItem(JourneyItem item, List<Photo> sortedPhotos) {
        OffsetDateTime earliestTakenAt = sortedPhotos.stream()
                .map(Photo::getTakenAt)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        List<String> memos = sortedPhotos.stream()
                .map(photo -> stripToNull(photo.getMemo()))
                .filter(Objects::nonNull)
                .toList();
        OffsetDateTime visitedAt = earliestTakenAt != null ? earliestTakenAt : item.getArrivalTime();
        return new VisitLogItemDto(visitedAt, item.getPlaceName(), sortedPhotos.size(), memos,
                item.getCategory() == PlaceCategory.FOOD);
    }

    private static String stripToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
