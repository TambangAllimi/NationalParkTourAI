package com.npjourney.journey.service;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.dto.JourneyEndpointDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.RouteSegmentDto;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * JRN-01 스텁 고정값(docs/contracts/journey.stub.json). 스텁 데이터는 이 클래스에만 둔다.
 * Spring 의존·상태가 없다. orchestration 슬라이스가 삭제한다.
 * 장소별 체류·이동 시간만 고정하고, 시각·구간·동선은 그 값에서 계산해 시간 정합성을 보장한다.
 */
public final class StubJourneyFactory {

    private static final ZoneOffset KST = ZoneOffset.ofHours(9);
    private static final UUID JOURNEY_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final String TITLE = "내장산 국립공원 당일여행 (예시)";
    private static final LocalDate START_DATE = LocalDate.of(2026, 10, 17);
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.of(2026, 10, 8, 9, 0, 0, 0, KST);

    private static final JourneyEndpointDto ORIGIN =
            new JourneyEndpointDto("전주시 덕진구", new GeoPointDto(35.847, 127.13));
    private static final OffsetDateTime DEPARTURE_TIME = OffsetDateTime.of(2026, 10, 17, 8, 0, 0, 0, KST);
    private static final int ORIGIN_TRAVEL_MIN = 70;
    private static final boolean ORIGIN_TRAVEL_ESTIMATED = false;
    private static final int RETURN_TRAVEL_MIN = 60;
    private static final boolean RETURN_TRAVEL_ESTIMATED = false;
    private static final int ORIGIN_SEQ_NO = 0;

    private static final List<StubStop> STOPS = List.of(
            new StubStop(PlaceType.PARK_COURSE, 990001L, "일주문~내장사 단풍길", PlaceCategory.TRAIL,
                    35.4905, 126.8893, 120, 5, true,
                    "단풍 터널을 따라 걷는 완만한 길이라 첫 일정으로 부담이 적어요. (예시 문구)",
                    DataSource.PLAN_A_OFFICIAL, "https://www.knps.or.kr"),
            new StubStop(PlaceType.LOCAL_POI, 990002L, "우화정", PlaceCategory.SIGHTSEEING,
                    35.4866, 126.8935, 30, 25, false,
                    "연못에 비친 정자와 단풍을 함께 담을 수 있는 사진 명소예요. (예시 문구)",
                    DataSource.PLAN_B_PUBLIC, null),
            new StubStop(PlaceType.LOCAL_POI, 990003L, "정읍 쌍화차거리", PlaceCategory.FOOD,
                    35.5704, 126.856, 60, null, false,
                    "돌아가는 길에 따뜻한 쌍화차로 쉬어 가기 좋아요. (예시 문구)",
                    DataSource.PLAN_B_TEAM, null));

    private StubJourneyFactory() {
    }

    public static JourneyResponseDto naejangsanDayTrip() {
        List<JourneyItemResponseDto> items = buildItems();
        JourneyTimingDto timing = buildTiming(items.get(items.size() - 1).departureTime());
        List<RouteSegmentDto> segments = buildSegments(items);
        boolean routeEstimated = segments.stream().anyMatch(RouteSegmentDto::estimated) || RETURN_TRAVEL_ESTIMATED;
        return new JourneyResponseDto(JOURNEY_ID, TITLE, ParkName.NAEJANGSAN, JourneyStatus.PLANNING,
                DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, START_DATE, items, ORIGIN, timing, segments,
                routeEstimated, ReasonStatus.DONE, null, buildMapRoute(items), CREATED_AT, CREATED_AT);
    }

    /** 출발 시각부터 체류·이동 시간을 차례로 더해 도착·출발 시각을 정한다. itemId 는 seqNo 와 같다. */
    private static List<JourneyItemResponseDto> buildItems() {
        List<JourneyItemResponseDto> items = new ArrayList<>();
        OffsetDateTime arrival = DEPARTURE_TIME.plusMinutes(ORIGIN_TRAVEL_MIN);
        for (int index = 0; index < STOPS.size(); index++) {
            StubStop stop = STOPS.get(index);
            int seqNo = index + 1;
            OffsetDateTime departure = arrival.plusMinutes(stop.durationMin());
            items.add(stop.toItem((long) seqNo, seqNo, arrival, departure));
            if (stop.travelTimeToNextMin() != null) {
                arrival = departure.plusMinutes(stop.travelTimeToNextMin());
            }
        }
        return List.copyOf(items);
    }

    private static JourneyTimingDto buildTiming(OffsetDateTime lastDeparture) {
        return new JourneyTimingDto(DEPARTURE_TIME, ORIGIN_TRAVEL_MIN, ORIGIN_TRAVEL_ESTIMATED,
                RETURN_TRAVEL_MIN, RETURN_TRAVEL_ESTIMATED, lastDeparture.plusMinutes(RETURN_TRAVEL_MIN));
    }

    /** 출발지→1번 구간과 장소 간 구간. 귀가 구간은 timing 으로만 표현한다. */
    private static List<RouteSegmentDto> buildSegments(List<JourneyItemResponseDto> items) {
        List<RouteSegmentDto> segments = new ArrayList<>();
        segments.add(new RouteSegmentDto(ORIGIN_SEQ_NO, items.get(0).seqNo(), ORIGIN_TRAVEL_MIN,
                ORIGIN_TRAVEL_ESTIMATED));
        for (int index = 0; index + 1 < items.size(); index++) {
            JourneyItemResponseDto from = items.get(index);
            segments.add(new RouteSegmentDto(from.seqNo(), items.get(index + 1).seqNo(),
                    from.travelTimeToNextMin(), from.travelEstimated()));
        }
        return List.copyOf(segments);
    }

    private static List<GeoPointDto> buildMapRoute(List<JourneyItemResponseDto> items) {
        List<GeoPointDto> route = new ArrayList<>();
        route.add(ORIGIN.point());
        items.forEach(item -> route.add(new GeoPointDto(item.lat(), item.lng())));
        return List.copyOf(route);
    }

    /** 스텁 장소 한 곳의 고정 데이터. travelTimeToNextMin 은 마지막 장소에서 null 이다. */
    private record StubStop(
            PlaceType placeType,
            Long placeRefId,
            String placeName,
            PlaceCategory category,
            double lat,
            double lng,
            int durationMin,
            Integer travelTimeToNextMin,
            boolean travelEstimated,
            String recommendReason,
            DataSource source,
            String sourceUrl) {

        JourneyItemResponseDto toItem(Long itemId, int seqNo, OffsetDateTime arrival, OffsetDateTime departure) {
            return new JourneyItemResponseDto(itemId, seqNo, placeType, placeRefId, placeName, category, lat, lng,
                    arrival, departure, durationMin, travelTimeToNextMin, travelEstimated, false,
                    recommendReason, source, sourceUrl, AddedVia.INITIAL);
        }
    }
}
