package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 방문 목록에 도착·출발 시각과 구간 이동시간을 배정해 타임라인을 만든다.
 * 휴식(restMin)은 인접한 방문 사이의 간격으로만 들어가며 슬롯의 체류·이동 값에는 합산하지 않는다.
 */
final class TimeslotAssigner {

    private static final int NO_REST_MIN = 0;

    private final StayTimePolicy stayTimePolicy;

    TimeslotAssigner(StayTimePolicy stayTimePolicy) {
        this.stayTimePolicy = stayTimePolicy;
    }

    /** 체류는 정책 값(stayMinOf)을 쓴다. 4인자 오버로드에 위임한다. */
    TimelineDto assign(PlanInputDto input, List<PlaceCandidateDto> visits, TravelTimeMatrix matrix) {
        List<Integer> stayMinutes = visits.stream().map(stayTimePolicy::stayMinOf).toList();
        return assign(input, visits, stayMinutes, matrix);
    }

    /**
     * 방문별 체류 분을 명시해 타임라인을 만든다. stayMinutes 는 visits 와 같은 크기다.
     * 시각은 startTime 에 plusMinutes 만 하므로 입력 오프셋이 모든 출력 시각에 유지된다. 방문이 비면 빈 타임라인.
     */
    TimelineDto assign(PlanInputDto input, List<PlaceCandidateDto> visits, List<Integer> stayMinutes,
            TravelTimeMatrix matrix) {
        OffsetDateTime start = input.startTime();
        if (visits.isEmpty()) {
            return new TimelineDto(start, null, false, List.of(), null, false, start);
        }
        PlaceCandidateDto first = visits.get(0);
        RouteResultDto originLeg = LegLookup.require(
                matrix, input.origin(), first.point(), LegLookup.ORIGIN_LABEL, LegLookup.labelOf(first));

        int restMin = restMinOf(input);
        List<TimelineSlotDto> slots = new ArrayList<>();
        OffsetDateTime cursor = start.plusMinutes(originLeg.durationMin());
        for (int index = 0; index < visits.size(); index++) {
            PlaceCandidateDto visit = visits.get(index);
            int stayMin = stayMinutes.get(index);
            OffsetDateTime departure = cursor.plusMinutes(stayMin);
            RouteResultDto toNext = legToNext(visits, index, matrix);
            slots.add(slotOf(index + 1, visit, cursor, departure, stayMin, toNext));
            cursor = toNext == null ? departure : departure.plusMinutes(toNext.durationMin()).plusMinutes(restMin);
        }

        PlaceCandidateDto last = visits.get(visits.size() - 1);
        RouteResultDto returnLeg = LegLookup.require(
                matrix, last.point(), input.returnPoint(), LegLookup.labelOf(last), LegLookup.RETURN_LABEL);
        return new TimelineDto(start, originLeg.durationMin(), originLeg.estimated(), slots,
                returnLeg.durationMin(), returnLeg.estimated(), cursor.plusMinutes(returnLeg.durationMin()));
    }

    /** null·음수는 휴식 없음으로 본다(외부 값 방어). */
    private static int restMinOf(PlanInputDto input) {
        Integer restMin = input.restMin();
        return restMin == null ? NO_REST_MIN : Math.max(NO_REST_MIN, restMin);
    }

    /** 다음 장소까지의 구간. 마지막 방문이면 null(귀가 구간은 타임라인 헤더에 담는다). */
    private static RouteResultDto legToNext(List<PlaceCandidateDto> visits, int index, TravelTimeMatrix matrix) {
        if (index == visits.size() - 1) {
            return null;
        }
        PlaceCandidateDto from = visits.get(index);
        PlaceCandidateDto to = visits.get(index + 1);
        return LegLookup.require(matrix, from.point(), to.point(), LegLookup.labelOf(from), LegLookup.labelOf(to));
    }

    private static TimelineSlotDto slotOf(int seqNo, PlaceCandidateDto visit, OffsetDateTime arrival,
            OffsetDateTime departure, int stayMin, RouteResultDto toNext) {
        Integer travelToNextMin = toNext == null ? null : toNext.durationMin();
        boolean travelEstimated = toNext != null && toNext.estimated();
        return new TimelineSlotDto(seqNo, visit.placeType(), visit.placeRefId(), visit.name(), visit.category(),
                visit.point(), arrival, departure, stayMin, travelToNextMin, travelEstimated,
                visit.source(), visit.sourceUrl());
    }
}
