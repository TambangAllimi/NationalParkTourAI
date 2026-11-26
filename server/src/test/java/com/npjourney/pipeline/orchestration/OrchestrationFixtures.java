package com.npjourney.pipeline.orchestration;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEndpointDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.RouteSegmentDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.fake.FakeCandidateSearch;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.entity.SessionCondition;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.mockito.AdditionalAnswers;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * orchestration 슬라이스 테스트 공용 픽스처(Handoff 6.0). 팩토리는 호출마다 새 인스턴스를 만든다.
 * 다른 패키지(journey.*)의 테스트도 쓰므로 public 이다.
 */
public final class OrchestrationFixtures {

	/** 후보 없음·빈 타임라인 거절의 오류 코드. 최종 코드(NO_CANDIDATE_FOUND) 교체 시 이 상수 한 곳만 바꾼다(Handoff 2.9). */
	public static final ErrorCode NO_CANDIDATE_CODE = ErrorCode.INVALID_REQUEST;

	public static final String LAZY_ACCESS_MESSAGE = "LAZY 접근 금지";
	public static final ZoneOffset KST = ZoneOffset.ofHours(9);
	public static final String USER_ID = "user-a";
	public static final String SESSION_ID = "session-1";
	public static final LocalDate DATE = LocalDate.of(2026, 10, 17);
	public static final String ORIGIN_NAME = "전주시 덕진구";
	public static final GeoPointDto JEONJU = new GeoPointDto(35.847, 127.13);
	public static final LocalTime START = LocalTime.of(8, 0);
	public static final LocalTime END = LocalTime.of(18, 0);
	public static final UUID JOURNEY_ID = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");
	public static final OffsetDateTime CREATED_AT = OffsetDateTime.of(2026, 10, 16, 21, 30, 0, 0, KST);

	private OrchestrationFixtures() {
	}

	// ---- 시간 ----

	/** DATE(2026-10-17) 의 HH:mm (+09:00). */
	public static OffsetDateTime kst(String hhmm) {
		return OffsetDateTime.of(DATE, LocalTime.parse(hhmm), KST);
	}

	public static ScheduleWindow window() {
		return new ScheduleWindow(DATE, kst("08:00"), kst("18:00"));
	}

	public static Clock clockAt(String isoInstant) {
		return Clock.fixed(Instant.parse(isoInstant), ZoneOffset.UTC);
	}

	// ---- 세션 ----

	/** S_FULL 과 같은 값(NAEJANGSAN, 2026-10-17, 당일, 전주시 덕진구 (35.847, 127.13), 08:00~18:00, 자차, 보통, 부모님). */
	public static SessionBuilder session() {
		return new SessionBuilder().region(ParkName.NAEJANGSAN).date(DATE).durationType(DurationType.DAY_TRIP)
				.departurePoint(ORIGIN_NAME).departure(JEONJU.lat(), JEONJU.lng()).times(START, END)
				.transport(TransportType.PRIVATE_CAR).walkLevel(WalkLevel.NORMAL).companion("부모님");
	}

	/** 모든 조건이 null 인 세션. */
	public static SessionBuilder emptySession() {
		return new SessionBuilder();
	}

	/** user·theme(LAZY) 접근 시 AssertionError 를 던지고, 나머지 getter 는 real 에 위임하는 세션. */
	public static SessionCondition tripwire(SessionCondition real) {
		SessionCondition session = mock(SessionCondition.class,
				withSettings().defaultAnswer(AdditionalAnswers.delegatesTo(real)));
		doThrow(new AssertionError(LAZY_ACCESS_MESSAGE)).when(session).getUser();
		doThrow(new AssertionError(LAZY_ACCESS_MESSAGE)).when(session).getTheme();
		return session;
	}

	/** 세션 엔티티 조립용 빌더(restLevel 은 폼에 없어 리플렉션으로 넣는다 — Handoff 6.0). */
	public static final class SessionBuilder {

		private ParkName region;
		private String companion;
		private LocalDate date;
		private DurationType durationType;
		private String departurePoint;
		private Double departureLat;
		private Double departureLng;
		private LocalTime availableTimeStart;
		private LocalTime availableTimeEnd;
		private TransportType transport;
		private WalkLevel walkLevel;
		private RestLevel restLevel;

		public SessionBuilder region(ParkName value) {
			this.region = value;
			return this;
		}

		public SessionBuilder companion(String value) {
			this.companion = value;
			return this;
		}

		public SessionBuilder date(LocalDate value) {
			this.date = value;
			return this;
		}

		public SessionBuilder durationType(DurationType value) {
			this.durationType = value;
			return this;
		}

		public SessionBuilder departurePoint(String value) {
			this.departurePoint = value;
			return this;
		}

		public SessionBuilder departure(Double lat, Double lng) {
			this.departureLat = lat;
			this.departureLng = lng;
			return this;
		}

		public SessionBuilder times(LocalTime start, LocalTime end) {
			this.availableTimeStart = start;
			this.availableTimeEnd = end;
			return this;
		}

		public SessionBuilder transport(TransportType value) {
			this.transport = value;
			return this;
		}

		public SessionBuilder walkLevel(WalkLevel value) {
			this.walkLevel = value;
			return this;
		}

		public SessionBuilder restLevel(RestLevel value) {
			this.restLevel = value;
			return this;
		}

		public SessionCondition build() {
			SessionCondition session = SessionCondition.create(SESSION_ID, null);
			session.applyForm(new SessionConditionRequestDto(null, region, null, companion, null, date, durationType,
					departurePoint, departureLat, departureLng, availableTimeStart, availableTimeEnd, transport,
					walkLevel), null);
			ReflectionTestUtils.setField(session, "restLevel", restLevel);
			return session;
		}
	}

	// ---- 후보 · 입력 ----

	/** Fake CandidateSearch 가 돌려주는 권역 샘플 3곳(TRAIL, FOOD, SIGHTSEEING 순). */
	public static List<PlaceCandidateDto> fakeCandidates(ParkName region) {
		return new FakeCandidateSearch().search(session().region(region).build()).candidates();
	}

	public static CandidateSetDto candidateSet(ParkName region) {
		return new CandidateSetDto(fakeCandidates(region), RelaxationStage.ALL_CONDITIONS, List.of());
	}

	public static PlanInputDto planInput(TransportType transport) {
		return new PlanInputDto(fakeCandidates(ParkName.NAEJANGSAN), JEONJU, kst("08:00"), kst("18:00"), null, null,
				transport, WalkLevel.NORMAL, null, null, null);
	}

	/** J 그룹 공통 plan: originName 전주시 덕진구, origin (35.847,127.13), transport 는 인자(세션 값과 다르게 쓴다). */
	public static AssembledPlanInput plan(TransportType transport) {
		return new AssembledPlanInput(planInput(transport), ORIGIN_NAME);
	}

	// ---- 타임라인 (Handoff 6.9 공통 Given) ----

	private static final GeoPointDto TRAIL_POINT = new GeoPointDto(35.489, 126.889);
	private static final GeoPointDto FOOD_POINT = new GeoPointDto(35.5, 126.88);
	private static final GeoPointDto VIEW_POINT = new GeoPointDto(35.485, 126.895);

	/** departure 08:00, 출발 이동 70분(추정 아님), 슬롯 3개, 귀가 60분(추정), returnArrival 13:50. */
	public static TimelineDto timeline() {
		return new TimelineDto(kst("08:00"), 70, false, slots(), 60, true, kst("13:50"));
	}

	public static List<TimelineSlotDto> slots() {
		return List.of(
				new TimelineSlotDto(1, PlaceType.PARK_COURSE, 900001L, "내장산 단풍길 탐방로(샘플)", PlaceCategory.TRAIL,
						TRAIL_POINT, kst("09:10"), kst("10:40"), 90, 5, true, DataSource.PLAN_A_OFFICIAL,
						"https://www.knps.or.kr"),
				new TimelineSlotDto(2, PlaceType.LOCAL_POI, 900002L, "정읍 한식당(샘플)", PlaceCategory.FOOD, FOOD_POINT,
						kst("10:45"), kst("11:45"), 60, 25, false, DataSource.PLAN_B_TEAM, null),
				new TimelineSlotDto(3, PlaceType.LOCAL_POI, 900003L, "내장호 전망대(샘플)", PlaceCategory.SIGHTSEEING,
						VIEW_POINT, kst("12:10"), kst("12:50"), 40, null, false, null, null));
	}

	public static TimelineDto timelineWith(List<TimelineSlotDto> slots) {
		return new TimelineDto(kst("08:00"), 70, false, slots, 60, true, kst("13:50"));
	}

	// ---- 저장된 Journey (DTO 변환 입력) ----

	/** J 그룹 데이터의 Journey. id·createdAt·updatedAt·itemId 는 리플렉션으로 채운다(저장 후 상태 흉내). */
	public static Journey storedJourney() {
		return storedJourney(false, true, true, false, false);
	}

	public static Journey storedJourney(boolean originEstimated, boolean returnEstimated, boolean item1Estimated,
			boolean item2Estimated, boolean item3Estimated) {
		Journey journey = headerOnly(originEstimated, returnEstimated);
		journey.addItem(item(1, 101L, kst("09:10"), kst("10:40"), 90, 5, item1Estimated, PlaceType.PARK_COURSE,
				900001L, "내장산 단풍길 탐방로(샘플)", PlaceCategory.TRAIL, TRAIL_POINT,
				new SourceInfo(DataSource.PLAN_A_OFFICIAL, "https://www.knps.or.kr")));
		journey.addItem(item(2, 102L, kst("10:45"), kst("11:45"), 60, 25, item2Estimated, PlaceType.LOCAL_POI,
				900002L, "정읍 한식당(샘플)", PlaceCategory.FOOD, FOOD_POINT, new SourceInfo(DataSource.PLAN_B_TEAM, null)));
		journey.addItem(item(3, 103L, kst("12:10"), kst("12:50"), 40, null, item3Estimated, PlaceType.LOCAL_POI,
				900003L, "내장호 전망대(샘플)", PlaceCategory.SIGHTSEEING, VIEW_POINT, null));
		return journey;
	}

	/** 항목이 없는 Journey. */
	public static Journey headerOnly(boolean originEstimated, boolean returnEstimated) {
		Journey journey = Journey.create(null, null, ParkName.NAEJANGSAN, "내장산 국립공원 당일여행",
				DurationType.DAY_TRIP, TransportType.PUBLIC_TRANSPORT, DATE);
		journey.recordDeparture(ORIGIN_NAME, new GeoPoint(JEONJU.lat(), JEONJU.lng()), kst("08:00"), 70,
				originEstimated, 60, returnEstimated);
		journey.markReasonStatus(ReasonStatus.PENDING);
		ReflectionTestUtils.setField(journey, "journeyId", JOURNEY_ID);
		ReflectionTestUtils.setField(journey, "createdAt", CREATED_AT);
		ReflectionTestUtils.setField(journey, "updatedAt", CREATED_AT);
		return journey;
	}

	public static JourneyItem item(int seqNo, Long itemId, OffsetDateTime arrival, OffsetDateTime departure,
			int stayMin, Integer travelToNext, boolean estimated, PlaceType placeType, Long placeRefId, String name,
			PlaceCategory category, GeoPointDto point, SourceInfo sourceInfo) {
		JourneyItem item = JourneyItem.create(seqNo, new PlaceRef(placeType, placeRefId), name,
				new GeoPoint(point.lat(), point.lng()), category, sourceInfo, AddedVia.INITIAL);
		item.schedule(arrival, departure, stayMin, travelToNext, estimated);
		ReflectionTestUtils.setField(item, "itemId", itemId);
		return item;
	}

	/** 같은 Journey 를 항목 seqNo 역순으로 붙인 사본(정렬 검증용). */
	public static Journey storedJourneyWithItemsReversed() {
		Journey ordered = storedJourney();
		Journey reversed = headerOnly(false, true);
		List<JourneyItem> items = new ArrayList<>(ordered.getItems());
		for (int index = items.size() - 1; index >= 0; index--) {
			JourneyItem source = items.get(index);
			reversed.addItem(item(source.getSeqNo(), source.getItemId(), source.getArrivalTime(),
					source.getDepartureTime(), source.getDurationMin(), source.getTravelTimeToNextMin(),
					source.isTravelEstimated(), source.getPlaceRef().getPlaceType(), source.getPlaceRef().getPlaceRefId(),
					source.getPlaceName(), source.getCategory(),
					new GeoPointDto(source.getPoint().getLat(), source.getPoint().getLng()), source.getSourceInfo()));
		}
		return reversed;
	}

	// ---- 응답 DTO (계약 journey.create.json 201 예시와 같은 값) ----

	public static JourneyResponseDto contractLikeResponse() {
		List<JourneyItemResponseDto> items = List.of(
				new JourneyItemResponseDto(101L, 1, PlaceType.PARK_COURSE, 900001L, "내장산 단풍길 탐방로(샘플)",
						PlaceCategory.TRAIL, 35.489, 126.889, kst("09:09"), kst("10:39"), 90, 3, true, false, null,
						DataSource.PLAN_A_OFFICIAL, null, AddedVia.INITIAL),
				new JourneyItemResponseDto(102L, 2, PlaceType.LOCAL_POI, 900002L, "정읍 한식당(샘플)",
						PlaceCategory.FOOD, 35.5, 126.88, kst("10:42"), kst("11:42"), 60, 4, true, false, null,
						DataSource.PLAN_B_TEAM, null, AddedVia.INITIAL),
				new JourneyItemResponseDto(103L, 3, PlaceType.LOCAL_POI, 900003L, "내장호 전망대(샘플)",
						PlaceCategory.SIGHTSEEING, 35.485, 126.895, kst("11:46"), kst("12:26"), 40, null, false, false,
						null, DataSource.PLAN_B_PUBLIC, null, AddedVia.INITIAL));
		return new JourneyResponseDto(JOURNEY_ID, "내장산 국립공원 당일여행", ParkName.NAEJANGSAN, JourneyStatus.PLANNING,
				DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, DATE, items,
				new JourneyEndpointDto(ORIGIN_NAME, JEONJU),
				new JourneyTimingDto(kst("08:00"), 69, true, 69, true, kst("13:35")),
				List.of(new RouteSegmentDto(0, 1, 69, true), new RouteSegmentDto(1, 2, 3, true),
						new RouteSegmentDto(2, 3, 4, true)),
				true, ReasonStatus.PENDING, null,
				List.of(JEONJU, new GeoPointDto(35.489, 126.889), new GeoPointDto(35.5, 126.88),
						new GeoPointDto(35.485, 126.895)),
				CREATED_AT, CREATED_AT);
	}

	// ---- 비교용 지문 ----

	/** 엔티티는 equals 가 없으므로 id·시각(createdAt/updatedAt)을 뺀 모든 필드를 문자열로 이어 비교한다. */
	public static String fingerprint(Journey journey) {
		StringBuilder text = new StringBuilder();
		text.append(journey.getRegion()).append('|').append(journey.getTitle()).append('|')
				.append(journey.getStatus()).append('|').append(journey.getDurationType()).append('|')
				.append(journey.getTransport()).append('|').append(journey.getStartDate()).append('|')
				.append(journey.getOriginName()).append('|').append(pointText(journey.getOrigin())).append('|')
				.append(journey.getDepartureTime()).append('|').append(journey.getOriginTravelMin()).append('|')
				.append(journey.isOriginTravelEstimated()).append('|').append(journey.getReturnTravelMin()).append('|')
				.append(journey.isReturnTravelEstimated()).append('|').append(journey.getMemo()).append('|')
				.append(journey.getReasonStatus()).append('|').append(journey.getUser()).append('|')
				.append(journey.getSession());
		for (JourneyItem item : journey.getItems()) {
			text.append("\n").append(item.getSeqNo()).append('|').append(item.getPlaceRef().getPlaceType()).append('|')
					.append(item.getPlaceRef().getPlaceRefId()).append('|').append(item.getPlaceName()).append('|')
					.append(pointText(item.getPoint())).append('|').append(item.getCategory()).append('|')
					.append(item.getArrivalTime()).append('|').append(item.getDepartureTime()).append('|')
					.append(item.getDurationMin()).append('|').append(item.getTravelTimeToNextMin()).append('|')
					.append(item.isTravelEstimated()).append('|').append(item.isCompleted()).append('|')
					.append(item.getRecommendReason()).append('|').append(sourceText(item.getSourceInfo())).append('|')
					.append(item.getAddedVia());
		}
		return text.toString();
	}

	private static String pointText(GeoPoint point) {
		return point == null ? "null" : point.getLat() + "," + point.getLng();
	}

	private static String sourceText(SourceInfo source) {
		return source == null ? "null" : source.getSource() + "," + source.getSourceUrl();
	}
}
