package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.ScenarioBuilder;
import com.npjourney.journey.replan.ReplanFixtures;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.fake.FakeTravelTimeService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 재계획(EDT-05·06) 통합 테스트 공통 설정. 편집 통합 지원({@link JourneyEditIntegrationSupport})에 Step A' 스텁
 * ({@link ReplanIntegrationStubs}), 요청 빌더, 후보 표, 응답 비교 도우미를 더한다.
 *
 * <p>환경: Testcontainers PostgreSQL + fake 프로필. 이동시간은 {@link #newReplanCase} 가 구간 표를 풀어 Fake(Haversine,
 * 자차 40km/h·대중교통 20km/h)를 그대로 쓰므로 PREFER_TRANSIT 가 이동시간에 실제로 반영된다. 후보는
 * {@link #usePool} 로 지정하며 좌표는 현재 위치({@link #CURRENT}) 근처({@link #near})라 이동이 수 분이다. 일정은
 * {@link EditFixtures} 시나리오(2026-10-17 08:00 출발, 장소 1~5)이며 마지막 동결 항목을 2번으로 둘 때 그 출발은 10:55 다.
 * 테스트 클래스에는 @Transactional 을 붙이지 않고 Clock 빈을 덮어쓰지 않는다.
 */
@Import(ReplanIntegrationStubs.class)
public abstract class ReplanIntegrationSupport extends JourneyEditIntegrationSupport {

	protected static final ZoneOffset KST_OFFSET = EditFixtures.KST;
	/** 요청의 현재 위치. 후보·출발지와 겹치지 않는 값이라 로그·스냅샷 노출 검사에도 쓴다. */
	protected static final GeoPointDto CURRENT = new GeoPointDto(35.8123, 127.1456);
	protected static final String DEFAULT_TIME = "2026-10-17T09:00:00+09:00";
	protected static final String LATE_TIME = "2026-10-17T11:10:00+09:00";

	protected static final String MSG_NO_REASON = ReplanFixtures.MSG_NO_REASON;
	protected static final String MSG_UNAVAILABLE = ReplanFixtures.MSG_UNAVAILABLE;
	protected static final String MSG_NO_TIMING = ReplanFixtures.MSG_NO_TIMING;
	protected static final String MSG_OTHER_DATE = ReplanFixtures.MSG_OTHER_DATE;
	protected static final String MSG_BEFORE_FROZEN = ReplanFixtures.MSG_BEFORE_FROZEN;
	protected static final String MSG_NOT_UNDERSTOOD = ReplanFixtures.MSG_NOT_UNDERSTOOD;
	protected static final String MSG_NO_CANDIDATE = ReplanFixtures.MSG_NO_CANDIDATE;
	protected static final String MSG_NO_FIT = ReplanFixtures.MSG_NO_FIT;
	protected static final String MSG_CLOSED = "종료된 여행은 수정할 수 없습니다.";
	protected static final String MSG_CONFLICT = "다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.";

	protected static final String TEXT_REDUCE_WALK = ReplanFixtures.TEXT_REDUCE_WALK;
	protected static final String TEXT_ADD_REST = ReplanFixtures.TEXT_ADD_REST;
	protected static final String TEXT_PREFER_TRANSIT = ReplanFixtures.TEXT_PREFER_TRANSIT;
	protected static final String TEXT_DELAY = ReplanFixtures.TEXT_DELAY;
	protected static final String TEXT_WEATHER = ReplanFixtures.TEXT_WEATHER;

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final double COORDINATE_SCALE = 10_000.0;

	@Autowired
	protected ReplanIntegrationStubs.ReplanConditionExtraction conditionExtraction;

	@BeforeEach
	void resetReplanStubs() {
		conditionExtraction.reset();
	}

	// =====================================================================
	// 요청
	// =====================================================================

	/** 재계획 요청 본문(제안·확정 공통). codes 가 null 이면 reasonCodes 키를 보내지 않는다. */
	protected record Req(List<String> codes, String text, String time, Double lat, Double lng) {

		static Req of(ReplanReason... reasons) {
			return new Req(Arrays.stream(reasons).map(Enum::name).toList(), null, DEFAULT_TIME, CURRENT.lat(),
					CURRENT.lng());
		}

		static Req ofNames(String... names) {
			return new Req(List.of(names), null, DEFAULT_TIME, CURRENT.lat(), CURRENT.lng());
		}

		static Req textOnly(String text) {
			return new Req(null, text, DEFAULT_TIME, CURRENT.lat(), CURRENT.lng());
		}

		Req withText(String value) {
			return new Req(codes, value, time, lat, lng);
		}

		Req withCodes(ReplanReason... reasons) {
			return new Req(Arrays.stream(reasons).map(Enum::name).toList(), text, time, lat, lng);
		}

		/** 일정 날짜(2026-10-17)의 HH:mm(+09:00). */
		Req at(String hhmm) {
			return new Req(codes, text, "2026-10-17T" + hhmm + ":00+09:00", lat, lng);
		}

		Req atIso(String iso) {
			return new Req(codes, text, iso, lat, lng);
		}

		Req from(GeoPointDto point) {
			return new Req(codes, text, time, point.lat(), point.lng());
		}

		String json() {
			Map<String, Object> body = new LinkedHashMap<>();
			if (codes != null) {
				body.put("reasonCodes", codes);
			}
			if (text != null) {
				body.put("reasonText", text);
			}
			body.put("currentTime", time);
			body.put("currentLat", lat);
			body.put("currentLng", lng);
			return JSON.writeValueAsString(body);
		}
	}

	protected MvcResult callPropose(String tokenOrNull, String journeyId, String body) throws Exception {
		return mockMvc.perform(withToken(post(JOURNEYS_URL + "/" + journeyId + "/replan"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected MvcResult callConfirm(String tokenOrNull, String journeyId, String body) throws Exception {
		return mockMvc.perform(withToken(post(JOURNEYS_URL + "/" + journeyId + "/replan/confirm"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected MvcResult propose(EditCase editCase, Req request) throws Exception {
		return callPropose(editCase.token(), editCase.id(), request.json());
	}

	protected MvcResult confirm(EditCase editCase, Req request) throws Exception {
		return callConfirm(editCase.token(), editCase.id(), request.json());
	}

	/** 제안 200 의 data. */
	protected JsonNode proposed(EditCase editCase, Req request) throws Exception {
		return ApiJson.successData(propose(editCase, request), 200);
	}

	/** 확정 200 의 data. */
	protected JsonNode confirmed(EditCase editCase, Req request) throws Exception {
		return ApiJson.successData(confirm(editCase, request), 200);
	}

	// =====================================================================
	// 시나리오·후보 표
	// =====================================================================

	/** 보행 보통·휴식 없음(0분)·08:00~18:00 세션. restMin 이 0 이라 ADD_REST 효과를 볼 수 있다. */
	protected static SessionRow plainSession() {
		return withRestLevel(SessionRow.full(), null);
	}

	protected static SessionRow withRestLevel(SessionRow row, String restLevelDbValueOrNull) {
		return new SessionRow(row.region(), row.companion(), row.date(), row.durationType(), row.departurePoint(),
				row.lat(), row.lng(), row.start(), row.end(), row.transport(), row.walkLevel(), restLevelDbValueOrNull);
	}

	/** 새 사용자·세션·시나리오 Journey 를 만들고 이동시간을 Fake 로 되돌린다(후보는 기본 Fake). */
	protected EditCase newReplanCase(ScenarioBuilder builder) throws Exception {
		return newReplanCase(builder, plainSession());
	}

	protected EditCase newReplanCase(ScenarioBuilder builder, SessionRow session) throws Exception {
		EditCase editCase = newEditCase(builder, session);
		travelTimeService.reset();
		return editCase;
	}

	/** 완료 항목이 없는 기본 일정(전체 재계획). */
	protected EditCase newFullCase() throws Exception {
		return newReplanCase(EditFixtures.scenario());
	}

	/** 1·2번 완료(마지막 동결 항목 2번, 출발 10:55) 일정. */
	protected EditCase newFrozenCase() throws Exception {
		return newReplanCase(EditFixtures.scenario().completed(1, 2));
	}

	/** 후보 검색이 항상 이 목록을 돌려주게 한다. */
	protected void usePool(List<PlaceCandidateDto> pool) {
		List<PlaceCandidateDto> fixed = List.copyOf(pool);
		candidateSearch.respondWith(condition -> new CandidateSetDto(fixed,
				fixed.isEmpty() ? RelaxationStage.THEME_FALLBACK : RelaxationStage.ALL_CONDITIONS, List.of()));
	}

	/** 현재 위치 근처의 n 번 좌표(출발지·EditFixtures 구간 표 좌표와 겹치지 않는다). */
	protected static GeoPointDto near(int number) {
		return new GeoPointDto(Math.round((35.81 + 0.01 * number) * COORDINATE_SCALE) / COORDINATE_SCALE,
				Math.round((127.12 + 0.01 * number) * COORDINATE_SCALE) / COORDINATE_SCALE);
	}

	private static PlaceCandidateDto candidate(long refId, PlaceType type, PlaceCategory category,
			Difficulty difficulty, double score, Integer stayMin, Integer durationMin, int pointNumber) {
		DataSource source = type == PlaceType.PARK_COURSE ? DataSource.PLAN_A_OFFICIAL : DataSource.PLAN_B_TEAM;
		return new PlaceCandidateDto(type, refId, "후보-" + refId, category, near(pointNumber), source, null, stayMin,
				difficulty, durationMin, null, score);
	}

	/** 코스 TRAIL, 난이도 NORMAL, 점수 높음(기본 선택). */
	protected static PlaceCandidateDto trailNormal() {
		return candidate(ReplanFixtures.TRAIL_N_ID, PlaceType.PARK_COURSE, PlaceCategory.TRAIL, Difficulty.NORMAL, 0.9,
				null, 90, 1);
	}

	/** 코스 TRAIL, 난이도 EASY, 점수 낮음. */
	protected static PlaceCandidateDto trailEasy() {
		return candidate(ReplanFixtures.TRAIL_E_ID, PlaceType.PARK_COURSE, PlaceCategory.TRAIL, Difficulty.EASY, 0.5,
				null, 60, 2);
	}

	protected static PlaceCandidateDto food() {
		return candidate(ReplanFixtures.FOOD_ID, PlaceType.LOCAL_POI, PlaceCategory.FOOD, null, 0.8, 60, null, 3);
	}

	protected static PlaceCandidateDto sight() {
		return candidate(ReplanFixtures.SIGHT_ID, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, null, 0.7, 40, null, 4);
	}

	protected static PlaceCandidateDto sightAlt() {
		return candidate(ReplanFixtures.SIGHT_ALT_ID, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, null, 0.5, 40,
				null, 6);
	}

	protected static PlaceCandidateDto experience() {
		return candidate(ReplanFixtures.EXPERIENCE_ID, PlaceType.LOCAL_POI, PlaceCategory.EXPERIENCE, null, 0.6, 50,
				null, 5);
	}

	/** 전체 재계획용 풍부한 풀: [TRAIL_N, TRAIL_E, FOOD, SIGHT, EXPERIENCE]. */
	protected static List<PlaceCandidateDto> richPool() {
		return List.of(trailNormal(), trailEasy(), food(), sight(), experience());
	}

	/** 완료한 1·2번 장소(점수 높음)가 섞인 풀. 새 후보는 SIGHT·EXPERIENCE·SIGHT_ALT. */
	protected static List<PlaceCandidateDto> poolWithFrozenPlaces() {
		return List.of(EditFixtures.spot(1).candidate(0.95), EditFixtures.spot(2).candidate(0.9), sight(), experience(),
				sightAlt());
	}

	/** 새 구간에 올 수 있는 후보만(동결 장소 없음): [SIGHT, EXPERIENCE, SIGHT_ALT, FOOD]. */
	protected static List<PlaceCandidateDto> freshPool() {
		return List.of(sight(), experience(), sightAlt(), food());
	}

	protected static List<Long> refIdsOf(List<PlaceCandidateDto> candidates) {
		return candidates.stream().map(PlaceCandidateDto::placeRefId).toList();
	}

	// =====================================================================
	// Fake 이동시간 기대값
	// =====================================================================

	/** FakeTravelTimeService 의 구간 값(분). 호출 인자·기대 시각 계산용이다. */
	protected static int fakeLegMin(GeoPointDto from, GeoPointDto to, TransportType transport) {
		PlaceCandidateDto target = new PlaceCandidateDto(PlaceType.LOCAL_POI, 1L, "대상", PlaceCategory.SIGHTSEEING, to,
				DataSource.PLAN_B_TEAM, null, 30, null, null, null, 0.5);
		return new FakeTravelTimeService().buildMatrix(from, List.of(target), transport).get(from, to).orElseThrow()
				.durationMin();
	}

	protected static boolean fakeLegEstimated(GeoPointDto from, GeoPointDto to, TransportType transport) {
		PlaceCandidateDto target = new PlaceCandidateDto(PlaceType.LOCAL_POI, 1L, "대상", PlaceCategory.SIGHTSEEING, to,
				DataSource.PLAN_B_TEAM, null, 30, null, null, null, 0.5);
		return new FakeTravelTimeService().buildMatrix(from, List.of(target), transport).get(from, to).orElseThrow()
				.estimated();
	}

	// =====================================================================
	// JSON 읽기 도우미
	// =====================================================================

	protected static List<JsonNode> listOf(JsonNode array) {
		List<JsonNode> nodes = new ArrayList<>();
		array.forEach(nodes::add);
		return nodes;
	}

	protected static List<Long> refIds(JsonNode items) {
		return listOf(items).stream().map(item -> item.get("placeRefId").longValue()).toList();
	}

	protected static List<String> categories(JsonNode items) {
		return listOf(items).stream().map(item -> item.get("category").stringValue()).toList();
	}

	protected static List<Long> itemIds(JsonNode items) {
		return listOf(items).stream().map(item -> item.get("itemId").longValue()).toList();
	}

	protected static List<String> codesOf(JsonNode array) {
		return listOf(array).stream().map(JsonNode::stringValue).toList();
	}

	/** 앞 항목 출발 → 다음 항목 도착 사이 분에서 앞 항목의 이동 분을 뺀 값(휴식, 연결 지점에서는 대기·지연). */
	protected static long gapMinutes(JsonNode previous, JsonNode next) {
		return Duration.between(instantOf(previous.get("departureTime")), instantOf(next.get("arrivalTime")))
				.toMinutes() - previous.get("travelTimeToNextMin").intValue();
	}

	protected static OffsetDateTime time(String hhmm) {
		return OffsetDateTime.of(EditFixtures.DATE, LocalTime.parse(hhmm), KST_OFFSET);
	}

	protected static Instant instantAt(String hhmm) {
		return time(hhmm).toInstant();
	}

	/** 새 구간의 항목들(itemId 가 null 이거나 addedVia=REPLAN). 제안 after 와 확정 items 에 모두 쓴다. */
	protected static List<JsonNode> replannedItems(JsonNode items) {
		return listOf(items).stream().filter(item -> "REPLAN".equals(item.get("addedVia").stringValue())).toList();
	}

	/** 새 구간 항목들(addedVia=REPLAN)의 itemId. 확정 응답과 제안 이후의 DB 행에만 값이 있다. */
	protected static List<Long> newItemIds(JsonNode items) {
		return replannedItems(items).stream().map(item -> item.get("itemId").longValue()).toList();
	}

	/** 항목 목록의 탐방 시간(체류 합 + 항목 사이 이동 합, 마지막 이동 제외). */
	protected static int tourMinutes(List<JsonNode> items) {
		int total = 0;
		for (int index = 0; index < items.size(); index++) {
			total += items.get(index).get("durationMin").intValue();
			if (index + 1 < items.size()) {
				total += items.get(index).get("travelTimeToNextMin").intValue();
			}
		}
		return total;
	}

	// =====================================================================
	// 비교·단언 도우미
	// =====================================================================

	/** 사유 없는 DELAY 단독(기준선) 결과의 after items. */
	protected JsonNode baselineAfter(EditCase editCase, Req request) throws Exception {
		return proposed(editCase, request.withCodes(ReplanReason.DELAY).withText(null)).get("after");
	}

	/**
	 * 제안 data 와 확정 data 가 Handoff 6.0 의 비교 규칙으로 같다: (seqNo, placeType, placeRefId, 시각, durationMin,
	 * travelTimeToNextMin, travelEstimated, completed, addedVia) 와 동결 항목의 itemId·recommendReason 이 같고 새 항목은
	 * itemId 만 제외하고 같다. afterTiming 6값 == 확정 timing 6값.
	 */
	protected static void assertConfirmEqualsProposal(JsonNode proposal, JsonNode confirmed) {
		JsonNode after = proposal.get("after");
		JsonNode items = confirmed.get("items");
		assertThat(items.size()).as("확정 items 길이 == 제안 after 길이").isEqualTo(after.size());
		for (int index = 0; index < after.size(); index++) {
			JsonNode left = after.get(index);
			JsonNode right = items.get(index);
			String at = "items[" + index + "] ";
			for (String key : List.of("seqNo", "placeType", "placeRefId", "placeName", "category", "durationMin",
					"travelTimeToNextMin", "travelEstimated", "completed", "addedVia", "source", "sourceUrl", "lat",
					"lng")) {
				assertThat(right.get(key)).as(at + key).isEqualTo(left.get(key));
			}
			for (String key : List.of("arrivalTime", "departureTime")) {
				assertThat(instantOf(right.get(key))).as(at + key).isEqualTo(instantOf(left.get(key)));
			}
			if (left.get("itemId").isNull()) {
				assertThat(right.get("itemId").isNull()).as(at + "새 항목은 확정에서 itemId 가 생긴다").isFalse();
			}
			else {
				assertThat(right.get("itemId")).as(at + "itemId").isEqualTo(left.get("itemId"));
				assertThat(right.get("recommendReason")).as(at + "recommendReason").isEqualTo(left.get("recommendReason"));
			}
		}
		JsonNode afterTiming = proposal.get("afterTiming");
		JsonNode timing = confirmed.get("timing");
		assertThat(instantOf(timing.get("departureTime"))).isEqualTo(instantOf(afterTiming.get("departureTime")));
		assertThat(instantOf(timing.get("returnArrivalTime")))
				.isEqualTo(instantOf(afterTiming.get("returnArrivalTime")));
		for (String key : List.of("originTravelMin", "originTravelEstimated", "returnTravelMin",
				"returnTravelEstimated")) {
			assertThat(timing.get(key)).as("timing." + key).isEqualTo(afterTiming.get(key));
		}
	}

	/** 오류 응답이 code·message 와 같고(message 가 null 이면 코드만) DB 가 그대로다. */
	protected JsonNode assertRejectedWithoutChange(MvcResult result, EditCase editCase, String stateBefore,
			ErrorCode code, String messageOrNull) {
		JsonNode error = ApiJson.error(result, code);
		if (messageOrNull != null) {
			assertThat(error.get("message").stringValue()).isEqualTo(messageOrNull);
		}
		assertThat(stateOf(editCase.id())).as("DB 는 바뀌지 않는다").isEqualTo(stateBefore);
		return error;
	}

	/** 제안·확정 요청이 포트(LLM·후보 검색·이동시간·Step E)를 전혀 부르지 않았다. */
	protected void assertNoPortCalls() {
		assertThat(conditionExtraction.script().callCount()).as("interpretReplan 호출").isZero();
		assertThat(candidateSearch.log().count()).as("CandidateSearch 호출").isZero();
		assertThat(travelTimeService.log().count()).as("TravelTimeService 호출").isZero();
		assertThat(reasonGeneration.count()).as("ReasonGeneration 호출").isZero();
	}

	/** 한 사용자의 event_log 행 수(Journey 에 묶이지 않은 행도 포함). */
	protected int eventRowsOfUser(String userId) {
		Integer count = jdbc.queryForObject("select count(*) from event_log where user_id = ?", Integer.class, userId);
		return count == null ? 0 : count;
	}

	/** journey_item 한 행의 updated_at. */
	protected OffsetDateTime itemUpdatedAt(long itemId) {
		return jdbc.queryForObject("select updated_at from journey_item where item_id = ?", OffsetDateTime.class,
				itemId);
	}

	/** 저장된 Journey 의 항목 id 목록(seqNo 순). */
	protected List<Long> storedItemIds(String journeyId) {
		return itemRows(journeyId).stream().map(ItemRow::itemId).toList();
	}

	/** scenario 의 저장 일정 expected 와 before 가 위치별로 같다. */
	protected static void assertBeforeIsStoredSchedule(JsonNode before, EditScenario expected) {
		assertItemsMatchScenario(before, expected);
		for (JsonNode item : before) {
			assertThat(item.get("itemId").isNull()).isFalse();
		}
	}
}
