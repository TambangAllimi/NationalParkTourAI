package com.npjourney.journey.service;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.record.entity.EventLog;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/**
 * 편집 이력(journey_edit_log)의 스냅샷 JSON 과 REMOVE 이벤트 로그(event_log) 행을 만든다.
 * 출발지 좌표·메모·추천 이유 본문은 담지 않고 장소 좌표만 담는다. 시각은 응답과 같은 +09:00 문자열이다.
 */
final class JourneyEditRecords {

    static final String ITEM_REMOVED_EVENT_TYPE = "journey_item_removed";

    private static final String REASON_CODE_SEPARATOR = ",";

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private JourneyEditRecords() {
    }

    /**
     * 한 시점의 영향 구간 스냅샷. fromSeqNo = firstChangedIndex + 1 이고 items 는 그 번호부터의 항목이다
     * (변경 없는 앞 구간은 넣지 않고, 변경이 없으면 빈 배열이다).
     */
    static String snapshotOf(JourneyResponseDto journey, int firstChangedIndex) {
        JourneyTimingDto timing = journey.timing();
        List<JourneyItemResponseDto> items = journey.items();
        int from = Math.min(firstChangedIndex, items.size());
        List<Map<String, Object>> affected = new ArrayList<>();
        for (JourneyItemResponseDto item : items.subList(from, items.size())) {
            affected.add(itemOf(item));
        }
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("fromSeqNo", firstChangedIndex + 1);
        snapshot.put("departureTime", textOf(timing.departureTime()));
        snapshot.put("originTravelMin", timing.originTravelMin());
        snapshot.put("returnTravelMin", timing.returnTravelMin());
        snapshot.put("returnArrivalTime", textOf(timing.returnArrivalTime()));
        snapshot.put("items", affected);
        return JSON_MAPPER.writeValueAsString(snapshot);
    }

    /** 사유 코드의 상수 이름을 받은 순서대로 콤마(공백 없음)로 잇는다. 비어 있으면 null 이다(편집은 코드가 없다). */
    static String reasonCodesOf(List<ReplanReason> codes) {
        if (codes.isEmpty()) {
            return null;
        }
        return codes.stream().map(ReplanReason::name).collect(Collectors.joining(REASON_CODE_SEPARATOR));
    }

    /** REMOVE 연산 1건의 event_log 행. payload 는 {journeyId, itemId, placeName} 3키다. */
    static EventLog itemRemoved(String userId, String sessionIdOrNull, UUID journeyId, Long itemId,
            String placeName) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("journeyId", journeyId.toString());
        payload.put("itemId", itemId);
        payload.put("placeName", placeName);
        return EventLog.of(userId, sessionIdOrNull, journeyId, ITEM_REMOVED_EVENT_TYPE,
                JSON_MAPPER.writeValueAsString(payload));
    }

    private static Map<String, Object> itemOf(JourneyItemResponseDto item) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("itemId", item.itemId());
        json.put("seqNo", item.seqNo());
        json.put("placeType", item.placeType().name());
        json.put("placeRefId", item.placeRefId());
        json.put("placeName", item.placeName());
        json.put("category", item.category().name());
        json.put("lat", item.lat());
        json.put("lng", item.lng());
        json.put("arrivalTime", textOf(item.arrivalTime()));
        json.put("departureTime", textOf(item.departureTime()));
        json.put("durationMin", item.durationMin());
        json.put("travelTimeToNextMin", item.travelTimeToNextMin());
        json.put("travelEstimated", item.travelEstimated());
        json.put("completed", item.completed());
        json.put("addedVia", item.addedVia().name());
        return json;
    }

    private static String textOf(OffsetDateTime time) {
        return time == null ? null : ISO_OFFSET.format(time);
    }
}
