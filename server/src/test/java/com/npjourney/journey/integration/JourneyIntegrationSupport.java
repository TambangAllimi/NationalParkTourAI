package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.session.integration.SessionIntegrationTestSupport;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * JRN-01 통합 테스트 공통 설정. SessionIntegrationTestSupport 의 Testcontainers PostgreSQL·실제 Security·fake 프로필에
 * 스크립트 가능한 포트 스텁({@link JourneyPortStubs})을 더한다. Clock 빈은 덮어쓰지 않는다(JwtTokenProvider 와 공유).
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
	protected JourneyPortStubs.CountingReasonGeneration reasonGeneration;

	@BeforeEach
	void resetPortStubs() {
		candidateSearch.reset();
		travelTimeService.reset();
		geocodeClient.reset();
		reasonGeneration.reset();
		JourneyPortStubs.RepositoryCalls.clear();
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
