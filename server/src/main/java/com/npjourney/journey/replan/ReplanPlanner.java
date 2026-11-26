package com.npjourney.journey.replan;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.EditCommitItem;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.orchestration.JourneyOrchestrator;
import com.npjourney.pipeline.orchestration.PlanInputAssembler;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.session.entity.SessionCondition;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 재계획 제안(EDT-05)과 확정(EDT-06)이 공유하는 단 하나의 계산 함수.
 * 후보 검색·이동시간 포트를 부르므로 트랜잭션 밖에서만 호출한다. 이 패키지에는 트랜잭션이 없다.
 */
@Component
@RequiredArgsConstructor
public class ReplanPlanner {

    /** 출발·귀가 정보(출발 시각·출발지·귀가 도착·항목 시각)가 없을 때. */
    public static final String MSG_NO_TIMING = "출발·귀가 정보가 없는 일정은 재계획할 수 없습니다.";
    /** 마감 안에 방문할 수 있는 장소가 없어 엔진이 빈 타임라인을 돌려줄 때. */
    public static final String MSG_NO_FIT = "남은 시간 안에 방문할 수 있는 장소가 없습니다. 사유를 바꿔 다시 시도해 주세요.";

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String MISSING_BOUNDARY_LEG_MESSAGE =
            "TravelTimeMatrix 구간 누락: 마지막 완료 항목 -> 새 첫 항목";
    private static final String RETURN_POINT_NAME = "귀가지";
    private static final long RETURN_POINT_REF_ID = 0L;
    private static final double AUXILIARY_SCORE = 0.0;
    private static final int NO_STAY_MIN = 0;
    private static final TransportType DEFAULT_TRANSPORT = TransportType.PRIVATE_CAR;
    private static final WalkLevel DEFAULT_WALK_LEVEL = WalkLevel.NORMAL;

    private final CandidateSearch candidateSearch;
    private final TravelTimeService travelTimeService;
    private final JourneyEngine journeyEngine;

    public ReplanPlan plan(ReplanContext context) {
        JourneyResponseDto journey = context.base().journey();
        requireReplannable(journey);
        List<JourneyItemResponseDto> stored = journey.items();
        int frozenCount = frozenCountOf(stored);
        List<JourneyItemResponseDto> frozen = stored.subList(0, frozenCount);
        OffsetDateTime start = context.currentTime().atZoneSameInstant(SEOUL).toOffsetDateTime();
        GeoPointDto returnPoint = journey.origin().point();

        PlanInputDto input = ReplanIntentResolver.resolve(context.codes(),
                baseInputOf(context, journey, frozen, start, searchPoolExcluding(context, frozen)));
        if (input.candidates().isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, JourneyOrchestrator.NO_CANDIDATE_MESSAGE);
        }

        TravelTimeMatrix matrix = travelTimeService.buildMatrix(context.currentPoint(),
                matrixCandidatesOf(input, frozen, returnPoint, context.currentPoint()), input.transport());
        TimelineDto timeline = journeyEngine.plan(input, matrix);
        if (timeline.slots().isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, MSG_NO_FIT);
        }
        return assemble(context, journey, frozen, start, timeline, matrix);
    }

    /** 출발·귀가 정보가 없으면 400. 계산 전(포트 호출 전)에 판정한다. */
    static void requireReplannable(JourneyResponseDto journey) {
        boolean replannable = journey.timing() != null && journey.origin() != null
                && journey.timing().returnArrivalTime() != null
                && journey.items().stream()
                        .allMatch(item -> item.arrivalTime() != null && item.departureTime() != null);
        if (!replannable) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, MSG_NO_TIMING);
        }
    }

    /** 마지막 완료 항목의 인덱스 + 1(완료 항목이 없으면 0). 앞쪽의 미완료(건너뜀) 항목도 동결된다. */
    static int frozenCountOf(List<JourneyItemResponseDto> items) {
        int frozen = 0;
        for (int index = 0; index < items.size(); index++) {
            if (items.get(index).completed()) {
                frozen = index + 1;
            }
        }
        return frozen;
    }

    // ---- 입력 조립 ----

    /** 후보 검색 1회. 동결 구간(완료·건너뜀)의 장소는 입력 순서를 보존한 채 제외한다. */
    private List<PlaceCandidateDto> searchPoolExcluding(ReplanContext context, List<JourneyItemResponseDto> frozen) {
        return candidateSearch.search(context.session()).candidates().stream()
                .filter(candidate -> frozen.stream().noneMatch(item -> isSamePlace(candidate, item)))
                .toList();
    }

    private static boolean isSamePlace(PlaceCandidateDto candidate, JourneyItemResponseDto item) {
        return candidate.placeType() == item.placeType() && candidate.placeRefId().equals(item.placeRefId());
    }

    /** PlanInputAssembler.assemble 과 같은 기본값 규칙(지오코딩·창 계산은 쓰지 않는다). */
    private static PlanInputDto baseInputOf(ReplanContext context, JourneyResponseDto journey,
            List<JourneyItemResponseDto> frozen, OffsetDateTime start, List<PlaceCandidateDto> pool) {
        SessionCondition session = context.session();
        TransportType transport = journey.transport() != null ? journey.transport() : DEFAULT_TRANSPORT;
        WalkLevel walkLevel = session.getMaxWalkLevel() != null ? session.getMaxWalkLevel() : DEFAULT_WALK_LEVEL;
        return new PlanInputDto(pool, context.currentPoint(), start, availableEndOf(journey.timing(), session),
                journey.origin().point(), restMinOf(session.getRestLevel()), transport, walkLevel,
                context.staminaOrNull(), session.getCompanion(), frozen.stream().map(ReplanPlanner::lockedSlotOf)
                        .toList());
    }

    /** 일정 날짜(Asia/Seoul) + 세션의 가용 종료 시각(없으면 18:00). */
    private static OffsetDateTime availableEndOf(JourneyTimingDto timing, SessionCondition session) {
        LocalDate date = timing.departureTime().atZoneSameInstant(SEOUL).toLocalDate();
        LocalTime end = session.getAvailableTimeEnd() != null
                ? session.getAvailableTimeEnd()
                : PlanInputAssembler.DEFAULT_END;
        return date.atTime(end).atZone(SEOUL).toOffsetDateTime();
    }

    private static Integer restMinOf(RestLevel level) {
        if (level == null) {
            return null;
        }
        return switch (level) {
            case BASIC -> PlanInputAssembler.BASIC_REST_MIN;
            case OFTEN -> PlanInputAssembler.OFTEN_REST_MIN;
        };
    }

    private static TimelineSlotDto lockedSlotOf(JourneyItemResponseDto item) {
        Integer stayMin = item.durationMin();
        return new TimelineSlotDto(item.seqNo(), item.placeType(), item.placeRefId(), item.placeName(),
                item.category(), new GeoPointDto(item.lat(), item.lng()), item.arrivalTime(), item.departureTime(),
                stayMin != null ? stayMin : NO_STAY_MIN, item.travelTimeToNextMin(), item.travelEstimated(),
                item.source(), item.sourceUrl());
    }

    // ---- 이동시간 행렬 ----

    /**
     * 후보 목록 뒤에 보조 지점을 붙인다: 동결 구간이 있으면 마지막 동결 항목(연결 구간), 현재 위치가 귀가지가 아니면
     * 귀가지(후보 → 귀가지 구간). 엔진 입력 후보에는 넣지 않는다.
     */
    private static List<PlaceCandidateDto> matrixCandidatesOf(PlanInputDto input,
            List<JourneyItemResponseDto> frozen, GeoPointDto returnPoint, GeoPointDto currentPoint) {
        List<PlaceCandidateDto> candidates = new ArrayList<>(input.candidates());
        if (!frozen.isEmpty()) {
            candidates.add(candidateOf(frozen.get(frozen.size() - 1)));
        }
        if (!returnPoint.equals(currentPoint)) {
            candidates.add(returnPointCandidateOf(returnPoint));
        }
        return candidates;
    }

    private static PlaceCandidateDto candidateOf(JourneyItemResponseDto item) {
        return new PlaceCandidateDto(item.placeType(), item.placeRefId(), item.placeName(), item.category(),
                new GeoPointDto(item.lat(), item.lng()), item.source(), item.sourceUrl(), item.durationMin(), null,
                item.durationMin(), null, AUXILIARY_SCORE);
    }

    /** 좌표만 의미가 있는 자리 채움 지점(이동시간 구간용). */
    private static PlaceCandidateDto returnPointCandidateOf(GeoPointDto returnPoint) {
        return new PlaceCandidateDto(PlaceType.LOCAL_POI, RETURN_POINT_REF_ID, RETURN_POINT_NAME,
                PlaceCategory.LODGING, returnPoint, null, null, null, null, null, null, AUXILIARY_SCORE);
    }

    // ---- 결과 조립 ----

    private static ReplanPlan assemble(ReplanContext context, JourneyResponseDto journey,
            List<JourneyItemResponseDto> frozen, OffsetDateTime start, TimelineDto timeline,
            TravelTimeMatrix matrix) {
        int frozenCount = frozen.size();
        List<JourneyItemResponseDto> newItems = IntStream.range(0, timeline.slots().size())
                .mapToObj(index -> newItemOf(frozenCount + index + 1, timeline.slots().get(index)))
                .toList();
        List<JourneyItemResponseDto> afterItems = new ArrayList<>();
        if (frozenCount > 0) {
            afterItems.addAll(frozen.subList(0, frozenCount - 1));
            afterItems.add(connectedBoundary(frozen.get(frozenCount - 1), newItems.get(0), matrix));
        }
        afterItems.addAll(newItems);

        boolean fullReplan = frozenCount == 0;
        JourneyTimingDto stored = journey.timing();
        JourneyTimingDto afterTiming = new JourneyTimingDto(
                fullReplan ? start : stored.departureTime(),
                fullReplan ? timeline.originTravelMin() : stored.originTravelMin(),
                fullReplan ? timeline.originTravelEstimated() : stored.originTravelEstimated(),
                timeline.returnTravelMin(), timeline.returnTravelEstimated(), timeline.returnArrival());
        EditCommit commit = new EditCommit(context.base().fingerprint(), EditType.REPLAN,
                afterItems.stream().map(ReplanPlanner::commitItemOf).toList(), afterTiming.originTravelMin(),
                afterTiming.originTravelEstimated(), afterTiming.returnTravelMin(),
                afterTiming.returnTravelEstimated(), frozenCount, List.of(), context.codes(),
                context.reasonTextOrNull(), fullReplan ? start : null);
        return new ReplanPlan(journey.items(), afterItems, stored, afterTiming, context.codes(),
                ReplanReasonText.of(context.codes()), commit);
    }

    private static JourneyItemResponseDto newItemOf(int seqNo, TimelineSlotDto slot) {
        return new JourneyItemResponseDto(null, seqNo, slot.placeType(), slot.placeRefId(), slot.placeName(),
                slot.category(), slot.point().lat(), slot.point().lng(), slot.arrival(), slot.departure(),
                slot.stayMin(), slot.travelToNextMin(), slot.travelEstimated(), false, null, slot.source(),
                slot.sourceUrl(), AddedVia.REPLAN);
    }

    /**
     * 연결 항목: 시각·순서·완료 상태는 그대로이고 이동만 "연결 항목 → 새 첫 항목" 값으로 바꾼다. 이동값이 두 시각 사이
     * 간격보다 크면(현재 위치가 새 첫 항목에 더 가까운 경우) 간격으로 줄여 대기 간격이 음수가 되지 않게 한다.
     */
    private static JourneyItemResponseDto connectedBoundary(JourneyItemResponseDto boundary,
            JourneyItemResponseDto firstNew, TravelTimeMatrix matrix) {
        RouteResultDto leg = matrix
                .get(new GeoPointDto(boundary.lat(), boundary.lng()), new GeoPointDto(firstNew.lat(), firstNew.lng()))
                .orElseThrow(() -> new IllegalStateException(MISSING_BOUNDARY_LEG_MESSAGE));
        long gapMin = Duration.between(boundary.departureTime(), firstNew.arrivalTime()).toMinutes();
        int travelMin = (int) Math.min(leg.durationMin(), gapMin);
        return new JourneyItemResponseDto(boundary.itemId(), boundary.seqNo(), boundary.placeType(),
                boundary.placeRefId(), boundary.placeName(), boundary.category(), boundary.lat(), boundary.lng(),
                boundary.arrivalTime(), boundary.departureTime(), boundary.durationMin(), travelMin,
                leg.estimated(), boundary.completed(), boundary.recommendReason(), boundary.source(),
                boundary.sourceUrl(), boundary.addedVia());
    }

    private static EditCommitItem commitItemOf(JourneyItemResponseDto item) {
        return new EditCommitItem(item.itemId(), item.placeType(), item.placeRefId(), item.placeName(),
                item.category(), item.lat(), item.lng(), item.source(), item.sourceUrl(), item.addedVia(),
                item.arrivalTime(), item.departureTime(), item.durationMin(), item.travelTimeToNextMin(),
                item.travelEstimated());
    }
}
