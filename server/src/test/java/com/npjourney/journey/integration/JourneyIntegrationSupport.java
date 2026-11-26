package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DbValueEnum;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.TransportType;
import com.npjourney.session.integration.SessionIntegrationTestSupport;
import jakarta.persistence.EntityManagerFactory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * JRN-01~05·Step E 통합 테스트 공통 설정. SessionIntegrationTestSupport 의 Testcontainers PostgreSQL·실제 Security·fake
 * 프로필에 스크립트 가능한 포트 스텁({@link JourneyPortStubs})을 더한다. Clock 빈은 덮어쓰지 않는다(JwtTokenProvider 와 공유).
 *
 * <p>Step E 스텁({@link JourneyPortStubs.ScriptableReasonGeneration})은 기본이 게이트 닫힘이다. 매 테스트 전과 후에
 * {@code reset()} 으로 남은 Step E 작업을 비우고 게이트를 다시 닫으므로, 이전 테스트의 비동기 작업이 다음 테스트의
 * 쿼리 수·Repository 호출 기록·Step E 실행기 자리를 건드리지 않는다.
 *
 * <p>세션 행은 SES-01 을 거치지 않고 JdbcTemplate 으로 직접 넣는다(DB 값은 한글 라벨). 테스트 클래스에는
 * {@code @Transactional} 을 붙이지 않는다(JourneyService.save 의 트랜잭션 경계를 그대로 봐야 하므로).
 * 모든 테스트가 새 사용자·새 세션을 쓰므로 행 정리는 하지 않고, 행 수 검증은 전후 차이로 한다.
 */
@Import(JourneyPortStubs.class)
public abstract class JourneyIntegrationSupport extends SessionIntegrationTestSupport {

	protected static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	protected static final String ORIGIN_NAME = "전주시 덕진구";

	@Autowired
	protected JourneyPortStubs.ScriptableCandidateSearch candidateSearch;
	@Autowired
	protected JourneyPortStubs.ScriptableTravelTimeService travelTimeService;
	@Autowired
	protected JourneyPortStubs.ScriptableGeocodeClient geocodeClient;
	@Autowired
	protected JourneyPortStubs.ScriptableReasonGeneration reasonGeneration;
	@Autowired
	private EntityManagerFactory entityManagerFactory;

	/** journey·journey_item 직접 삽입 픽스처. */
	protected JourneyDbFixtures fixtures;
	/** Hibernate Statistics(런타임에 켠다). */
	protected QueryCounter queries;

	@BeforeEach
	void resetPortStubs() {
		candidateSearch.reset();
		travelTimeService.reset();
		geocodeClient.reset();
		reasonGeneration.reset();
		JourneyPortStubs.RepositoryCalls.clear();
		fixtures = new JourneyDbFixtures(jdbc);
		queries = new QueryCounter(entityManagerFactory);
	}

	/** 열어 둔 게이트·남은 Step E 작업이 다음 테스트로 넘어가지 않게 한다. */
	@AfterEach
	void resetPortStubsAfterTest() {
		reasonGeneration.reset();
	}

	// ---- Step E 결과 대기 ----

	/** journey.reason_status 가 expected 가 될 때까지 기다리고(10초 한도) 그 값을 돌려준다. */
	protected String awaitReasonStatus(String journeyId, String expected) {
		return Eventually.await("journey " + journeyId + " 의 reason_status=" + expected,
				() -> jdbc.queryForObject("select reason_status from journey where journey_id = cast(? as uuid)",
						String.class, journeyId),
				expected::equals);
	}

	// ---- JRN-02~05 호출 ----

	protected MvcResult getJourney(String tokenOrNull, String journeyId) throws Exception {
		return mockMvc.perform(withToken(get(JOURNEYS_URL + "/" + journeyId), tokenOrNull)).andReturn();
	}

	/** userIdOrNull·statusOrNull 이 null 이면 해당 쿼리 파라미터를 보내지 않는다(빈 문자열은 그대로 보낸다). */
	protected MvcResult listJourneys(String tokenOrNull, String userIdOrNull, String statusOrNull) throws Exception {
		MockHttpServletRequestBuilder request = withToken(get(JOURNEYS_URL), tokenOrNull);
		if (userIdOrNull != null) {
			request.param("userId", userIdOrNull);
		}
		if (statusOrNull != null) {
			request.param("status", statusOrNull);
		}
		return mockMvc.perform(request).andReturn();
	}

	/** bodyOrNull 이 null 이면 본문 없이 보낸다. */
	protected MvcResult patchStatus(String tokenOrNull, String journeyId, String bodyOrNull) throws Exception {
		MockHttpServletRequestBuilder request = withToken(patch(JOURNEYS_URL + "/" + journeyId + "/status"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON);
		return mockMvc.perform(bodyOrNull == null ? request : request.content(bodyOrNull)).andReturn();
	}

	/** apiStatus 는 PLANNING / IN_PROGRESS / COMPLETED. */
	protected MvcResult patchStatusTo(String tokenOrNull, String journeyId, String apiStatus) throws Exception {
		return patchStatus(tokenOrNull, journeyId, "{\"status\":\"" + apiStatus + "\"}");
	}

	/** bodyOrNull 이 null 이면 본문 없이 보낸다. */
	protected MvcResult putMemo(String tokenOrNull, String journeyId, String bodyOrNull) throws Exception {
		MockHttpServletRequestBuilder request = withToken(put(JOURNEYS_URL + "/" + journeyId + "/memo"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON);
		return mockMvc.perform(bodyOrNull == null ? request : request.content(bodyOrNull)).andReturn();
	}

	protected MvcResult putMemoText(String tokenOrNull, String journeyId, String memoOrNull) throws Exception {
		return putMemo(tokenOrNull, journeyId, memoBody(memoOrNull));
	}

	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** {"memo": ...} 본문(memo 가 null 이면 JSON null). 문자열은 JSON 이스케이프된다. */
	protected static String memoBody(String memoOrNull) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("memo", memoOrNull);
		return JSON.writeValueAsString(body);
	}

	// ---- 새 Journey (JRN-01 로 만든다) ----

	/** 새 게스트 + 그 사용자의 S_FULL 세션 + JRN-01 201 응답. */
	protected record NewJourney(Caller owner, String sessionId, JsonNode data, String journeyId) {
	}

	protected NewJourney createFullJourney() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		JsonNode data = createJourneyData(owner, sessionId);
		return new NewJourney(owner, sessionId, data, data.get("journeyId").stringValue());
	}

	// ---- 응답 = DB ----

	/** DB 한글 라벨을 API enum 이름으로 바꾼다(null 은 null). */
	protected static <E extends Enum<E> & DbValueEnum> String apiName(Class<E> type, String dbValueOrNull) {
		if (dbValueOrNull == null) {
			return null;
		}
		return Arrays.stream(type.getEnumConstants()).filter(value -> value.dbValue().equals(dbValueOrNull))
				.findFirst().orElseThrow(() -> new AssertionError("알 수 없는 DB 값: " + dbValueOrNull)).name();
	}

	private static void assertText(JsonNode node, String key, String expectedOrNull) {
		assertThat(node.has(key)).as("키 %s 존재", key).isTrue();
		if (expectedOrNull == null) {
			assertThat(node.get(key).isNull()).as("%s 는 null", key).isTrue();
		}
		else {
			assertThat(node.get(key).stringValue()).as(key).isEqualTo(expectedOrNull);
		}
	}

	private static void assertInstant(JsonNode node, String key, OffsetDateTime expectedOrNull) {
		assertThat(node.has(key)).as("키 %s 존재", key).isTrue();
		if (expectedOrNull == null) {
			assertThat(node.get(key).isNull()).as("%s 는 null", key).isTrue();
		}
		else {
			assertThat(instantOf(node.get(key))).as(key).isEqualTo(expectedOrNull.toInstant());
		}
	}

	private static void assertInt(JsonNode node, String key, Integer expectedOrNull) {
		assertThat(node.has(key)).as("키 %s 존재", key).isTrue();
		if (expectedOrNull == null) {
			assertThat(node.get(key).isNull()).as("%s 는 null", key).isTrue();
		}
		else {
			assertThat(node.get(key).intValue()).as(key).isEqualTo(expectedOrNull);
		}
	}

	/**
	 * journey 응답(JRN-01·02·05 의 data)이 DB 행과 같은지 확인한다: 헤더, origin, timing(returnArrivalTime = 마지막
	 * 출발 + 귀가 분), items(itemId 포함), segments, routeEstimated, mapRoute. createdAt·updatedAt 은 비교하지 않는다.
	 * 시각은 같은 순간인지(toInstant)만 본다(오프셋 단언은 테스트가 문자열로 따로 한다).
	 */
	protected void assertResponseMatchesDatabase(JsonNode data, String journeyId) {
		JourneyRow journey = journeyRow(journeyId);
		List<ItemRow> items = itemRows(journeyId);
		assertThat(data.get("journeyId").stringValue()).isEqualTo(journeyId);
		assertText(data, "title", journey.title());
		assertText(data, "region", apiName(ParkName.class, journey.region()));
		assertText(data, "status", apiName(JourneyStatus.class, journey.status()));
		assertText(data, "durationType", apiName(DurationType.class, journey.durationType()));
		assertText(data, "transport", apiName(TransportType.class, journey.transport()));
		assertText(data, "startDate", journey.startDate() == null ? null : journey.startDate().toString());
		assertText(data, "reasonStatus", journey.reasonStatus());
		assertText(data, "memo", journey.memo());

		if (journey.originLat() == null || journey.originLng() == null) {
			assertThat(data.get("origin").isNull()).isTrue();
		}
		else {
			assertText(data.get("origin"), "name", journey.originName());
			assertThat(data.get("origin").get("point").get("lat").doubleValue()).isEqualTo(journey.originLat());
			assertThat(data.get("origin").get("point").get("lng").doubleValue()).isEqualTo(journey.originLng());
		}

		if (journey.departureTime() == null) {
			assertThat(data.get("timing").isNull()).isTrue();
		}
		else {
			JsonNode timing = data.get("timing");
			assertInstant(timing, "departureTime", journey.departureTime());
			assertInt(timing, "originTravelMin", journey.originTravelMin());
			assertThat(timing.get("originTravelEstimated").booleanValue()).isEqualTo(journey.originTravelEstimated());
			assertInt(timing, "returnTravelMin", journey.returnTravelMin());
			assertThat(timing.get("returnTravelEstimated").booleanValue()).isEqualTo(journey.returnTravelEstimated());
			OffsetDateTime returnArrival = null;
			if (!items.isEmpty() && journey.returnTravelMin() != null) {
				OffsetDateTime lastDeparture = items.get(items.size() - 1).departureTime();
				returnArrival = lastDeparture == null ? null : lastDeparture.plusMinutes(journey.returnTravelMin());
			}
			assertInstant(timing, "returnArrivalTime", returnArrival);
		}

		assertThat(data.get("items").size()).as("items 길이").isEqualTo(items.size());
		for (int k = 0; k < items.size(); k++) {
			assertItemMatches(data.get("items").get(k), items.get(k));
		}
		assertSegmentsAndRoute(data, journey, items);
	}

	private void assertItemMatches(JsonNode json, ItemRow row) {
		assertThat(json.get("itemId").longValue()).isEqualTo(row.itemId());
		assertThat(json.get("seqNo").intValue()).isEqualTo(row.seqNo());
		assertText(json, "placeType", apiName(PlaceType.class, row.placeType()));
		assertThat(json.get("placeRefId").longValue()).isEqualTo(row.placeRefId());
		assertText(json, "placeName", row.placeName());
		assertText(json, "category", apiName(PlaceCategory.class, row.category()));
		assertThat(json.get("lat").doubleValue()).isEqualTo(row.lat());
		assertThat(json.get("lng").doubleValue()).isEqualTo(row.lng());
		assertInstant(json, "arrivalTime", row.arrivalTime());
		assertInstant(json, "departureTime", row.departureTime());
		assertInt(json, "durationMin", row.durationMin());
		assertInt(json, "travelTimeToNextMin", row.travelTimeToNextMin());
		assertThat(json.get("travelEstimated").booleanValue()).isEqualTo(row.travelEstimated());
		assertThat(json.get("completed").booleanValue()).isEqualTo(row.completed());
		assertText(json, "recommendReason", row.recommendReason());
		assertText(json, "source", apiName(DataSource.class, row.source()));
		assertText(json, "sourceUrl", row.sourceUrl());
		assertText(json, "addedVia", apiName(AddedVia.class, row.addedVia()));
		assertThat(ApiJson.keys(json)).as("항목 키 18개").hasSize(18);
	}

	private void assertSegmentsAndRoute(JsonNode data, JourneyRow journey, List<ItemRow> items) {
		JsonNode segments = data.get("segments");
		assertThat(segments.size()).as("segments 길이").isEqualTo(items.size());
		for (int k = 0; k < items.size(); k++) {
			JsonNode segment = segments.get(k);
			int from = k == 0 ? 0 : items.get(k - 1).seqNo();
			Integer minutes = k == 0 ? journey.originTravelMin() : items.get(k - 1).travelTimeToNextMin();
			boolean estimated = k == 0 ? journey.originTravelEstimated() : items.get(k - 1).travelEstimated();
			assertThat(segment.get("fromSeqNo").intValue()).isEqualTo(from);
			assertThat(segment.get("toSeqNo").intValue()).isEqualTo(items.get(k).seqNo());
			assertInt(segment, "durationMin", minutes);
			assertThat(segment.get("estimated").booleanValue()).isEqualTo(estimated);
		}
		boolean routeEstimated = journey.originTravelEstimated() || journey.returnTravelEstimated()
				|| items.stream().anyMatch(ItemRow::travelEstimated);
		assertThat(data.get("routeEstimated").booleanValue()).isEqualTo(routeEstimated);

		boolean hasOrigin = journey.originLat() != null && journey.originLng() != null;
		JsonNode mapRoute = data.get("mapRoute");
		assertThat(mapRoute.size()).as("mapRoute 길이").isEqualTo(items.size() + (hasOrigin ? 1 : 0));
		int offset = 0;
		if (hasOrigin) {
			assertThat(mapRoute.get(0).get("lat").doubleValue()).isEqualTo(journey.originLat());
			assertThat(mapRoute.get(0).get("lng").doubleValue()).isEqualTo(journey.originLng());
			offset = 1;
		}
		for (int k = 0; k < items.size(); k++) {
			assertThat(mapRoute.get(k + offset).get("lat").doubleValue()).isEqualTo(items.get(k).lat());
			assertThat(mapRoute.get(k + offset).get("lng").doubleValue()).isEqualTo(items.get(k).lng());
		}
	}

	// ---- event_log (reason_generation_failed) ----

	/** reason_generation_failed 한 행. payload 는 JSON 으로 파싱한 값. */
	protected record FailureEvent(String eventType, String userId, String sessionId, UUID journeyId, JsonNode payload) {
	}

	/** journey_id 컬럼으로 찾은 reason_generation_failed 행들(생성 순). */
	protected List<FailureEvent> failureEvents(String journeyId) {
		return jdbc.query("""
				select event_type, user_id, session_id, journey_id, payload::text as payload
				from event_log
				where event_type = 'reason_generation_failed' and journey_id = cast(? as uuid)
				order by event_id
				""", (rs, rowNum) -> new FailureEvent(rs.getString("event_type"), rs.getString("user_id"),
				rs.getString("session_id"), rs.getObject("journey_id", UUID.class),
				ApiJson.parse(rs.getString("payload"))), journeyId);
	}

	/**
	 * Step E 실패 기록 확인: reason_generation_failed 행이 정확히 1개이고 user_id=토큰 sub, session_id=요청 세션,
	 * journey_id=응답 값, payload 키가 정확히 journeyId·cause 이며 cause 가 expectedCause 이다.
	 */
	protected void assertSingleFailureEvent(NewJourney created, String expectedCause) {
		List<FailureEvent> events = failureEvents(created.journeyId());
		assertThat(events).as("journey %s 의 reason_generation_failed 행", created.journeyId()).hasSize(1);
		FailureEvent event = events.get(0);
		assertThat(event.eventType()).isEqualTo("reason_generation_failed");
		assertThat(event.userId()).isEqualTo(JwtTestSupport.decode(created.owner().token()).getSubject())
				.isEqualTo(created.owner().userId());
		assertThat(event.sessionId()).isEqualTo(created.sessionId());
		assertThat(event.journeyId().toString()).isEqualTo(created.journeyId());
		assertThat(ApiJson.keys(event.payload())).containsExactly("cause", "journeyId");
		assertThat(event.payload().get("journeyId").stringValue()).isEqualTo(created.journeyId());
		assertThat(event.payload().get("cause").stringValue()).isEqualTo(expectedCause);
	}

	/** payload.journeyId 로 센 reason_generation_failed 행 수(journey 가 없어 journey_id 컬럼이 NULL 인 행도 포함). */
	protected int failureEventCountByPayload(String journeyId) {
		Integer count = jdbc.queryForObject("""
				select count(*) from event_log
				where event_type = 'reason_generation_failed' and payload ->> 'journeyId' = ?
				""", Integer.class, journeyId);
		return count == null ? 0 : count;
	}

	protected String recommendReasonOf(String journeyId, int seqNo) {
		return jdbc.queryForObject(
				"select recommend_reason from journey_item where journey_id = cast(? as uuid) and seq_no = ?",
				String.class, journeyId, seqNo);
	}

	// ---- 세션 행 ----

	/** session_condition 에 넣을 값. DB 라벨(한글)과 'HH:mm' 문자열로 들고 있어 변환 오류가 테스트에 섞이지 않는다. */
	protected record SessionRow(String region, String companion, LocalDate date, String durationType,
			String departurePoint, Double lat, Double lng, String start, String end, String transport,
			String walkLevel, String restLevel) {

		/** S_FULL: 내장산, 2026-10-17, 당일, 전주시 덕진구 (35.847, 127.13), 08:00~18:00, 자차, 보통, 부모님, 휴식 자주. */
		static SessionRow full() {
			return new SessionRow("내장산", "부모님", LocalDate.of(2026, 10, 17), "당일", ORIGIN_NAME, 35.847, 127.13,
					"08:00", "18:00", "자차", "보통", "자주");
		}

		/** 모든 조건이 NULL 인 세션. */
		static SessionRow blank() {
			return new SessionRow(null, null, null, null, null, null, null, null, null, null, null, null);
		}

		SessionRow withRegion(String value) {
			return new SessionRow(value, companion, date, durationType, departurePoint, lat, lng, start, end,
					transport, walkLevel, restLevel);
		}

		SessionRow withCompanion(String value) {
			return new SessionRow(region, value, date, durationType, departurePoint, lat, lng, start, end,
					transport, walkLevel, restLevel);
		}

		SessionRow withDate(LocalDate value) {
			return new SessionRow(region, companion, value, durationType, departurePoint, lat, lng, start, end,
					transport, walkLevel, restLevel);
		}

		SessionRow withDurationType(String value) {
			return new SessionRow(region, companion, date, value, departurePoint, lat, lng, start, end, transport,
					walkLevel, restLevel);
		}

		SessionRow withDeparturePoint(String value) {
			return new SessionRow(region, companion, date, durationType, value, lat, lng, start, end, transport,
					walkLevel, restLevel);
		}

		SessionRow withCoordinates(Double newLat, Double newLng) {
			return new SessionRow(region, companion, date, durationType, departurePoint, newLat, newLng, start, end,
					transport, walkLevel, restLevel);
		}

		SessionRow withTimes(String newStart, String newEnd) {
			return new SessionRow(region, companion, date, durationType, departurePoint, lat, lng, newStart, newEnd,
					transport, walkLevel, restLevel);
		}

		SessionRow withTransport(String value) {
			return new SessionRow(region, companion, date, durationType, departurePoint, lat, lng, start, end,
					value, walkLevel, restLevel);
		}

		SessionRow withWalkLevel(String value) {
			return new SessionRow(region, companion, date, durationType, departurePoint, lat, lng, start, end,
					transport, value, restLevel);
		}
	}

	private static final String INSERT_SESSION = """
			insert into session_condition (session_id, user_id, region, companion, date, duration_type,
			    departure_point, departure_lat, departure_lng, available_time_start, available_time_end,
			    transport, max_walk_level, rest_level)
			values (?, ?, ?, ?, cast(? as date), ?, ?, ?, ?, cast(? as time), cast(? as time), ?, ?, ?)
			""";

	/** 세션 행을 직접 넣는다(ownerOrNull 이 null 이면 소유자 없는 세션). */
	protected String insertSessionRow(String ownerUserIdOrNull, SessionRow row) {
		String sessionId = UUID.randomUUID().toString();
		jdbc.update(INSERT_SESSION, sessionId, ownerUserIdOrNull, row.region(), row.companion(),
				row.date() == null ? null : row.date().toString(), row.durationType(), row.departurePoint(),
				row.lat(), row.lng(), row.start(), row.end(), row.transport(), row.walkLevel(), row.restLevel());
		return sessionId;
	}

	// ---- 호출 ----

	protected MvcResult createJourney(Caller caller, String sessionId) throws Exception {
		return postJourney(caller.token(), journeyBody(sessionId));
	}

	/** 201 을 확인하고 data 를 돌려준다. */
	protected JsonNode createJourneyData(Caller caller, String sessionId) throws Exception {
		return ApiJson.successData(createJourney(caller, sessionId), 201);
	}

	// ---- DB 읽기 ----

	/** journey 행. 시각은 DB 에서 읽은 순간(오프셋은 드라이버 의존이라 단언하지 않는다). */
	protected record JourneyRow(UUID journeyId, String userId, String sessionId, String region, String title,
			String status, String durationType, String transport, LocalDate startDate, String originName,
			Double originLat, Double originLng, OffsetDateTime departureTime, Integer originTravelMin,
			boolean originTravelEstimated, Integer returnTravelMin, boolean returnTravelEstimated, String memo,
			String reasonStatus) {
	}

	/** journey_item 행. */
	protected record ItemRow(long itemId, int seqNo, String placeType, long placeRefId, String placeName,
			double lat, double lng, String category, OffsetDateTime arrivalTime, OffsetDateTime departureTime,
			Integer durationMin, Integer travelTimeToNextMin, boolean travelEstimated, boolean completed,
			String recommendReason, String source, String sourceUrl, String addedVia) {
	}

	private static final RowMapper<JourneyRow> JOURNEY_MAPPER = (rs, rowNum) -> new JourneyRow(
			rs.getObject("journey_id", UUID.class), rs.getString("user_id"), rs.getString("session_id"),
			rs.getString("region"), rs.getString("title"), rs.getString("status"), rs.getString("duration_type"),
			rs.getString("transport"), rs.getObject("start_date", LocalDate.class), rs.getString("origin_name"),
			rs.getObject("origin_lat", Double.class), rs.getObject("origin_lng", Double.class),
			rs.getObject("departure_time", OffsetDateTime.class), rs.getObject("origin_travel_min", Integer.class),
			rs.getBoolean("origin_travel_estimated"), rs.getObject("return_travel_min", Integer.class),
			rs.getBoolean("return_travel_estimated"), rs.getString("memo"), rs.getString("reason_status"));

	private static final RowMapper<ItemRow> ITEM_MAPPER = JourneyIntegrationSupport::mapItem;

	private static ItemRow mapItem(ResultSet rs, int rowNum) throws SQLException {
		return new ItemRow(rs.getLong("item_id"), rs.getInt("seq_no"), rs.getString("place_type"),
				rs.getLong("place_ref_id"), rs.getString("place_name"), rs.getDouble("lat"), rs.getDouble("lng"),
				rs.getString("category"), rs.getObject("arrival_time", OffsetDateTime.class),
				rs.getObject("departure_time", OffsetDateTime.class), rs.getObject("duration_min", Integer.class),
				rs.getObject("travel_time_to_next_min", Integer.class), rs.getBoolean("travel_estimated"),
				rs.getBoolean("is_completed"), rs.getString("recommend_reason"), rs.getString("source"),
				rs.getString("source_url"), rs.getString("added_via"));
	}

	protected List<JourneyRow> journeyRowsOfSession(String sessionId) {
		return jdbc.query("select * from journey where session_id = ? order by created_at, journey_id", JOURNEY_MAPPER,
				sessionId);
	}

	/** journey_id 로 정확히 1개를 읽는다(AC-A1: 정확히 1개). */
	protected JourneyRow journeyRow(String journeyId) {
		List<JourneyRow> rows = jdbc.query("select * from journey where journey_id = cast(? as uuid)", JOURNEY_MAPPER,
				journeyId);
		assertThat(rows).as("journey_id=%s 행", journeyId).hasSize(1);
		return rows.get(0);
	}

	protected List<ItemRow> itemRows(String journeyId) {
		return jdbc.query("select * from journey_item where journey_id = cast(? as uuid) order by seq_no", ITEM_MAPPER,
				journeyId);
	}

	/** DB 의 updated_at(트리거가 UPDATE 마다 now() 로 덮어쓴다). */
	protected OffsetDateTime updatedAtOf(String journeyId) {
		return jdbc.queryForObject("select updated_at from journey where journey_id = cast(? as uuid)",
				OffsetDateTime.class, journeyId);
	}

	protected int countJourneys() {
		return countRows("journey");
	}

	protected int countItems() {
		return countRows("journey_item");
	}

	/** id·createdAt·updatedAt 을 뺀 저장 내용(시각은 순간(Instant)으로 정규화). R1·R2 비교용. */
	protected String contentOf(String journeyId) {
		JourneyRow journey = journeyRow(journeyId);
		StringBuilder text = new StringBuilder();
		text.append(journey.region()).append('|').append(journey.title()).append('|').append(journey.status())
				.append('|').append(journey.durationType()).append('|').append(journey.transport()).append('|')
				.append(journey.startDate()).append('|').append(journey.originName()).append('|')
				.append(journey.originLat()).append(',').append(journey.originLng()).append('|')
				.append(instant(journey.departureTime())).append('|').append(journey.originTravelMin()).append('|')
				.append(journey.originTravelEstimated()).append('|').append(journey.returnTravelMin()).append('|')
				.append(journey.returnTravelEstimated()).append('|').append(journey.memo()).append('|')
				.append(journey.reasonStatus());
		for (ItemRow item : itemRows(journeyId)) {
			text.append('\n').append(item.seqNo()).append('|').append(item.placeType()).append('|')
					.append(item.placeRefId()).append('|').append(item.placeName()).append('|').append(item.lat())
					.append(',').append(item.lng()).append('|').append(item.category()).append('|')
					.append(instant(item.arrivalTime())).append('|').append(instant(item.departureTime())).append('|')
					.append(item.durationMin()).append('|').append(item.travelTimeToNextMin()).append('|')
					.append(item.travelEstimated()).append('|').append(item.source());
		}
		return text.toString();
	}

	protected static Instant instant(OffsetDateTime value) {
		return value == null ? null : value.toInstant();
	}

	/** 응답 JSON 의 시각 문자열을 순간으로 읽는다. */
	protected static Instant instantOf(JsonNode node) {
		return OffsetDateTime.parse(node.stringValue()).toInstant();
	}
}
