package com.npjourney.journey.dto;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * JRN-01 등 Journey 응답(17필드). origin·timing 은 null 허용, 목록은 null 금지(빈 목록 허용).
 * routeEstimated 는 근사치 구간이 하나라도 있으면 true 다.
 */
public record JourneyResponseDto(
        UUID journeyId,
        String title,
        ParkName region,
        JourneyStatus status,
        DurationType durationType,
        TransportType transport,
        LocalDate startDate,
        List<JourneyItemResponseDto> items,
        JourneyEndpointDto origin,
        JourneyTimingDto timing,
        List<RouteSegmentDto> segments,
        boolean routeEstimated,
        ReasonStatus reasonStatus,
        String memo,
        List<GeoPointDto> mapRoute,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    private static final int ORIGIN_SEQ_NO = 0;

    public JourneyResponseDto {
        items = List.copyOf(items);
        segments = List.copyOf(segments);
        mapRoute = List.copyOf(mapRoute);
    }

    /** 엔티티를 응답 DTO 로 변환한다(트랜잭션 안에서 호출, LAZY 연관은 읽지 않는다). */
    public static JourneyResponseDto from(Journey journey) {
        List<JourneyItem> sorted = journey.getItems().stream()
                .sorted(Comparator.comparingInt(JourneyItem::getSeqNo))
                .toList();
        JourneyEndpointDto origin = endpointOf(journey);
        return new JourneyResponseDto(
                journey.getJourneyId(),
                journey.getTitle(),
                journey.getRegion(),
                journey.getStatus(),
                journey.getDurationType(),
                journey.getTransport(),
                journey.getStartDate(),
                sorted.stream().map(JourneyItemResponseDto::from).toList(),
                origin,
                timingOf(journey, sorted),
                segmentsOf(journey, sorted),
                isRouteEstimated(journey, sorted),
                journey.getReasonStatus(),
                journey.getMemo(),
                mapRouteOf(origin, sorted),
                ResponseTimes.toSeoul(journey.getCreatedAt()),
                ResponseTimes.toSeoul(journey.getUpdatedAt()));
    }

    private static JourneyEndpointDto endpointOf(Journey journey) {
        GeoPoint origin = journey.getOrigin();
        if (origin == null || origin.getLat() == null || origin.getLng() == null) {
            return null;
        }
        return new JourneyEndpointDto(journey.getOriginName(), new GeoPointDto(origin.getLat(), origin.getLng()));
    }

    private static JourneyTimingDto timingOf(Journey journey, List<JourneyItem> sorted) {
        if (journey.getDepartureTime() == null) {
            return null;
        }
        return new JourneyTimingDto(ResponseTimes.toSeoul(journey.getDepartureTime()), journey.getOriginTravelMin(),
                journey.isOriginTravelEstimated(), journey.getReturnTravelMin(), journey.isReturnTravelEstimated(),
                returnArrivalOf(journey, sorted));
    }

    private static OffsetDateTime returnArrivalOf(Journey journey, List<JourneyItem> sorted) {
        if (sorted.isEmpty() || journey.getReturnTravelMin() == null) {
            return null;
        }
        OffsetDateTime lastDeparture = sorted.get(sorted.size() - 1).getDepartureTime();
        return lastDeparture == null ? null
                : ResponseTimes.toSeoul(lastDeparture.plusMinutes(journey.getReturnTravelMin()));
    }

    /** 항목마다 1개: 첫 항목은 출발지(0)에서, 이후 항목은 직전 항목에서 오는 구간. 귀가 구간은 넣지 않는다. */
    private static List<RouteSegmentDto> segmentsOf(Journey journey, List<JourneyItem> sorted) {
        List<RouteSegmentDto> segments = new ArrayList<>(sorted.size());
        for (int index = 0; index < sorted.size(); index++) {
            JourneyItem current = sorted.get(index);
            if (index == 0) {
                segments.add(new RouteSegmentDto(ORIGIN_SEQ_NO, current.getSeqNo(), journey.getOriginTravelMin(),
                        journey.isOriginTravelEstimated()));
                continue;
            }
            JourneyItem previous = sorted.get(index - 1);
            segments.add(new RouteSegmentDto(previous.getSeqNo(), current.getSeqNo(),
                    previous.getTravelTimeToNextMin(), previous.isTravelEstimated()));
        }
        return segments;
    }

    private static boolean isRouteEstimated(Journey journey, List<JourneyItem> sorted) {
        return journey.isOriginTravelEstimated() || journey.isReturnTravelEstimated()
                || sorted.stream().anyMatch(JourneyItem::isTravelEstimated);
    }

    private static List<GeoPointDto> mapRouteOf(JourneyEndpointDto origin, List<JourneyItem> sorted) {
        List<GeoPointDto> route = new ArrayList<>(sorted.size() + 1);
        if (origin != null) {
            route.add(origin.point());
        }
        sorted.forEach(item -> route.add(new GeoPointDto(item.getPoint().getLat(), item.getPoint().getLng())));
        return route;
    }
}
