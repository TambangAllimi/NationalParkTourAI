package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.InsertedJourney;
import com.npjourney.journey.integration.EditFixtures.Row;
import com.npjourney.journey.integration.EditFixtures.ScenarioBuilder;
import com.npjourney.journey.integration.EditFixtures.Spot;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * edit 통합 테스트 공통 설정(Handoff 6.0). JourneyIntegrationSupport 에 PlaceResolver·WeatherClient 스텁
 * ({@link EditPortStubs})과 편집 API 호출·DB 읽기·응답 비교 도우미를 더한다. 테스트 클래스에는 @Transactional 을 붙이지
 * 않고 Clock 빈도 덮어쓰지 않는다. 시각 픽스처는 2026-10-17 고정(+09:00)이며 JRN-06 만 현재 시각 기준 상대 시각을 쓴다.
 *
 * <p>이동시간은 {@link #newEditCase}가 구간 표({@link EditFixtures#fullMatrix()})로 고정한다. JRN-01 로 만든 Journey(Fake 장소
 * 좌표)를 편집하는 테스트는 구간 표를 쓰지 않고 기본(Fake 이동시간)을 그대로 둔다.
 */
@Import({JourneyPortStubs.class, EditPortStubs.class})
public abstract class JourneyEditIntegrationSupport extends JourneyIntegrationSupport {

	private static final Pattern ISO_TIMESTAMP = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}.*");
	protected static final String KST_SUFFIX = "+09:00";

	@Autowired
	protected ScriptablePlaceResolver placeResolver;
	@Autowired
	protected ScriptableWeatherClient weatherClient;
	@Autowired
	protected JourneyPortStubs.StepEExecutorProbe stepEExecutorProbe;

	@BeforeEach
	void resetEditStubs() {
		placeResolver.reset();
		weatherClient.reset();
	}

	// ---- 요청 본문 ----

	protected static String ops(String... operations) {
		return "{\"operations\":[" + String.join(",", operations) + "]}";
	}

	protected static String removeOp(long itemId) {
		return "{\"type\":\"REMOVE\",\"itemId\":" + itemId + "}";
	}

	protected static String replaceOp(long itemId, Spot with) {
		return "{\"type\":\"REPLACE\",\"itemId\":" + itemId + ",\"replace\":{\"placeType\":\""
				+ with.placeType().name() + "\",\"placeRefId\":" + with.placeRefId() + "}}";
	}

	protected static String reorderOp(long... itemIds) {
		return "{\"type\":\"REORDER\",\"reorder\":{\"orderedItemIds\":["
				+ Arrays.stream(itemIds).mapToObj(Long::toString).collect(Collectors.joining(",")) + "]}}";
	}

	protected static String addOp(Spot spot, int afterSeqNo) {
		return "{\"type\":\"ADD\",\"add\":{\"placeType\":\"" + spot.placeType().name() + "\",\"placeRefId\":"
				+ spot.placeRefId() + ",\"afterSeqNo\":" + afterSeqNo + "}}";
	}

	// ---- 호출 ----

	protected MvcResult previewEdit(String tokenOrNull, String journeyId, String body) throws Exception {
		return mockMvc.perform(withToken(post(JOURNEYS_URL + "/" + journeyId + "/edit/preview"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected MvcResult applyEdit(String tokenOrNull, String journeyId, String body) throws Exception {
		return mockMvc.perform(withToken(post(JOURNEYS_URL + "/" + journeyId + "/edit/apply"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected MvcResult getCandidates(String tokenOrNull, String journeyId, Object itemId) throws Exception {
		return mockMvc.perform(withToken(get(JOURNEYS_URL + "/" + journeyId + "/items/" + itemId + "/candidates"),
				tokenOrNull)).andReturn();
	}

	protected MvcResult completeItem(String tokenOrNull, String journeyId, Object itemId) throws Exception {
		return mockMvc.perform(withToken(patch(JOURNEYS_URL + "/" + journeyId + "/items/" + itemId + "/complete"),
				tokenOrNull)).andReturn();
	}

	protected MvcResult uncompleteItem(String tokenOrNull, String journeyId, Object itemId) throws Exception {
		return mockMvc.perform(withToken(patch(JOURNEYS_URL + "/" + journeyId + "/items/" + itemId + "/uncomplete"),
				tokenOrNull)).andReturn();
	}

	protected MvcResult getLive(String tokenOrNull, String journeyId) throws Exception {
		return mockMvc.perform(withToken(get(JOURNEYS_URL + "/" + journeyId + "/live"), tokenOrNull)).andReturn();
	}

	// ---- 시나리오 Journey ----

	/** 만든 사용자·세션·Journey. */
	protected record EditCase(Caller owner, String sessionId, InsertedJourney journey, EditScenario scenario) {

		String id() {
			return journey.id();
		}

		String token() {
			return owner.token();
		}

		long itemId(int seqNo) {
			return journey.itemId(seqNo);
		}
	}

	protected EditCase newEditCase() throws Exception {
		return newEditCase(EditFixtures.scenario());
	}

	protected EditCase newEditCase(ScenarioBuilder builder) throws Exception {
		return newEditCase(builder, SessionRow.full());
	}

	/** 새 게스트·세션을 만들고 시나리오 Journey 를 DB 에 넣는다. 이동시간은 구간 표로 고정한다. */
	protected EditCase newEditCase(ScenarioBuilder builder, SessionRow session) throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), session);
		EditScenario scenario = builder.owner(owner.userId()).session(sessionId).build();
		InsertedJourney inserted = scenario.insertInto(fixtures);
		travelTimeService.respondWith(EditFixtures.fullMatrix());
		return new EditCase(owner, sessionId, inserted, scenario);
	}

	/** journey.session_id 가 NULL 인 시나리오 Journey. */
	protected EditCase newEditCaseWithoutSession(ScenarioBuilder builder) throws Exception {
		Caller owner = newGuest();
		EditScenario scenario = builder.owner(owner.userId()).session(null).build();
		InsertedJourney inserted = scenario.insertInto(fixtures);
		travelTimeService.respondWith(EditFixtures.fullMatrix());
		return new EditCase(owner, null, inserted, scenario);
	}

	// ---- DB 읽기 ----

	/** journey_edit_log 한 행. */
	protected record EditLogRow(long logId, String editType, String reasonText, String reasonCodes, JsonNode before,
			JsonNode after) {
	}

	protected List<EditLogRow> editLogs(String journeyId) {
		return jdbc.query("""
				select log_id, edit_type, reason_text, reason_codes, before_snapshot::text as before_snapshot,
				       after_snapshot::text as after_snapshot
				from journey_edit_log where journey_id = cast(? as uuid) order by log_id
				""", (rs, rowNum) -> new EditLogRow(rs.getLong("log_id"), rs.getString("edit_type"),
				rs.getString("reason_text"), rs.getString("reason_codes"),
				ApiJson.parse(rs.getString("before_snapshot")), ApiJson.parse(rs.getString("after_snapshot"))),
				journeyId);
	}

	/** event_log 한 행. */
	protected record EventRow(String eventType, String userId, String sessionId, UUID journeyId, JsonNode payload) {
	}

	protected List<EventRow> eventRows(String journeyId, String eventType) {
		return jdbc.query("""
				select event_type, user_id, session_id, journey_id, payload::text as payload
				from event_log where journey_id = cast(? as uuid) and event_type = ? order by event_id
				""", (rs, rowNum) -> new EventRow(rs.getString("event_type"), rs.getString("user_id"),
				rs.getString("session_id"), rs.getObject("journey_id", UUID.class),
				ApiJson.parse(rs.getString("payload"))), journeyId, eventType);
	}

	protected int countEventRows(String journeyId) {
		Integer count = jdbc.queryForObject(
				"select count(*) from event_log where journey_id = cast(? as uuid)", Integer.class, journeyId);
		return count == null ? 0 : count;
	}

	/** journey 헤더(updated_at 포함)·항목 전체 컬럼·편집 이력·이벤트 로그 수를 한 문자열로 만든다(불변 비교용). */
	protected String stateOf(String journeyId) {
		StringBuilder state = new StringBuilder();
		state.append(jdbc.queryForList("select * from journey where journey_id = cast(? as uuid)", journeyId));
		state.append(jdbc.queryForList(
				"select * from journey_item where journey_id = cast(? as uuid) order by seq_no", journeyId));
		state.append(jdbc.queryForList("select * from journey_edit_log where journey_id = cast(? as uuid)",
				journeyId));
		state.append(jdbc.queryForList("select event_id from event_log where journey_id = cast(? as uuid)",
				journeyId));
		return state.toString();
	}

	/**
	 * 편집 요청(preview 또는 apply)이 code 로 거절되고 DB 가 전혀 바뀌지 않았음을 확인한다. messageOrNull 이 있으면
	 * 오류 메시지가 정확히 같아야 한다.
	 */
	protected JsonNode assertEditRejected(boolean apply, EditCase editCase, String body, ErrorCode code,
			String messageOrNull) throws Exception {
		String before = stateOf(editCase.id());

		MvcResult result = apply ? applyEdit(editCase.token(), editCase.id(), body)
				: previewEdit(editCase.token(), editCase.id(), body);

		JsonNode error = ApiJson.error(result, code);
		if (messageOrNull != null) {
			assertThat(error.get("message").stringValue()).isEqualTo(messageOrNull);
		}
		assertThat(stateOf(editCase.id())).as("DB 는 바뀌지 않는다").isEqualTo(before);
		return error;
	}

	// ---- 응답 비교 ----

	/** 객체는 키 집합이 같고, 배열은 첫 원소끼리 같은 모양이다(배열 길이는 비교하지 않는다). 한쪽이 null 이면 비교하지 않는다. */
	protected static void assertSameKeysDeep(JsonNode actual, JsonNode expected, String path) {
		if (actual.isNull() || expected.isNull()) {
			return;
		}
		if (expected.isObject()) {
			assertThat(actual.isObject()).as("%s 는 객체여야 한다", path).isTrue();
			assertThat(ApiJson.keys(actual)).as("%s 키 집합", path).isEqualTo(ApiJson.keys(expected));
			for (String key : ApiJson.keys(expected)) {
				assertSameKeysDeep(actual.get(key), expected.get(key), path + "." + key);
			}
		}
		else if (expected.isArray()) {
			assertThat(actual.isArray()).as("%s 는 배열이어야 한다", path).isTrue();
			if (expected.size() > 0 && actual.size() > 0) {
				assertSameKeysDeep(actual.get(0), expected.get(0), path + "[0]");
			}
		}
	}

	/** items[*] 가 시나리오 expected 의 줄과 위치별로 같다(장소·도착·출발·체류·이동·완료). */
	protected static void assertItemsMatchScenario(JsonNode items, EditScenario expected) {
		assertThat(items.size()).as("items 길이").isEqualTo(expected.rows().size());
		for (int index = 0; index < items.size(); index++) {
			JsonNode item = items.get(index);
			Row row = expected.row(index + 1);
			String at = "items[" + index + "] ";
			assertThat(item.get("seqNo").intValue()).as(at + "seqNo").isEqualTo(index + 1);
			assertThat(item.get("placeRefId").longValue()).as(at + "placeRefId")
					.isEqualTo(row.spot().placeRefId());
			assertThat(instantOf(item.get("arrivalTime"))).as(at + "arrivalTime")
					.isEqualTo(row.arrival().toInstant());
			assertThat(instantOf(item.get("departureTime"))).as(at + "departureTime")
					.isEqualTo(row.departure().toInstant());
			assertThat(item.get("durationMin").intValue()).as(at + "durationMin").isEqualTo(row.stayMin());
			if (row.travelToNextMin() == null) {
				assertThat(item.get("travelTimeToNextMin").isNull()).as(at + "travelTimeToNextMin 없음").isTrue();
			}
			else {
				assertThat(item.get("travelTimeToNextMin").intValue()).as(at + "travelTimeToNextMin")
						.isEqualTo(row.travelToNextMin());
			}
			assertThat(item.get("travelEstimated").booleanValue()).as(at + "travelEstimated")
					.isEqualTo(row.travelEstimated());
			assertThat(item.get("completed").booleanValue()).as(at + "completed").isEqualTo(row.completed());
		}
	}

	/** timing 5값 + returnArrivalTime 이 시나리오와 같다(departureTime 포함). */
	protected static void assertTimingMatchesScenario(JsonNode timing, EditScenario expected) {
		assertThat(instantOf(timing.get("departureTime"))).isEqualTo(expected.departure().toInstant());
		assertThat(timing.get("originTravelMin").intValue()).isEqualTo(expected.originTravelMin());
		assertThat(timing.get("originTravelEstimated").booleanValue()).isEqualTo(expected.originTravelEstimated());
		assertThat(timing.get("returnTravelMin").intValue()).isEqualTo(expected.returnTravelMin());
		assertThat(timing.get("returnTravelEstimated").booleanValue()).isEqualTo(expected.returnTravelEstimated());
		assertThat(instantOf(timing.get("returnArrivalTime"))).isEqualTo(expected.returnArrival().toInstant());
	}

	/** 응답 JSON 안의 모든 ISO 시각 문자열이 +09:00 으로 끝난다(AC-ED-T1). */
	protected static void assertAllTimestampsAreKst(JsonNode node) {
		if (node == null || node.isNull()) {
			return;
		}
		if (node.isString()) {
			String text = node.stringValue();
			if (ISO_TIMESTAMP.matcher(text).matches()) {
				assertThat(text).as("시각 문자열 %s", text).endsWith(KST_SUFFIX);
			}
			return;
		}
		for (JsonNode child : node) {
			assertAllTimestampsAreKst(child);
		}
	}

	/** 미리보기 items 와 적용 응답 items 가 6.0 의 비교 규칙으로 같다(새 항목은 itemId 만 제외). */
	protected static void assertPreviewEqualsApply(JsonNode preview, JsonNode applied) {
		JsonNode previewItems = preview.get("items");
		JsonNode appliedItems = applied.get("items");
		assertThat(previewItems.size()).as("items 길이").isEqualTo(appliedItems.size());
		for (int index = 0; index < previewItems.size(); index++) {
			JsonNode left = previewItems.get(index);
			JsonNode right = appliedItems.get(index);
			String at = "items[" + index + "] ";
			for (String key : List.of("seqNo", "placeType", "placeRefId", "placeName", "category", "durationMin",
					"travelTimeToNextMin", "travelEstimated", "completed", "addedVia", "source", "sourceUrl")) {
				assertThat(left.get(key)).as(at + key).isEqualTo(right.get(key));
			}
			for (String key : List.of("arrivalTime", "departureTime")) {
				assertThat(instantOf(left.get(key))).as(at + key).isEqualTo(instantOf(right.get(key)));
			}
			if (!left.get("itemId").isNull()) {
				assertThat(left.get("itemId")).as(at + "itemId").isEqualTo(right.get("itemId"));
				assertThat(left.get("recommendReason")).as(at + "recommendReason")
						.isEqualTo(right.get("recommendReason"));
			}
			else {
				assertThat(right.get("itemId").isNull()).as(at + "적용 응답의 새 항목은 itemId 가 있다").isFalse();
				assertThat(left.get("recommendReason").isNull()).isTrue();
			}
		}
		JsonNode after = preview.get("after");
		JsonNode timing = applied.get("timing");
		assertThat(instantOf(after.get("departureTime"))).isEqualTo(instantOf(timing.get("departureTime")));
		assertThat(after.get("originTravelMin")).isEqualTo(timing.get("originTravelMin"));
		assertThat(after.get("originTravelEstimated")).isEqualTo(timing.get("originTravelEstimated"));
		assertThat(after.get("returnTravelMin")).isEqualTo(timing.get("returnTravelMin"));
		assertThat(after.get("returnTravelEstimated")).isEqualTo(timing.get("returnTravelEstimated"));
		assertThat(instantOf(after.get("returnArrivalTime"))).isEqualTo(instantOf(timing.get("returnArrivalTime")));
	}
}
