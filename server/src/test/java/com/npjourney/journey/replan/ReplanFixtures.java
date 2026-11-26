package com.npjourney.journey.replan;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.engine.StayTimeProperties;
import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.session.entity.SessionCondition;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * replan 단위·통합 테스트 공용 픽스처(Handoff 6.0 (b)(c)). 일정은 {@link EditFixtures} 시나리오(2026-10-17, 08:00 출발,
 * 장소 1~5, 휴식 0)를 쓰고, 이 클래스는 (1) 규범 문자열 리터럴, (2) 난이도·점수를 지정한 후보 표, (3) 세션·컨텍스트
 * 조립을 더한다. 구간 이동시간은 {@link ReplanPortStubs.StubTravelTimeService} 가 정하며 기본 10분이다.
 *
 * <p>일정(장소 1~5, 휴식 0, 구간 표 EditFixtures.leg): 1번 08:15~09:45, 2번 09:55~10:55, 3번 11:05~11:45,
 * 4번 11:55~12:35, 5번 12:45~13:35, 귀가 35분. {@code completed(1, 2)} 이면 마지막 동결 항목(2번)의 출발은 10:55 이다.
 */
public final class ReplanFixtures {

	public static final ZoneOffset KST = EditFixtures.KST;
	public static final GeoPointDto CURRENT_POINT = new GeoPointDto(35.5, 127.0);

	// ---- 규범 문자열 (Handoff 2.2·2.10, 테스트는 정확히 비교한다) ----

	public static final String MSG_NO_REASON = "reasonCodes 또는 reasonText 중 하나 이상이 필요합니다.";
	public static final String MSG_UNAVAILABLE = "UNAVAILABLE 사유는 아직 지원하지 않습니다.";
	public static final String MSG_NO_TIMING = "출발·귀가 정보가 없는 일정은 재계획할 수 없습니다.";
	public static final String MSG_OTHER_DATE = "현재 시각이 일정 날짜와 다릅니다.";
	public static final String MSG_BEFORE_FROZEN = "현재 시각이 완료한 항목의 출발 시각보다 이릅니다.";
	public static final String MSG_NOT_UNDERSTOOD =
			"입력한 내용에서 재계획 사유를 찾지 못했습니다. 사유를 선택하거나 다시 입력해 주세요.";
	public static final String MSG_NO_CANDIDATE = "조건에 맞는 후보 장소를 찾을 수 없습니다. 조건을 바꿔 다시 시도해 주세요.";
	public static final String MSG_NO_FIT = "남은 시간 안에 방문할 수 있는 장소가 없습니다. 사유를 바꿔 다시 시도해 주세요.";

	public static final String TEXT_REDUCE_WALK = "걷는 거리를 줄이도록 쉬운 코스 위주로 바꿨어요.";
	public static final String TEXT_ADD_REST = "휴식 시간을 넉넉히 넣었어요.";
	public static final String TEXT_PREFER_TRANSIT = "대중교통으로 이동하는 기준으로 다시 계산했어요.";
	public static final String TEXT_DELAY = "현재 시각부터 남은 일정을 다시 짰어요.";
	public static final String TEXT_WEATHER = "날씨를 고려해 실내 위주로 바꿨어요.";

	// ---- 후보 표 ----

	public static final long TRAIL_N_ID = 920_001L;
	public static final long TRAIL_E_ID = 920_002L;
	public static final long FOOD_ID = 920_003L;
	public static final long SIGHT_ID = 920_004L;
	public static final long EXPERIENCE_ID = 920_005L;
	public static final long SIGHT_ALT_ID = 920_006L;

	private ReplanFixtures() {
	}

	/** DATE(2026-10-17) 의 HH:mm (+09:00). */
	public static OffsetDateTime at(String hhmm) {
		return OffsetDateTime.of(EditFixtures.DATE, LocalTime.parse(hhmm), KST);
	}

	/** 좌표 번호(후보 표의 노드). EditFixtures 구간 표·출발지와 겹치지 않는다. */
	public static GeoPointDto pointNo(int number) {
		return new GeoPointDto(36.0 + 0.01 * number, 128.0 + 0.01 * number);
	}

	public static PlaceCandidateDto candidate(long refId, PlaceType type, PlaceCategory category,
			Difficulty difficulty, double score, Integer stayMin, Integer durationMin, int pointNumber) {
		DataSource source = type == PlaceType.PARK_COURSE ? DataSource.PLAN_A_OFFICIAL : DataSource.PLAN_B_TEAM;
		return new PlaceCandidateDto(type, refId, "후보-" + refId, category, pointNo(pointNumber), source, null,
				stayMin, difficulty, durationMin, null, score);
	}

	/** 코스 TRAIL, 난이도 NORMAL, 점수 높음(기본 선택). */
	public static PlaceCandidateDto trailNormal() {
		return candidate(TRAIL_N_ID, PlaceType.PARK_COURSE, PlaceCategory.TRAIL, Difficulty.NORMAL, 0.9, null, 90, 1);
	}

	/** 코스 TRAIL, 난이도 EASY, 점수 낮음. */
	public static PlaceCandidateDto trailEasy() {
		return candidate(TRAIL_E_ID, PlaceType.PARK_COURSE, PlaceCategory.TRAIL, Difficulty.EASY, 0.5, null, 60, 2);
	}

	public static PlaceCandidateDto food() {
		return candidate(FOOD_ID, PlaceType.LOCAL_POI, PlaceCategory.FOOD, null, 0.8, 60, null, 3);
	}

	public static PlaceCandidateDto sight() {
		return candidate(SIGHT_ID, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, null, 0.7, 40, null, 4);
	}

	public static PlaceCandidateDto sightAlt() {
		return candidate(SIGHT_ALT_ID, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, null, 0.5, 40, null, 6);
	}

	public static PlaceCandidateDto experience() {
		return candidate(EXPERIENCE_ID, PlaceType.LOCAL_POI, PlaceCategory.EXPERIENCE, null, 0.6, 50, null, 5);
	}

	/** 전체 재계획용 풍부한 후보 풀: [TRAIL_N, TRAIL_E, FOOD, SIGHT, EXPERIENCE]. */
	public static List<PlaceCandidateDto> richPool() {
		return List.of(trailNormal(), trailEasy(), food(), sight(), experience());
	}

	/** 동결 구간이 있는 재계획용 풀: 완료한 1·2번 장소(점수 높음)가 섞여 있고 새 후보는 SIGHT·EXPERIENCE·SIGHT_ALT. */
	public static List<PlaceCandidateDto> poolWithFrozenPlaces() {
		return List.of(EditFixtures.spot(1).candidate(0.95), EditFixtures.spot(2).candidate(0.9), sight(), experience(),
				sightAlt());
	}

	// ---- 세션·컨텍스트 ----

	/** 08:00~{end} 가용, 세션 보행 수준 {walk}, 휴식 {rest}(null 이면 없음). */
	public static SessionCondition session(WalkLevel walk, RestLevel rest, LocalTime end) {
		return OrchestrationFixtures.session().walkLevel(walk).restLevel(rest).times(LocalTime.of(8, 0), end).build();
	}

	public static SessionCondition session() {
		return session(WalkLevel.NORMAL, null, LocalTime.of(18, 0));
	}

	public static ReplanContext context(EditScenario scenario, SessionCondition session, StaminaLevel stamina,
			List<ReplanReason> codes, String reasonText, OffsetDateTime currentTime, GeoPointDto currentPoint) {
		return new ReplanContext(scenario.base(), session, stamina, codes, reasonText, currentTime, currentPoint);
	}

	public static ReplanContext context(EditScenario scenario, SessionCondition session, List<ReplanReason> codes,
			OffsetDateTime currentTime) {
		return context(scenario, session, null, codes, null, currentTime, CURRENT_POINT);
	}

	/** 같은 일정에서 출발·귀가 정보(timing)만 비운 사본. */
	public static JourneyEditBase withoutTiming(JourneyEditBase base) {
		JourneyResponseDto journey = base.journey();
		JourneyResponseDto stripped = new JourneyResponseDto(journey.journeyId(), journey.title(), journey.region(),
				journey.status(), journey.durationType(), journey.transport(), journey.startDate(), journey.items(),
				journey.origin(), null, journey.segments(), journey.routeEstimated(), journey.reasonStatus(),
				journey.memo(), journey.mapRoute(), journey.createdAt(), journey.updatedAt());
		return new JourneyEditBase(stripped, base.sessionId());
	}

	/** 같은 일정에서 교통수단만 바꾼 사본(null 가능). */
	public static JourneyEditBase withTransport(JourneyEditBase base, TransportType transport) {
		JourneyResponseDto journey = base.journey();
		JourneyResponseDto changed = new JourneyResponseDto(journey.journeyId(), journey.title(), journey.region(),
				journey.status(), journey.durationType(), transport, journey.startDate(), journey.items(),
				journey.origin(), journey.timing(), journey.segments(), journey.routeEstimated(),
				journey.reasonStatus(), journey.memo(), journey.mapRoute(), journey.createdAt(), journey.updatedAt());
		return new JourneyEditBase(changed, base.sessionId());
	}

	// ---- 엔진 ----

	public static JourneyEngine realEngine() {
		return new JourneyEngine(new FakeRatingWeightProvider(), new StayTimePolicy(StayTimeProperties.defaults()));
	}

	// ---- 스크립트한 엔진 결과(목 엔진용) ----

	public static TimelineSlotDto slotOf(int seqNo, PlaceCandidateDto place, String arrival, String departure,
			Integer travelToNextMin, boolean travelEstimated) {
		int stay = (int) java.time.Duration.between(at(arrival), at(departure)).toMinutes();
		return new TimelineSlotDto(seqNo, place.placeType(), place.placeRefId(), place.name(), place.category(),
				place.point(), at(arrival), at(departure), stay, travelToNextMin, travelEstimated, place.source(),
				place.sourceUrl());
	}

	/** 시작 start, 출발 이동 10분(추정 아님), 귀가 12분(추정), 귀가 도착 = 마지막 출발 + 12. */
	public static TimelineDto timelineOf(String start, TimelineSlotDto... slots) {
		TimelineSlotDto last = slots[slots.length - 1];
		return new TimelineDto(at(start), 10, false, List.of(slots), 12, true, last.departure().plusMinutes(12));
	}
}
