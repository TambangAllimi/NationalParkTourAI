package com.npjourney.journey.integration;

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
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.edit.WorkingItem;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.user.entity.AppUser;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * edit 슬라이스 테스트 공용 픽스처(Handoff 6.0 EditFixtures). 하나의 시나리오 정의에서 (a) Spring 없는 단위 테스트용
 * 엔티티·DTO, (b) 통합 테스트용 DB 행, (c) 같은 구간 표를 쓰는 이동시간 행렬을 모두 만들어 값이 어긋나지 않게 한다.
 *
 * <p>구간 표({@link #leg}): 노드 0 = 출발지, 노드 n = 장소 n(1~9). 출발지↔n 은 {@code 10 + 5n} 분, 장소 a↔b 는
 * {@code 6 + 4|a-b|} 분(인접 10분)이고 {@code (a+b)} 가 짝수인 구간은 근사치(estimated)다. 결정적이라 테스트가 기대값을
 * 같은 함수로 계산한다. 시각은 모두 +09:00, 휴식은 방문 쌍 사이에만 들어간다(TimeslotAssigner 와 같은 계산).
 */
public final class EditFixtures {

	public static final ZoneOffset KST = ZoneOffset.ofHours(9);
	public static final LocalDate DATE = LocalDate.of(2026, 10, 17);
	public static final OffsetDateTime DEPARTURE = OffsetDateTime.of(DATE, LocalTime.of(8, 0), KST);
	public static final GeoPointDto ORIGIN = new GeoPointDto(35.847, 127.13);
	public static final String ORIGIN_NAME = "전주시 덕진구";
	public static final UUID JOURNEY_ID = UUID.fromString("3f2b8c1e-5d7a-4c11-9a42-0b6d7e8f9a10");
	public static final String OWNER_ID = "user-edit";
	public static final String SESSION_ID = "session-edit";
	public static final long FIRST_ITEM_ID = 101L;
	public static final OffsetDateTime CREATED_AT = OffsetDateTime.of(2026, 10, 16, 21, 30, 0, 0, KST);

	private static final int UNKNOWN_LEG_MIN = 40;
	private static final int ORIGIN_BASE_MIN = 10;
	private static final int ORIGIN_STEP_MIN = 5;
	private static final int SPOT_BASE_MIN = 6;
	private static final int SPOT_STEP_MIN = 4;
	private static final int METERS_PER_MINUTE = 1000;

	private EditFixtures() {
	}

	// ---- 장소 ----

	/** 장소 하나. number 는 구간 표의 노드 번호이자 placeRefId 의 끝자리다. */
	public record Spot(int number, PlaceType placeType, long placeRefId, String name, PlaceCategory category,
			GeoPointDto point, DataSource source, int stayMin) {

		/** 후보 스냅샷(score 기본 0.5). */
		public PlaceCandidateDto candidate() {
			return candidate(0.5);
		}

		public PlaceCandidateDto candidate(double score) {
			return new PlaceCandidateDto(placeType, placeRefId, name, category, point, source, null, stayMin, null,
					null, null, score);
		}

		/** 이 장소에 붙는 기본 추천 이유(DONE 픽스처). */
		public String reasonText() {
			return "이유:" + name;
		}

		public String dbPlaceType() {
			return placeType.dbValue();
		}
	}

	private static Spot newSpot(int number, PlaceType type, PlaceCategory category, DataSource source, int stayMin) {
		GeoPointDto point = new GeoPointDto(Math.round((35.40 + 0.01 * number) * 10_000) / 10_000.0,
				Math.round((126.80 + 0.01 * number) * 10_000) / 10_000.0);
		return new Spot(number, type, 910_000L + number, "편집장소-" + number, category, point, source, stayMin);
	}

	private static final List<Spot> SPOTS = List.of(
			newSpot(1, PlaceType.PARK_COURSE, PlaceCategory.TRAIL, DataSource.PLAN_A_OFFICIAL, 90),
			newSpot(2, PlaceType.LOCAL_POI, PlaceCategory.FOOD, DataSource.PLAN_B_TEAM, 60),
			newSpot(3, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, DataSource.PLAN_B_PUBLIC, 40),
			newSpot(4, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, DataSource.PLAN_B_PUBLIC, 40),
			newSpot(5, PlaceType.LOCAL_POI, PlaceCategory.EXPERIENCE, DataSource.PLAN_B_TEAM, 50),
			newSpot(6, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, DataSource.PLAN_B_PUBLIC, 30),
			newSpot(7, PlaceType.LOCAL_POI, PlaceCategory.FOOD, DataSource.PLAN_B_TEAM, 45),
			newSpot(8, PlaceType.PARK_COURSE, PlaceCategory.TRAIL, DataSource.PLAN_A_OFFICIAL, 70),
			newSpot(9, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, DataSource.PLAN_B_TEAM, 35));

	/** 1~9번 장소. 1~5 는 기본 시나리오의 일정이고 6~9 는 ADD·REPLACE 대상이다. */
	public static List<Spot> spots() {
		return SPOTS;
	}

	public static Spot spot(int number) {
		return SPOTS.get(number - 1);
	}

	// ---- 구간 표 ----

	private static int nodeOf(GeoPointDto point) {
		if (ORIGIN.equals(point)) {
			return 0;
		}
		for (Spot spot : SPOTS) {
			if (spot.point().equals(point)) {
				return spot.number();
			}
		}
		return -1;
	}

	/** 구간 표의 값. 표에 없는 좌표는 40분 근사치다. */
	public static RouteResultDto leg(GeoPointDto from, GeoPointDto to) {
		int a = nodeOf(from);
		int b = nodeOf(to);
		if (a < 0 || b < 0) {
			return new RouteResultDto(UNKNOWN_LEG_MIN, UNKNOWN_LEG_MIN * METERS_PER_MINUTE, true);
		}
		int minutes = a == 0 || b == 0
				? ORIGIN_BASE_MIN + ORIGIN_STEP_MIN * Math.max(a, b)
				: SPOT_BASE_MIN + SPOT_STEP_MIN * Math.abs(a - b);
		return new RouteResultDto(minutes, minutes * METERS_PER_MINUTE, (a + b) % 2 == 0);
	}

	public static RouteResultDto leg(Spot from, Spot to) {
		return leg(from.point(), to.point());
	}

	public static RouteResultDto originLeg(Spot to) {
		return leg(ORIGIN, to.point());
	}

	public static RouteResultDto returnLeg(Spot from) {
		return leg(from.point(), ORIGIN);
	}

	/** 출발지와 1~9번 장소 사이의 모든 방향 구간을 구간 표 값으로 채운 행렬. */
	public static TravelTimeMatrix fullMatrix() {
		List<GeoPointDto> nodes = new ArrayList<>();
		nodes.add(ORIGIN);
		SPOTS.forEach(spot -> nodes.add(spot.point()));
		Map<Leg, RouteResultDto> legs = new LinkedHashMap<>();
		for (GeoPointDto from : nodes) {
			for (GeoPointDto to : nodes) {
				if (!from.equals(to)) {
					legs.put(new Leg(from, to), leg(from, to));
				}
			}
		}
		return new TravelTimeMatrix(legs);
	}

	/** 구간 하나만 값을 바꾼 {@link #fullMatrix()}. */
	public static TravelTimeMatrix fullMatrixWithLeg(GeoPointDto from, GeoPointDto to, int minutes, boolean estimated) {
		return fullMatrix().with(from, to, new RouteResultDto(minutes, minutes * METERS_PER_MINUTE, estimated));
	}

	// ---- 시나리오 ----

	public static ScenarioBuilder scenario() {
		return new ScenarioBuilder();
	}

	/** 시나리오 정의. 기본: 장소 1~5, 휴식 0, 완료 없음, 계획중, DONE·모든 항목에 이유, 소유자 {@link #OWNER_ID}. */
	public static final class ScenarioBuilder {

		private List<Integer> spotNumbers = List.of(1, 2, 3, 4, 5);
		private int restMin;
		private Set<Integer> completed = Set.of();
		private OffsetDateTime departure = DEPARTURE;
		private JourneyStatus status = JourneyStatus.PLANNING;
		private ReasonStatus reasonStatus = ReasonStatus.DONE;
		private boolean withReasons = true;
		private String ownerUserId = OWNER_ID;
		private String sessionId = SESSION_ID;

		public ScenarioBuilder spots(int... numbers) {
			this.spotNumbers = Arrays.stream(numbers).boxed().toList();
			return this;
		}

		public ScenarioBuilder restMin(int minutes) {
			this.restMin = minutes;
			return this;
		}

		/** 완료 처리할 seqNo(1부터). */
		public ScenarioBuilder completed(int... seqNos) {
			this.completed = Arrays.stream(seqNos).boxed().collect(java.util.stream.Collectors.toSet());
			return this;
		}

		public ScenarioBuilder departure(OffsetDateTime value) {
			this.departure = value;
			return this;
		}

		public ScenarioBuilder status(JourneyStatus value) {
			this.status = value;
			return this;
		}

		public ScenarioBuilder reasonStatus(ReasonStatus value) {
			this.reasonStatus = value;
			return this;
		}

		/** 모든 항목의 추천 이유를 NULL 로 둔다. */
		public ScenarioBuilder withoutReasons() {
			this.withReasons = false;
			return this;
		}

		/** null 이면 소유자 없는 Journey. */
		public ScenarioBuilder owner(String userIdOrNull) {
			this.ownerUserId = userIdOrNull;
			return this;
		}

		/** null 이면 세션 없는 Journey. */
		public ScenarioBuilder session(String sessionIdOrNull) {
			this.sessionId = sessionIdOrNull;
			return this;
		}

		public EditScenario build() {
			return new EditScenario(spotNumbers.stream().map(EditFixtures::spot).toList(), restMin, completed,
					departure, status, reasonStatus, withReasons, ownerUserId, sessionId);
		}
	}

	/** DB 에 넣은 Journey 의 식별자. */
	public record InsertedJourney(UUID journeyId, List<Long> itemIds) {

		/** seqNo(1부터) 번째 항목의 item_id. */
		public long itemId(int seqNo) {
			return itemIds.get(seqNo - 1);
		}

		public String id() {
			return journeyId.toString();
		}
	}

	/** 시나리오의 한 줄. */
	public record Row(int seqNo, Spot spot, OffsetDateTime arrival, OffsetDateTime departure, int stayMin,
			Integer travelToNextMin, boolean travelEstimated, boolean completed, String reason) {
	}

	/** 계산이 끝난 시나리오(불변). */
	public static final class EditScenario {

		private final List<Spot> spots;
		private final int restMin;
		private final Set<Integer> completed;
		private final OffsetDateTime departure;
		private final JourneyStatus status;
		private final ReasonStatus reasonStatus;
		private final boolean withReasons;
		private final String ownerUserId;
		private final String sessionId;
		private final List<Row> rows;
		private final RouteResultDto originLeg;
		private final RouteResultDto returnLeg;
		private final OffsetDateTime returnArrival;

		private EditScenario(List<Spot> spots, int restMin, Set<Integer> completed, OffsetDateTime departure,
				JourneyStatus status, ReasonStatus reasonStatus, boolean withReasons, String ownerUserId,
				String sessionId) {
			this.spots = List.copyOf(spots);
			this.restMin = restMin;
			this.completed = Set.copyOf(new LinkedHashSet<>(completed));
			this.departure = departure;
			this.status = status;
			this.reasonStatus = reasonStatus;
			this.withReasons = withReasons;
			this.ownerUserId = ownerUserId;
			this.sessionId = sessionId;
			this.originLeg = originLeg(spots.get(0));
			this.returnLeg = returnLeg(spots.get(spots.size() - 1));
			List<Row> computed = new ArrayList<>();
			OffsetDateTime cursor = departure.plusMinutes(originLeg.durationMin());
			for (int index = 0; index < spots.size(); index++) {
				Spot spot = spots.get(index);
				OffsetDateTime leaving = cursor.plusMinutes(spot.stayMin());
				RouteResultDto toNext = index + 1 < spots.size() ? leg(spot, spots.get(index + 1)) : null;
				computed.add(new Row(index + 1, spot, cursor, leaving, spot.stayMin(),
						toNext == null ? null : toNext.durationMin(), toNext != null && toNext.estimated(),
						this.completed.contains(index + 1), withReasons ? spot.reasonText() : null));
				cursor = toNext == null ? leaving : leaving.plusMinutes(toNext.durationMin()).plusMinutes(restMin);
			}
			this.rows = List.copyOf(computed);
			this.returnArrival = rows.get(rows.size() - 1).departure().plusMinutes(returnLeg.durationMin());
		}

		public List<Row> rows() {
			return rows;
		}

		public Row row(int seqNo) {
			return rows.get(seqNo - 1);
		}

		/** 단위 테스트용 itemId(101 부터 seqNo 순). */
		public long itemId(int seqNo) {
			return FIRST_ITEM_ID + seqNo - 1;
		}

		public int restMin() {
			return restMin;
		}

		public OffsetDateTime departure() {
			return departure;
		}

		public int originTravelMin() {
			return originLeg.durationMin();
		}

		public boolean originTravelEstimated() {
			return originLeg.estimated();
		}

		public int returnTravelMin() {
			return returnLeg.durationMin();
		}

		public boolean returnTravelEstimated() {
			return returnLeg.estimated();
		}

		public OffsetDateTime returnArrival() {
			return returnArrival;
		}

		public String ownerUserId() {
			return ownerUserId;
		}

		public String sessionId() {
			return sessionId;
		}

		/** 항목 id 가 {@link #itemId} 인 엔티티(저장 후 상태 흉내, 소유자·세션은 값으로만 연결). */
		public Journey toEntity() {
			AppUser owner = ownerUserId == null ? null : AppUser.createGuest(ownerUserId);
			SessionCondition session = sessionId == null || owner == null ? null
					: SessionCondition.create(sessionId, owner);
			Journey journey = Journey.create(null, null, ParkName.NAEJANGSAN, "내장산 국립공원 당일여행",
					DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, DATE);
			if (owner != null && session != null) {
				journey.assignOwner(owner, session);
			}
			else if (owner != null) {
				ReflectionTestUtils.setField(journey, "user", owner);
			}
			journey.recordDeparture(ORIGIN_NAME, new GeoPoint(ORIGIN.lat(), ORIGIN.lng()), departure,
					originLeg.durationMin(), originLeg.estimated(), returnLeg.durationMin(), returnLeg.estimated());
			journey.markReasonStatus(reasonStatus);
			ReflectionTestUtils.setField(journey, "journeyId", JOURNEY_ID);
			ReflectionTestUtils.setField(journey, "createdAt", CREATED_AT);
			ReflectionTestUtils.setField(journey, "updatedAt", CREATED_AT);
			for (Row row : rows) {
				Spot spot = row.spot();
				JourneyItem item = JourneyItem.create(row.seqNo(), new PlaceRef(spot.placeType(), spot.placeRefId()),
						spot.name(), new GeoPoint(spot.point().lat(), spot.point().lng()), spot.category(),
						new SourceInfo(spot.source(), null), AddedVia.INITIAL);
				item.schedule(row.arrival(), row.departure(), row.stayMin(), row.travelToNextMin(),
						row.travelEstimated());
				ReflectionTestUtils.setField(item, "itemId", itemId(row.seqNo()));
				if (row.completed()) {
					item.markCompleted();
				}
				if (row.reason() != null) {
					item.updateReason(row.reason());
				}
				journey.addItem(item);
			}
			advanceStatus(journey);
			return journey;
		}

		private void advanceStatus(Journey journey) {
			if (status == JourneyStatus.PLANNING) {
				return;
			}
			journey.changeStatus(JourneyStatus.IN_PROGRESS);
			if (status == JourneyStatus.COMPLETED) {
				journey.changeStatus(JourneyStatus.COMPLETED);
			}
		}

		/** 저장된 항목을 그대로 옮긴 작업 목록(모두 KEPT, key = {@link #itemId}). */
		public List<WorkingItem> working() {
			return rows.stream().map(row -> {
				Spot spot = row.spot();
				return new WorkingItem(itemId(row.seqNo()), WorkingItem.Kind.KEPT, spot.placeType(),
						spot.placeRefId(), spot.name(), spot.category(), spot.point(), spot.source(), null,
						row.stayMin(), row.completed(), row.reason(), AddedVia.INITIAL, row.arrival(),
						row.departure(), row.travelToNextMin(), row.travelEstimated());
			}).toList();
		}

		/** 마지막 완료 항목의 seqNo(없으면 0) = 완료 접두 구간의 길이. */
		public int frozenCount() {
			int frozen = 0;
			for (Row row : rows) {
				if (row.completed()) {
					frozen = row.seqNo();
				}
			}
			return frozen;
		}

		public JourneyResponseDto response() {
			return JourneyResponseDto.from(toEntity());
		}

		public JourneyEditBase base() {
			return new JourneyEditBase(response(), sessionId);
		}

		/** journey 와 항목 행을 DB 에 직접 넣는다(시각은 +09:00 오프셋 그대로, JDBC 가 순간으로 저장한다). */
		public InsertedJourney insertInto(JourneyDbFixtures fixtures) {
			JourneySpec header = new JourneySpec(ownerUserId, sessionId, ParkName.NAEJANGSAN.dbValue(),
					"내장산 국립공원 당일여행", status.dbValue(), DurationType.DAY_TRIP.dbValue(),
					TransportType.PRIVATE_CAR.dbValue(), DATE, ORIGIN_NAME, ORIGIN.lat(), ORIGIN.lng(), departure,
					originLeg.durationMin(), originLeg.estimated(), returnLeg.durationMin(), returnLeg.estimated(),
					null, reasonStatus.dbValue(), JourneyDbFixtures.CREATED_UTC, JourneyDbFixtures.UPDATED_UTC);
			UUID journeyId = fixtures.insertJourney(header);
			List<Long> itemIds = new ArrayList<>();
			for (Row row : rows) {
				Spot spot = row.spot();
				itemIds.add(fixtures.insertItem(journeyId, new ItemSpec(row.seqNo(), spot.dbPlaceType(),
						spot.placeRefId(), spot.name(), spot.point().lat(), spot.point().lng(),
						spot.category().dbValue(), row.arrival(), row.departure(), row.stayMin(),
						row.travelToNextMin(), row.travelEstimated(), row.completed(), row.reason(),
						spot.source().dbValue(), null)));
			}
			return new InsertedJourney(journeyId, List.copyOf(itemIds));
		}
	}
}
