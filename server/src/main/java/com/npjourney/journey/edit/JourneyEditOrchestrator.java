package com.npjourney.journey.edit;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.EditOperationType;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.EditCommitItem;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyEditPreviewResponseDto;
import com.npjourney.journey.dto.JourneyEditRequestDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyLiveResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyWeatherDto;
import com.npjourney.journey.dto.ReplacementCandidateResponseDto;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanProposalResponseDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import com.npjourney.journey.edit.WorkingItem.Kind;
import com.npjourney.journey.replan.ReplanOrchestrator;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.WeatherClient;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.service.SessionConditionService;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 편집 미리보기·적용, 대체 후보, 진행 화면의 흐름을 순서대로 부른다.
 * 읽기(트랜잭션) → 세션 조회 → 계산·외부 호출(트랜잭션 없음) → 쓰기(트랜잭션) 순이며 이 클래스에는 트랜잭션이 없다.
 */
@Slf4j
@Service
public class JourneyEditOrchestrator {

    /** 대체 후보·미리보기 alternatives 의 최대 개수(API 설계서 "3~4개"). */
    static final int MAX_CANDIDATES = 4;

    private static final String REPLAN_NOT_CONFIGURED = "ReplanOrchestrator 가 주입되지 않았습니다.";

    private final JourneyEditService journeyEditService;
    private final JourneyService journeyService;
    private final EditPlanner editPlanner;
    private final SessionConditionService sessionConditionService;
    private final CandidateSearch candidateSearch;
    private final WeatherClient weatherClient;
    private final Clock clock;
    private final ReplanOrchestrator replanOrchestrator;

    @Autowired
    public JourneyEditOrchestrator(JourneyEditService journeyEditService, JourneyService journeyService,
            EditPlanner editPlanner, SessionConditionService sessionConditionService,
            CandidateSearch candidateSearch, WeatherClient weatherClient, Clock clock,
            ReplanOrchestrator replanOrchestrator) {
        this.journeyEditService = journeyEditService;
        this.journeyService = journeyService;
        this.editPlanner = editPlanner;
        this.sessionConditionService = sessionConditionService;
        this.candidateSearch = candidateSearch;
        this.weatherClient = weatherClient;
        this.clock = clock;
        this.replanOrchestrator = replanOrchestrator;
    }

    /** 재계획 없이 편집만 쓰는 호출부(단위 테스트)용. 재계획 메서드는 IllegalStateException 이다. */
    public JourneyEditOrchestrator(JourneyEditService journeyEditService, JourneyService journeyService,
            EditPlanner editPlanner, SessionConditionService sessionConditionService,
            CandidateSearch candidateSearch, WeatherClient weatherClient, Clock clock) {
        this(journeyEditService, journeyService, editPlanner, sessionConditionService, candidateSearch,
                weatherClient, clock, null);
    }

    /** EDT-05: 재계획 제안(저장 없음). {@link ReplanOrchestrator} 에 위임한다. */
    public ReplanProposalResponseDto proposeReplan(UUID journeyId, ReplanRequestDto request) {
        return requireReplanOrchestrator().propose(journeyId, request);
    }

    /** EDT-06: 재계획 확정. {@link ReplanOrchestrator} 에 위임한다. */
    public JourneyResponseDto confirmReplan(UUID journeyId, ReplanConfirmRequestDto request) {
        return requireReplanOrchestrator().confirm(journeyId, request);
    }

    private ReplanOrchestrator requireReplanOrchestrator() {
        if (replanOrchestrator == null) {
            throw new IllegalStateException(REPLAN_NOT_CONFIGURED);
        }
        return replanOrchestrator;
    }

    /** EDT-01: 저장 없이 변경 후 일정·타이밍·마감 초과 여부를 계산한다. */
    public JourneyEditPreviewResponseDto previewEdit(UUID journeyId, JourneyEditRequestDto request) {
        EditOperationValidator.validateShape(request);
        JourneyEditBase base = journeyEditService.loadEditable(journeyId);
        SessionCondition session = findSession(base.sessionId());
        EditPlan plan = editPlanner.plan(base, session, request.operations());
        List<ReplacementCandidateResponseDto> alternatives = plan.overAvailableTime()
                ? alternativesOf(plan, session, request.operations())
                : List.of();
        log.debug("journey.edit.previewed journeyId={} ops={} firstChanged={} deltaReturnMin={} over={}", journeyId,
                request.operations().size(), plan.firstChangedIndex(), plan.deltaReturnMin(),
                plan.overAvailableTime());
        return new JourneyEditPreviewResponseDto(itemResponsesOf(plan), plan.before(), plan.after(),
                plan.deltaReturnMin(), plan.overAvailableTime(), alternatives);
    }

    /** EDT-02: 미리보기와 같은 계산을 한 뒤 변경·편집 이력·이벤트를 한 트랜잭션으로 저장한다. */
    public JourneyResponseDto applyEdit(UUID journeyId, JourneyEditRequestDto request) {
        EditOperationValidator.validateShape(request);
        JourneyEditBase base = journeyEditService.loadEditable(journeyId);
        SessionCondition session = findSession(base.sessionId());
        EditPlan plan = editPlanner.plan(base, session, request.operations());
        JourneyResponseDto response = journeyEditService.commit(journeyId, toCommit(plan));
        logApplied(journeyId, request.operations(), plan, response);
        return response;
    }

    /** EDT-03: 같은 카테고리의 대체 후보(0~4곳)를 결정적 순서로 돌려준다. 읽기 전용. */
    public List<ReplacementCandidateResponseDto> findReplacementCandidates(UUID journeyId, Long itemId) {
        JourneyEditBase base = journeyEditService.loadReadable(journeyId);
        JourneyItemResponseDto target = base.journey().items().stream()
                .filter(item -> itemId.equals(item.itemId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_ITEM_NOT_FOUND));
        SessionCondition session = findSession(base.sessionId());
        if (session == null) {
            return List.of();
        }
        Set<PlaceKey> inSchedule = new LinkedHashSet<>();
        base.journey().items().forEach(item -> inSchedule.add(new PlaceKey(item.placeType(), item.placeRefId())));
        return select(candidateSearch.search(session).candidates(), inSchedule, List.of(target.category()));
    }

    /** JRN-06: 현재·다음 항목과 날씨. 날씨 실패는 오류가 아니라 weather=null 이다. */
    public JourneyLiveResponseDto live(UUID journeyId) {
        JourneyResponseDto journey = journeyService.get(journeyId);
        OffsetDateTime at = clock.instant().atOffset(ZoneOffset.UTC);
        LiveSelection selection = LiveItemSelector.select(journey.items(), at);
        JourneyWeatherDto weather = weatherOf(journeyId, journey, selection);
        return new JourneyLiveResponseDto(journey, selection.current(), selection.next(), weather);
    }

    // ---- 세션 ----

    /** 세션이 없거나(null) 삭제됐으면(SESSION_NOT_FOUND) 세션 없음(null)으로 다룬다. 다른 오류는 그대로 전파한다. */
    private SessionCondition findSession(String sessionIdOrNull) {
        if (sessionIdOrNull == null) {
            return null;
        }
        try {
            return sessionConditionService.getOwnedSession(sessionIdOrNull);
        }
        catch (BusinessException notFound) {
            if (notFound.errorCode() == ErrorCode.SESSION_NOT_FOUND) {
                return null;
            }
            throw notFound;
        }
    }

    // ---- 적용 ----

    private static EditCommit toCommit(EditPlan plan) {
        List<EditCommitItem> items = plan.items().stream().map(JourneyEditOrchestrator::toCommitItem).toList();
        return new EditCommit(plan.baseFingerprint(), plan.editType(), items, plan.after().originTravelMin(),
                plan.after().originTravelEstimated(), plan.after().returnTravelMin(),
                plan.after().returnTravelEstimated(), plan.firstChangedIndex(), plan.removedByRemoveOp());
    }

    private static EditCommitItem toCommitItem(WorkingItem item) {
        Long keptItemId = item.kind() == Kind.KEPT ? item.key() : null;
        return new EditCommitItem(keptItemId, item.placeType(), item.placeRefId(), item.placeName(),
                item.category(), item.point().lat(), item.point().lng(), item.source(), item.sourceUrl(),
                item.addedVia(), item.arrivalTime(), item.departureTime(), item.durationMin(),
                item.travelTimeToNextMin(), item.travelEstimated());
    }

    /** 미리보기 응답의 항목(seqNo = 위치 + 1). 새 항목·교체 항목의 itemId 는 null 이다. */
    private static List<JourneyItemResponseDto> itemResponsesOf(EditPlan plan) {
        List<WorkingItem> items = plan.items();
        return IntStream.range(0, items.size()).mapToObj(index -> toItemResponse(items.get(index), index + 1))
                .toList();
    }

    private static JourneyItemResponseDto toItemResponse(WorkingItem item, int seqNo) {
        Long itemId = item.kind() == Kind.KEPT ? item.key() : null;
        return new JourneyItemResponseDto(itemId, seqNo, item.placeType(), item.placeRefId(), item.placeName(),
                item.category(), item.point().lat(), item.point().lng(), item.arrivalTime(), item.departureTime(),
                item.durationMin(), item.travelTimeToNextMin(), item.travelEstimated(), item.completed(),
                item.recommendReason(), item.source(), item.sourceUrl(), item.addedVia());
    }

    private static void logApplied(UUID journeyId, List<JourneyEditOperationDto> operations, EditPlan plan,
            JourneyResponseDto response) {
        long targets = response.reasonStatus() == ReasonStatus.PENDING
                ? response.items().stream().filter(item -> item.recommendReason() == null).count()
                : 0;
        log.info("journey.edit.applied journeyId={} ops={} added={} removed={} replaced={} reordered={} "
                        + "firstChanged={} deltaReturnMin={} over={} targets={}", journeyId, operations.size(),
                countOf(operations, EditOperationType.ADD), plan.removedByRemoveOp().size(),
                countOf(operations, EditOperationType.REPLACE), countOf(operations, EditOperationType.REORDER),
                plan.firstChangedIndex(), plan.deltaReturnMin(), plan.overAvailableTime(), targets);
    }

    private static long countOf(List<JourneyEditOperationDto> operations, EditOperationType type) {
        return operations.stream().filter(operation -> operation.type() == type).count();
    }

    // ---- 대체 후보 ----

    /** 초과일 때 ADD·REPLACE 로 들어온 장소의 카테고리(연산 순서, 중복 제거)마다 후보를 고른다. 검색은 한 번만 한다. */
    private List<ReplacementCandidateResponseDto> alternativesOf(EditPlan plan, SessionCondition session,
            List<JourneyEditOperationDto> operations) {
        List<PlaceCategory> categories = changedCategories(plan, operations);
        if (session == null || categories.isEmpty()) {
            return List.of();
        }
        Set<PlaceKey> inSchedule = new LinkedHashSet<>();
        plan.items().forEach(item -> inSchedule.add(new PlaceKey(item.placeType(), item.placeRefId())));
        return select(candidateSearch.search(session).candidates(), inSchedule, categories);
    }

    private static List<PlaceCategory> changedCategories(EditPlan plan, List<JourneyEditOperationDto> operations) {
        Set<PlaceCategory> categories = new LinkedHashSet<>();
        for (JourneyEditOperationDto operation : operations) {
            PlaceKey placed = placeOf(operation);
            if (placed == null) {
                continue;
            }
            plan.items().stream()
                    .filter(item -> item.kind() != Kind.KEPT
                            && new PlaceKey(item.placeType(), item.placeRefId()).equals(placed))
                    .findFirst()
                    .ifPresent(item -> categories.add(item.category()));
        }
        return List.copyOf(categories);
    }

    /** ADD·REPLACE 가 가리키는 장소. 장소를 들이지 않는 연산이면 null. */
    private static PlaceKey placeOf(JourneyEditOperationDto operation) {
        return switch (operation.type()) {
            case ADD -> new PlaceKey(operation.add().placeType(), operation.add().placeRefId());
            case REPLACE -> new PlaceKey(operation.replace().placeType(), operation.replace().placeRefId());
            case REMOVE, REORDER -> null;
        };
    }

    /**
     * 카테고리 순서대로 후보를 고른다. 같은 카테고리 안에서는 score 내림차순 → placeType 이름 → placeRefId 오름차순이고
     * excluded 에 있는 장소·이미 고른 장소는 건너뛴다. 합쳐서 최대 {@value #MAX_CANDIDATES}곳이다.
     */
    private static List<ReplacementCandidateResponseDto> select(List<PlaceCandidateDto> pool, Set<PlaceKey> excluded,
            List<PlaceCategory> categories) {
        Comparator<PlaceCandidateDto> order = Comparator.comparingDouble(PlaceCandidateDto::score).reversed()
                .thenComparing(candidate -> candidate.placeType().name())
                .thenComparing(PlaceCandidateDto::placeRefId);
        Set<PlaceKey> taken = new LinkedHashSet<>(excluded);
        List<ReplacementCandidateResponseDto> selected = new ArrayList<>();
        for (PlaceCategory category : categories) {
            List<PlaceCandidateDto> sorted = pool.stream().filter(candidate -> candidate.category() == category)
                    .sorted(order).toList();
            for (PlaceCandidateDto candidate : sorted) {
                if (selected.size() >= MAX_CANDIDATES) {
                    return selected;
                }
                if (taken.add(new PlaceKey(candidate.placeType(), candidate.placeRefId()))) {
                    selected.add(toCandidateResponse(candidate));
                }
            }
        }
        return selected;
    }

    private static ReplacementCandidateResponseDto toCandidateResponse(PlaceCandidateDto candidate) {
        return new ReplacementCandidateResponseDto(candidate.placeType(), candidate.placeRefId(), candidate.name(),
                candidate.category(), candidate.point().lat(), candidate.point().lng(), candidate.source(),
                candidate.sourceUrl());
    }

    // ---- 날씨 ----

    /** 좌표는 current ?? next ?? 출발지. 좌표가 없거나 값이 없거나 실패하면 null 이다(오류가 아니다). */
    private JourneyWeatherDto weatherOf(UUID journeyId, JourneyResponseDto journey, LiveSelection selection) {
        GeoPointDto point = weatherPointOf(journey, selection);
        if (point == null) {
            return null;
        }
        try {
            return weatherClient.forecast(point.lat(), point.lng()).map(JourneyEditOrchestrator::toWeather)
                    .orElse(null);
        }
        catch (RuntimeException failure) {
            log.warn("journey.live.weather_failed journeyId={} errorType={}", journeyId,
                    failure.getClass().getSimpleName());
            return null;
        }
    }

    private static GeoPointDto weatherPointOf(JourneyResponseDto journey, LiveSelection selection) {
        JourneyItemResponseDto place = selection.current() != null ? selection.current() : selection.next();
        if (place != null) {
            return new GeoPointDto(place.lat(), place.lng());
        }
        return journey.origin() == null ? null : journey.origin().point();
    }

    /** 이름으로 대응하고 알 수 없는 상태는 null(= 날씨 없음)로 만든다. */
    private static JourneyWeatherDto toWeather(WeatherForecastDto forecast) {
        String name = forecast.condition().name();
        return Arrays.stream(JourneyWeatherDto.WeatherCondition.values())
                .filter(condition -> condition.name().equals(name))
                .findFirst()
                .map(condition -> new JourneyWeatherDto(condition, forecast.temperatureCelsius()))
                .orElse(null);
    }

    /** (placeType, placeRefId) 식별자. */
    private record PlaceKey(PlaceType placeType, Long placeRefId) {
    }
}
