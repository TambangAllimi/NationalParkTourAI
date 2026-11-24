package com.npjourney.pipeline.search;

import static com.npjourney.common.enums.PoiCategory.COMMERCIAL;
import static com.npjourney.common.enums.PoiCategory.EXPERIENCE;
import static com.npjourney.common.enums.PoiCategory.FOOD;
import static com.npjourney.common.enums.PoiCategory.SIGHTSEEING;
import static com.npjourney.common.enums.RelaxationStage.ALL_CONDITIONS;
import static com.npjourney.common.enums.RelaxationStage.THEME_FALLBACK;
import static com.npjourney.common.enums.RelaxationStage.WITHOUT_COMPANION;
import static com.npjourney.common.enums.RelaxationStage.WITHOUT_WALK_LEVEL;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.place.entity.LocalPoi;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.repository.ThemeCardRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Step B 후보 검색의 실제 구현. 세션 조건으로 코스·POI 후보를 찾아 점수를 매기고,
 * 전체 0건이면 {@link #SEARCH_STAGES} 순서로 완화한 뒤 마지막에 테마 카드 ID 로 폴백한다.
 * user·theme(LAZY) 연관은 읽지 않는다.
 */
@Slf4j
@Service
@Profile("!fake")
@RequiredArgsConstructor
public class CandidateSearchService implements CandidateSearch {

    static final int COURSE_LIMIT = 3;
    static final int POI_LIMIT_PER_CATEGORY = 3;
    static final List<RelaxationStage> SEARCH_STAGES =
            List.of(ALL_CONDITIONS, WITHOUT_WALK_LEVEL, WITHOUT_COMPANION);
    static final List<PoiCategory> POI_CATEGORIES = List.of(FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL);

    /** score 내림차순 → durationMin 오름차순(null 마지막) → courseId 오름차순. */
    private static final Comparator<PlaceCandidateDto> COURSE_ORDER =
            Comparator.comparingDouble(PlaceCandidateDto::score).reversed()
                    .thenComparing(PlaceCandidateDto::durationMin, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(PlaceCandidateDto::placeRefId);
    /** score 내림차순 → poiId 오름차순. */
    private static final Comparator<PlaceCandidateDto> POI_ORDER =
            Comparator.comparingDouble(PlaceCandidateDto::score).reversed()
                    .thenComparing(PlaceCandidateDto::placeRefId);

    private final CourseCandidateRepository courseRepository;
    private final PoiCandidateRepository poiRepository;
    private final ThemeCardRepository themeCardRepository;

    @Override
    @Transactional(readOnly = true)
    public CandidateSetDto search(SessionCondition condition) {
        Objects.requireNonNull(condition, "condition");
        CandidateSetDto result = searchStages(condition);
        logResult(condition.getRegion(), result);
        return result;
    }

    private CandidateSetDto searchStages(SessionCondition condition) {
        ParkName park = condition.getRegion();
        if (park == null) {
            return fallback(null);
        }
        Set<String> preferenceTokens = TagTokens.preferenceTokens(condition.getFoodPref(), condition.getTravelStyle());
        for (RelaxationStage stage : SEARCH_STAGES) {
            List<PlaceCandidateDto> candidates = searchAt(condition, park, stage, preferenceTokens);
            if (!candidates.isEmpty()) {
                return new CandidateSetDto(candidates, stage, List.of());
            }
        }
        return fallback(park);
    }

    /** 한 단계의 검색. 결과는 TRAIL → FOOD → SIGHTSEEING → EXPERIENCE → COMMERCIAL 순서다. */
    private List<PlaceCandidateDto> searchAt(SessionCondition condition, ParkName park, RelaxationStage stage,
                                             Set<String> preferenceTokens) {
        List<PlaceCandidateDto> courses = searchCourses(park, difficultiesFor(condition.getMaxWalkLevel(), stage));
        GeoPointDto anchor = courses.isEmpty() ? SearchAnchors.pointOf(park) : courses.get(0).point();
        String companion = stage == WITHOUT_COMPANION ? null : condition.getCompanion();

        List<PlaceCandidateDto> candidates = new ArrayList<>(courses);
        candidates.addAll(searchPois(park, anchor, companion, withCompanionLabel(preferenceTokens, companion)));
        return candidates;
    }

    /** 동반자 라벨도 취향 태그처럼 일치 1개로 센다(가산 상한·출처 우선 규칙은 그대로). */
    private static Set<String> withCompanionLabel(Set<String> preferenceTokens, String companion) {
        return Stream.concat(preferenceTokens.stream(), CompanionMatcher.labelOf(companion).stream())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static Collection<Difficulty> difficultiesFor(WalkLevel maxWalkLevel, RelaxationStage stage) {
        if (stage == ALL_CONDITIONS && maxWalkLevel != null) {
            return maxWalkLevel.allowedDifficulties();
        }
        return List.of(Difficulty.values());
    }

    /** 시작점 좌표가 없는 코스(V6 부터 NULL 허용)는 이동시간·순서를 계산할 수 없어 후보에서 뺀다. */
    private List<PlaceCandidateDto> searchCourses(ParkName park, Collection<Difficulty> difficulties) {
        return courseRepository.findCandidates(park, difficulties).stream()
                .filter(course -> hasCoordinates(course.getPoint()))
                .map(course -> PlaceCandidateMapper.fromCourse(course,
                        CandidateScorer.courseScore(course.getSourceInfo().getSource())))
                .sorted(COURSE_ORDER)
                .limit(COURSE_LIMIT)
                .toList();
    }

    private static boolean hasCoordinates(GeoPoint point) {
        return point != null && point.getLat() != null && point.getLng() != null;
    }

    /** companion 이 null·공백이면 동반자 필터가 없다(WITHOUT_COMPANION 단계는 null 을 넘긴다). */
    private List<PlaceCandidateDto> searchPois(ParkName park, GeoPointDto anchor, String companion,
                                               Set<String> preferenceTokens) {
        BoundingBox box = BoundingBox.around(anchor);
        List<PlaceCandidateDto> scored = poiRepository.findInBoundingBox(park.region(), POI_CATEGORIES,
                        box.minLat(), box.maxLat(), box.minLng(), box.maxLng()).stream()
                .filter(poi -> PoiSuitability.isRecommendable(poi.getCategory(), poi.getName()))
                .filter(poi -> CompanionMatcher.matches(companion, poi.getSuitableFor()))
                .map(poi -> PlaceCandidateMapper.fromPoi(poi, poiScore(poi, anchor, preferenceTokens)))
                .toList();

        List<PlaceCandidateDto> result = new ArrayList<>();
        for (PoiCategory category : POI_CATEGORIES) {
            PlaceCategory placeCategory = PlaceCategory.from(category);
            List<PlaceCandidateDto> inCategory = scored.stream()
                    .filter(candidate -> candidate.category() == placeCategory)
                    .toList();
            preferCompanionLabel(inCategory, anchor, companion).stream()
                    .sorted(POI_ORDER)
                    .limit(POI_LIMIT_PER_CATEGORY)
                    .forEach(result::add);
        }
        return result;
    }

    /**
     * 엔진은 넘긴 후보 중 이동시간이 짧은 곳을 고르므로 점수만으로는 라벨 장소가 뽑히지 않는다.
     * 동반자 라벨이 맞는 장소가 있으면 그보다 가까운 무라벨 장소를 뺀다. 더 먼 장소는 남겨 식사·교체 후보로 쓴다.
     */
    private static List<PlaceCandidateDto> preferCompanionLabel(List<PlaceCandidateDto> candidates,
                                                                GeoPointDto anchor, String companion) {
        Set<String> label = CompanionMatcher.labelOf(companion).map(Set::of).orElseGet(Set::of);
        OptionalDouble nearestLabeled = candidates.stream()
                .filter(candidate -> hasLabel(candidate, label))
                .mapToDouble(candidate -> CandidateScorer.proximity(anchor, candidate.point()))
                .max();
        if (nearestLabeled.isEmpty()) {
            return candidates;
        }
        return candidates.stream()
                .filter(candidate -> hasLabel(candidate, label)
                        || CandidateScorer.proximity(anchor, candidate.point()) <= nearestLabeled.getAsDouble())
                .toList();
    }

    private static boolean hasLabel(PlaceCandidateDto candidate, Set<String> label) {
        return CandidateScorer.matchedTagCount(label, candidate.tags()) > 0;
    }

    private static double poiScore(LocalPoi poi, GeoPointDto anchor, Set<String> preferenceTokens) {
        double proximity = CandidateScorer.proximity(anchor, PlaceCandidateMapper.toDto(poi.getPoint()));
        int matchedTags = CandidateScorer.matchedTagCount(preferenceTokens, poi.getTags());
        return CandidateScorer.poiScore(poi.getSourceInfo().getSource(), proximity, matchedTags);
    }

    private CandidateSetDto fallback(ParkName park) {
        List<ThemeCard> themes = park == null
                ? themeCardRepository.findAllByOrderBySortOrderAsc()
                : themeCardRepository.findByRegionOrRegionIsNullOrderBySortOrderAsc(park);
        List<Long> themeIds = themes.stream().map(ThemeCard::getThemeId).toList();
        return new CandidateSetDto(List.of(), THEME_FALLBACK, themeIds);
    }

    /** 개인 상황 정보(동반자·취향·좌표·이름)는 남기지 않는다. 폴백이면 테마 ID 대신 개수만 남긴다. */
    private static void logResult(ParkName park, CandidateSetDto result) {
        if (result.stage() == THEME_FALLBACK) {
            log.info("candidate.search region={} stage={} count={} themes={}",
                    park, result.stage(), result.candidates().size(), result.fallbackThemeIds().size());
            return;
        }
        log.info("candidate.search region={} stage={} count={}", park, result.stage(), result.candidates().size());
    }
}
