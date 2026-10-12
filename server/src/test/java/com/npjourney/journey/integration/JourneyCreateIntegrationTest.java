package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.session.support.ContractAssertions;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("JRN-01 정상 흐름·보안·결정론 (통합: 실제 Security·PostgreSQL·Fake 포트)")
class JourneyCreateIntegrationTest extends JourneyIntegrationSupport {

	private static final String CONTRACT = "journey.create.json";
	private static final String CONTRACT_DATA = "/responses/201/data";
	private static final Instant DEPARTURE_0800 = OffsetDateTime.parse("2026-10-17T08:00:00+09:00").toInstant();
	private static final List<Long> NAEJANGSAN_REFS = List.of(900001L, 900002L, 900003L);
	private static final Pattern DISPLAY_MS = Pattern.compile("journey\\.create\\.display_ms=(\\d+)");
	// 통합 픽스처 restLevel "자주" → restMin 30 (PlanInputAssembler.restMinOf), 방문 사이 간격
	private static final int REST_MIN = 30;

	@Autowired
	ApplicationContext context;

	/** 새 사용자 + 그 사용자의 세션을 만들고 JRN-01 을 한 번 호출한 결과. */
	private record Created(Caller owner, String sessionId, JsonNode data, String journeyId) {
	}

	private Created create(SessionRow row) throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), row);
		JsonNode data = createJourneyData(owner, sessionId);
		return new Created(owner, sessionId, data, data.get("journeyId").stringValue());
	}

	private Created createFull() throws Exception {
		return create(SessionRow.full());
	}

	private void assertNoPortCalls() {
		assertThat(candidateSearch.log().count()).as("CandidateSearch 호출").isZero();
		assertThat(geocodeClient.log().count()).as("GeocodeClient 호출").isZero();
		assertThat(travelTimeService.log().count()).as("TravelTimeService 호출").isZero();
	}

	// ---- AC-A1 ----

	@Test
	@DisplayName("AC-A1 journey 행 정확히 1개: 소유자·세션·권역·제목·상태·기간·교통·날짜·PENDING·출발지·출발 시각·이동 분·추정·memo")
	void persistsJourneyRow() throws Exception {
		Created created = createFull();

		assertThat(journeyRowsOfSession(created.sessionId())).hasSize(1);
		JourneyRow journey = journeyRow(created.journeyId());
		assertThat(journey.userId()).isEqualTo(created.owner().userId())
				.isEqualTo(JwtTestSupport.decode(created.owner().token()).getSubject());
		assertThat(journey.sessionId()).isEqualTo(created.sessionId());
		assertThat(journey.region()).isEqualTo("내장산");
		assertThat(journey.title()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(journey.status()).isEqualTo("계획중");
		assertThat(journey.durationType()).isEqualTo("당일");
		assertThat(journey.transport()).isEqualTo("자차");
		assertThat(journey.startDate()).isEqualTo(LocalDate.of(2026, 10, 17));
		assertThat(journey.reasonStatus()).isEqualTo("PENDING");
		assertThat(journey.originName()).isEqualTo(ORIGIN_NAME);
		assertThat(journey.originLat()).isEqualTo(35.847);
		assertThat(journey.originLng()).isEqualTo(127.13);
		assertThat(instant(journey.departureTime())).isEqualTo(DEPARTURE_0800);
		assertThat(journey.originTravelMin()).isPositive();
		assertThat(journey.returnTravelMin()).isPositive();
		assertThat(journey.originTravelEstimated()).isTrue();
		assertThat(journey.returnTravelEstimated()).isTrue();
		assertThat(journey.memo()).isNull();
	}

	@Test
	@DisplayName("AC-A1 LocalTime 왕복: JdbcTemplate 으로 넣은 07:30~17:45 가 9시간 밀리지 않고 출발 07:30+09:00, 귀가 17:45 이내")
	void sessionTimesAreNotShiftedByTimeZone() throws Exception {
		Created created = create(SessionRow.full().withTimes("07:30", "17:45"));

		assertThat(instantOf(created.data().get("timing").get("departureTime")))
				.isEqualTo(OffsetDateTime.parse("2026-10-17T07:30:00+09:00").toInstant());
		assertThat(instantOf(created.data().get("timing").get("returnArrivalTime")))
				.isBeforeOrEqualTo(OffsetDateTime.parse("2026-10-17T17:45:00+09:00").toInstant());
		assertThat(created.data().get("timing").get("departureTime").stringValue()).endsWith("+09:00");
	}

	// ---- AC-A2 ----

	@Test
	@DisplayName("AC-A2 journey_item 3행: seq 1..3, 장소 참조·이름·좌표·카테고리, 체류 90/60/40, 출처, 미완료, 추천 이유 NULL, initial")
	void persistsItemRows() throws Exception {
		Created created = createFull();

		List<ItemRow> items = itemRows(created.journeyId());

		assertThat(items).hasSize(3);
		assertThat(items).extracting(ItemRow::seqNo).containsExactly(1, 2, 3);
		assertThat(items).extracting(ItemRow::placeType).containsExactly("park_course", "local_poi", "local_poi");
		assertThat(items).extracting(ItemRow::placeRefId).containsExactlyElementsOf(NAEJANGSAN_REFS);
		assertThat(items).extracting(ItemRow::placeName)
				.containsExactly("내장산 단풍길 탐방로(샘플)", "정읍 한식당(샘플)", "내장호 전망대(샘플)");
		assertThat(items).extracting(ItemRow::lat).containsExactly(35.489, 35.5, 35.485);
		assertThat(items).extracting(ItemRow::lng).containsExactly(126.889, 126.88, 126.895);
		assertThat(items).extracting(ItemRow::category).containsExactly("탐방", "식음", "관광");
		assertThat(items).extracting(ItemRow::durationMin).containsExactly(90, 60, 40);
		assertThat(items).extracting(ItemRow::source).containsExactly("PLAN_A_공단", "PLAN_B_팀조사", "PLAN_B_공공");
		assertThat(items).extracting(ItemRow::sourceUrl).containsOnlyNulls();
		assertThat(items).extracting(ItemRow::completed).containsOnly(false);
		assertThat(items).extracting(ItemRow::recommendReason).containsOnlyNulls();
		assertThat(items).extracting(ItemRow::addedVia).containsOnly("initial");
		assertThat(items).extracting(ItemRow::travelEstimated).containsExactly(true, true, false);
		assertThat(items.get(0).travelTimeToNextMin()).isNotNull();
		assertThat(items.get(1).travelTimeToNextMin()).isNotNull();
		assertThat(items.get(2).travelTimeToNextMin()).isNull();
	}

	@Test
	@DisplayName("AC-A2 시각 관계식: arrival_1 = departure + originTravelMin, departure_k = arrival_k + duration, arrival_{k+1} = departure_k + travelToNext_k")
	void itemTimesFollowRecurrence() throws Exception {
		Created created = createFull();
		JourneyRow journey = journeyRow(created.journeyId());
		List<ItemRow> items = itemRows(created.journeyId());

		assertThat(instant(items.get(0).arrivalTime()))
				.isEqualTo(instant(journey.departureTime().plusMinutes(journey.originTravelMin())));
		for (int k = 0; k < items.size(); k++) {
			ItemRow item = items.get(k);
			assertThat(instant(item.departureTime())).as("departure_%d", k + 1)
					.isEqualTo(instant(item.arrivalTime().plusMinutes(item.durationMin())));
			if (k + 1 < items.size()) {
				assertThat(instant(items.get(k + 1).arrivalTime())).as("arrival_%d", k + 2)
						.isEqualTo(instant(item.departureTime().plusMinutes(item.travelTimeToNextMin() + REST_MIN)));
			}
		}
	}

	// ---- AC-A3 ----

	@Test
	@DisplayName("AC-A3 응답 = DB: 헤더 값, items[k] 전 필드(itemId 포함), origin, timing, returnArrivalTime, memo")
	void responseMatchesDatabase() throws Exception {
		Created created = createFull();
		JsonNode data = created.data();
		JourneyRow journey = journeyRow(created.journeyId());
		List<ItemRow> items = itemRows(created.journeyId());

		assertThat(data.get("title").stringValue()).isEqualTo(journey.title());
		assertThat(data.get("region").stringValue()).isEqualTo("NAEJANGSAN");
		assertThat(data.get("status").stringValue()).isEqualTo("PLANNING");
		assertThat(data.get("durationType").stringValue()).isEqualTo("DAY_TRIP");
		assertThat(data.get("transport").stringValue()).isEqualTo("PRIVATE_CAR");
		assertThat(data.get("startDate").stringValue()).isEqualTo(journey.startDate().toString());
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo(journey.reasonStatus());
		assertThat(data.get("memo").isNull()).isTrue();
		assertThat(data.get("origin").get("name").stringValue()).isEqualTo(journey.originName());
		assertThat(data.get("origin").get("point").get("lat").doubleValue()).isEqualTo(journey.originLat());
		assertThat(data.get("origin").get("point").get("lng").doubleValue()).isEqualTo(journey.originLng());
		JsonNode timing = data.get("timing");
		assertThat(instantOf(timing.get("departureTime"))).isEqualTo(instant(journey.departureTime()));
		assertThat(timing.get("originTravelMin").intValue()).isEqualTo(journey.originTravelMin());
		assertThat(timing.get("originTravelEstimated").booleanValue()).isEqualTo(journey.originTravelEstimated());
		assertThat(timing.get("returnTravelMin").intValue()).isEqualTo(journey.returnTravelMin());
		assertThat(timing.get("returnTravelEstimated").booleanValue()).isEqualTo(journey.returnTravelEstimated());
		ItemRow last = items.get(items.size() - 1);
		assertThat(instantOf(timing.get("returnArrivalTime")))
				.isEqualTo(instant(last.departureTime().plusMinutes(journey.returnTravelMin())));
		assertThat(data.get("items").size()).isEqualTo(3);
		for (int k = 0; k < items.size(); k++) {
			assertItemMatches(data.get("items").get(k), items.get(k));
		}
	}

	private void assertItemMatches(JsonNode json, ItemRow row) {
		assertThat(json.get("itemId").longValue()).isEqualTo(row.itemId());
		assertThat(json.get("seqNo").intValue()).isEqualTo(row.seqNo());
		assertThat(json.get("placeType").stringValue()).isEqualTo(row.placeType().equals("park_course") ? "PARK_COURSE"
				: "LOCAL_POI");
		assertThat(json.get("placeRefId").longValue()).isEqualTo(row.placeRefId());
		assertThat(json.get("placeName").stringValue()).isEqualTo(row.placeName());
		assertThat(json.get("lat").doubleValue()).isEqualTo(row.lat());
		assertThat(json.get("lng").doubleValue()).isEqualTo(row.lng());
		assertThat(instantOf(json.get("arrivalTime"))).isEqualTo(instant(row.arrivalTime()));
		assertThat(instantOf(json.get("departureTime"))).isEqualTo(instant(row.departureTime()));
		assertThat(json.get("durationMin").intValue()).isEqualTo(row.durationMin());
		if (row.travelTimeToNextMin() == null) {
			assertThat(json.get("travelTimeToNextMin").isNull()).isTrue();
		}
		else {
			assertThat(json.get("travelTimeToNextMin").intValue()).isEqualTo(row.travelTimeToNextMin());
		}
		assertThat(json.get("travelEstimated").booleanValue()).isEqualTo(row.travelEstimated());
		assertThat(json.get("completed").booleanValue()).isEqualTo(row.completed());
		assertThat(json.get("recommendReason").isNull()).isTrue();
		assertThat(json.get("sourceUrl").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-A3 segments 3개 (0,1,origin_travel_min,true),(1,2,item1.next,true),(2,3,item2.next,item2.estimated), routeEstimated=true, mapRoute 4점=[origin, 항목 1..3]")
	void segmentsAndMapRouteFollowTheItems() throws Exception {
		Created created = createFull();
		JsonNode data = created.data();
		JourneyRow journey = journeyRow(created.journeyId());
		List<ItemRow> items = itemRows(created.journeyId());

		JsonNode segments = data.get("segments");
		assertThat(segments.size()).isEqualTo(3);
		assertSegment(segments.get(0), 0, 1, journey.originTravelMin(), journey.originTravelEstimated());
		assertSegment(segments.get(1), 1, 2, items.get(0).travelTimeToNextMin(), items.get(0).travelEstimated());
		// Handoff 6.1 A3 본문은 (2,3,item2.next,false) 로 적혀 있으나 2.8 매핑식·A2(travel_estimated=true,true,false)·계약 예시는
		// 항목 2 의 travelEstimated(true) 를 쓴다 → 2.8 을 따른다(증거 파일 메모 참조).
		assertSegment(segments.get(2), 2, 3, items.get(1).travelTimeToNextMin(), items.get(1).travelEstimated());
		assertThat(data.get("routeEstimated").booleanValue()).isTrue();
		JsonNode mapRoute = data.get("mapRoute");
		assertThat(mapRoute.size()).isEqualTo(4);
		assertThat(mapRoute.get(0).get("lat").doubleValue()).isEqualTo(journey.originLat());
		assertThat(mapRoute.get(0).get("lng").doubleValue()).isEqualTo(journey.originLng());
		for (int k = 0; k < items.size(); k++) {
			assertThat(mapRoute.get(k + 1).get("lat").doubleValue()).isEqualTo(items.get(k).lat());
			assertThat(mapRoute.get(k + 1).get("lng").doubleValue()).isEqualTo(items.get(k).lng());
		}
	}

	private void assertSegment(JsonNode segment, int from, int to, int duration, boolean estimated) {
		assertThat(segment.get("fromSeqNo").intValue()).isEqualTo(from);
		assertThat(segment.get("toSeqNo").intValue()).isEqualTo(to);
		assertThat(segment.get("durationMin").intValue()).isEqualTo(duration);
		assertThat(segment.get("estimated").booleanValue()).isEqualTo(estimated);
	}

	// ---- AC-A4 / A5 / A6 ----

	@Test
	@DisplayName("AC-A4 data 가 journey.create.json /responses/201/data 와 키 집합·items 길이(3)가 같고 null 값 키가 존재한다")
	void matchesContractShape() throws Exception {
		JsonNode data = createFull().data();

		ContractAssertions.assertSameShape(data, ApiJson.contract(CONTRACT).at(CONTRACT_DATA), "data");
		assertThat(data.has("memo")).isTrue();
		assertThat(data.get("memo").isNull()).isTrue();
		for (JsonNode item : data.get("items")) {
			assertThat(item.has("recommendReason")).isTrue();
			assertThat(item.get("recommendReason").isNull()).isTrue();
			assertThat(item.has("sourceUrl")).isTrue();
			assertThat(item.get("sourceUrl").isNull()).isTrue();
		}
		assertThat(data.get("items").get(2).has("travelTimeToNextMin")).isTrue();
		assertThat(data.get("items").get(2).get("travelTimeToNextMin").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-A5 값 규칙: PENDING, recommendReason=null, completed=false, INITIAL, PLANNING, itemId non-null, journeyId 는 UUID 이고 스텁 고정값이 아니다")
	void followsValueRules() throws Exception {
		JsonNode data = createFull().data();

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(data.get("status").stringValue()).isEqualTo("PLANNING");
		for (JsonNode item : data.get("items")) {
			assertThat(item.get("recommendReason").isNull()).isTrue();
			assertThat(item.get("completed").booleanValue()).isFalse();
			assertThat(item.get("addedVia").stringValue()).isEqualTo("INITIAL");
			assertThat(item.get("itemId").isNull()).isFalse();
		}
		String journeyId = data.get("journeyId").stringValue();
		assertThatCode(() -> UUID.fromString(journeyId)).doesNotThrowAnyException();
		assertThat(journeyId).isNotEqualTo("00000000-0000-4000-8000-000000000001");
	}

	@Test
	@DisplayName("AC-A6 시각 문자열이 +09:00 으로 끝나고 createdAt·updatedAt 은 null 이 아니며 ISO 로 파싱된다")
	void timestampsAreKstAndAuditFieldsPresent() throws Exception {
		JsonNode data = createFull().data();

		assertThat(data.get("timing").get("departureTime").stringValue()).endsWith("+09:00");
		assertThat(data.get("timing").get("returnArrivalTime").stringValue()).endsWith("+09:00");
		for (JsonNode item : data.get("items")) {
			assertThat(item.get("arrivalTime").stringValue()).endsWith("+09:00");
			assertThat(item.get("departureTime").stringValue()).endsWith("+09:00");
		}
		assertThat(data.get("createdAt").isNull()).isFalse();
		assertThat(data.get("updatedAt").isNull()).isFalse();
		assertThatCode(() -> OffsetDateTime.parse(data.get("createdAt").stringValue())).doesNotThrowAnyException();
		assertThatCode(() -> OffsetDateTime.parse(data.get("updatedAt").stringValue())).doesNotThrowAnyException();
	}

	// ---- AC-A7 ~ A13 ----

	@Test
	@DisplayName("AC-A7 DEOGYUSAN 세션 → 201, title 덕유산 국립공원 당일여행, region DEOGYUSAN, place_ref_id 900101/900102/900103")
	void deogyusanSession() throws Exception {
		Created created = create(SessionRow.full().withRegion("덕유산"));

		assertThat(created.data().get("title").stringValue()).isEqualTo("덕유산 국립공원 당일여행");
		assertThat(created.data().get("region").stringValue()).isEqualTo("DEOGYUSAN");
		assertThat(journeyRow(created.journeyId()).region()).isEqualTo("덕유산");
		assertThat(itemRows(created.journeyId())).extracting(ItemRow::placeRefId)
				.containsExactly(900101L, 900102L, 900103L);
	}

	@Test
	@DisplayName("AC-A8 성공 후 session_condition 행은 호출 전후 같고 journey.session_id 가 그 세션을 가리킨다")
	void leavesSessionUntouched() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		Map<String, Object> before = sessionRow(sessionId);

		JsonNode data = createJourneyData(owner, sessionId);

		assertThat(sessionRow(sessionId)).isEqualTo(before);
		assertThat(journeyRow(data.get("journeyId").stringValue()).sessionId()).isEqualTo(sessionId);
	}

	@Test
	@DisplayName("AC-A9 같은 sessionId 로 2회 호출 → 서로 다른 journeyId, journey 행 2개, journey_item 합 6 (멱등 아님)")
	void repeatedCallsCreateNewJourneys() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());

		JsonNode first = createJourneyData(owner, sessionId);
		JsonNode second = createJourneyData(owner, sessionId);

		String firstId = first.get("journeyId").stringValue();
		String secondId = second.get("journeyId").stringValue();
		assertThat(firstId).isNotEqualTo(secondId);
		assertThat(journeyRowsOfSession(sessionId)).hasSize(2);
		assertThat(itemRows(firstId).size() + itemRows(secondId).size()).isEqualTo(6);
	}

	@Test
	@DisplayName("AC-A10 Step E 비동기 시작: 게이트가 닫힌 동안 ReasonGeneration.generate 가 정확히 1회 진입하고(awaitCalls(1)), reason_status 는 응답 시점·진입 직후 모두 PENDING 이다")
	void startsStepEAsynchronouslyWithClosedGate() throws Exception {
		Created created = createFull();

		assertThat(created.data().get("reasonStatus").stringValue()).isEqualTo("PENDING");
		reasonGeneration.awaitCalls(1);
		assertThat(reasonGeneration.count()).isEqualTo(1);
		assertThat(journeyRow(created.journeyId()).reasonStatus()).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("AC-A11 ONE_NIGHT 세션 → 201, 제목 1박2일 여행, duration_type 1박2일, 모든 시각이 start_date 와 같은 날(+09:00), 구성은 A2 와 같다")
	void oneNightIsTreatedAsSingleDay() throws Exception {
		Created created = create(SessionRow.full().withDurationType("1박2일"));
		JsonNode data = created.data();

		assertThat(data.get("title").stringValue()).isEqualTo("내장산 국립공원 1박2일 여행");
		JourneyRow journey = journeyRow(created.journeyId());
		assertThat(journey.durationType()).isEqualTo("1박2일");
		List<OffsetDateTime> times = new ArrayList<>();
		times.add(OffsetDateTime.parse(data.get("timing").get("departureTime").stringValue()));
		times.add(OffsetDateTime.parse(data.get("timing").get("returnArrivalTime").stringValue()));
		for (JsonNode item : data.get("items")) {
			times.add(OffsetDateTime.parse(item.get("arrivalTime").stringValue()));
			times.add(OffsetDateTime.parse(item.get("departureTime").stringValue()));
		}
		assertThat(times).allSatisfy(time -> assertThat(time.toLocalDate()).isEqualTo(journey.startDate()));
		assertThat(itemRows(created.journeyId())).extracting(ItemRow::placeRefId)
				.containsExactlyElementsOf(NAEJANGSAN_REFS);
		assertThat(itemRows(created.journeyId())).extracting(ItemRow::durationMin).containsExactly(90, 60, 40);
	}

	@Test
	@DisplayName("AC-A12 duration_type NULL → 201, journey.duration_type NULL, 응답 durationType 키는 존재하며 null, 제목은 당일여행")
	void nullDurationTypeIsAllowed() throws Exception {
		Created created = create(SessionRow.full().withDurationType(null));

		assertThat(journeyRow(created.journeyId()).durationType()).isNull();
		assertThat(created.data().has("durationType")).isTrue();
		assertThat(created.data().get("durationType").isNull()).isTrue();
		assertThat(created.data().get("title").stringValue()).isEqualTo("내장산 국립공원 당일여행");
	}

	@Test
	@DisplayName("AC-A13 기본값 end-to-end: date·시간·transport·walk 가 NULL, 좌표+권역만 → 201, 오늘(서울), 09:00 출발, 자차, 귀가 ≤ 18:00")
	void appliesDefaultsEndToEnd() throws Exception {
		LocalDate before = LocalDate.now(SEOUL);
		Created created = create(SessionRow.blank().withRegion("내장산").withCoordinates(35.847, 127.13));
		LocalDate after = LocalDate.now(SEOUL);

		JourneyRow journey = journeyRow(created.journeyId());
		assertThat(journey.startDate()).isIn(before, after);
		assertThat(instant(journey.departureTime()))
				.isEqualTo(journey.startDate().atTime(9, 0).atZone(SEOUL).toInstant());
		assertThat(journey.transport()).isEqualTo("자차");
		Instant deadline = journey.startDate().atTime(18, 0).atZone(SEOUL).toInstant();
		assertThat(instantOf(created.data().get("timing").get("returnArrivalTime"))).isBeforeOrEqualTo(deadline);
		assertThat(journey.originName()).isEqualTo("출발지");
	}

	// ---- AC-Q4 회귀 ----

	@Test
	@DisplayName("AC-Q4 fake 프로필 컨텍스트에 JourneyEngine 빈 1개, Clock 빈 1개 (Clock 을 새로 만들지 않았다)")
	void contextHasSingleEngineAndClock() {
		assertThat(context.getBeansOfType(JourneyEngine.class)).hasSize(1);
		assertThat(context.getBeansOfType(Clock.class)).hasSize(1);
	}

	// ---- AC-F ----

	@Test
	@DisplayName("AC-F1·F12 토큰 없이 POST → 401 UNAUTHORIZED, 계약 401 과 같음, 포트 호출 0, journey 행 불변")
	void withoutTokenIsUnauthorized() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		int before = countJourneys();

		MvcResult result = postJourney(null, journeyBody(sessionId));

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, CONTRACT, "/responses/401");
		assertNoPortCalls();
		assertThat(countJourneys()).isEqualTo(before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-F2 만료·위조 토큰 → 401, 포트 호출 0, journey 행 불변")
	void badTokensAreUnauthorized(String description, String token) throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		int before = countJourneys();

		ApiJson.errorWithDefaultMessage(postJourney(token, journeyBody(sessionId)), ErrorCode.UNAUTHORIZED);

		assertNoPortCalls();
		assertThat(countJourneys()).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-F3·F11·F12 남의 세션 → 403 FORBIDDEN, 계약 403 과 같음, 포트 0, 행 불변, 본문에 A 의 userId·출발지 없음")
	void otherUsersSessionIsForbidden() throws Exception {
		Caller userA = newGuest();
		Caller userB = newGuest();
		String sessionId = insertSessionRow(userA.userId(), SessionRow.full().withDeparturePoint("비밀A출발지"));
		int before = countJourneys();

		MvcResult result = createJourney(userB, sessionId);

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, CONTRACT, "/responses/403");
		ContractAssertions.assertNoLeak(result, userA.userId(), "비밀A출발지", userB.token());
		assertNoPortCalls();
		assertThat(countJourneys()).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-F4 소유자 NULL 세션 → 403, 포트 0, 행 불변")
	void sessionWithoutOwnerIsForbidden() throws Exception {
		Caller caller = newGuest();
		String sessionId = insertSessionRow(null, SessionRow.full());
		int before = countJourneys();

		MvcResult result = createJourney(caller, sessionId);

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, CONTRACT, "/responses/403");
		assertNoPortCalls();
		assertThat(countJourneys()).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-F5·F12 없는 sessionId → 404 SESSION_NOT_FOUND, 계약 404 와 같음, 포트 0, 행 불변")
	void missingSessionIsNotFound() throws Exception {
		Caller caller = newGuest();
		int before = countJourneys();

		MvcResult result = createJourney(caller, UUID.randomUUID().toString());

		ContractAssertions.assertContractError(result, ErrorCode.SESSION_NOT_FOUND, CONTRACT, "/responses/404");
		assertNoPortCalls();
		assertThat(countJourneys()).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-F8 사칭 방지: B 토큰 + X-User-Id: A 로 A 의 세션 → 403")
	void userIdHeaderCannotImpersonateOwner() throws Exception {
		Caller userA = newGuest();
		Caller userB = newGuest();
		String sessionId = insertSessionRow(userA.userId(), SessionRow.full());

		MvcResult result = mockMvc.perform(withToken(post(JOURNEYS_URL), userB.token())
				.header("X-User-Id", userA.userId()).contentType(MediaType.APPLICATION_JSON)
				.content(journeyBody(sessionId))).andReturn();

		ApiJson.error(result, ErrorCode.FORBIDDEN);
		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-F8 토큰 없이 X-User-Id 헤더만 → 401")
	void userIdHeaderAloneIsUnauthorized() throws Exception {
		Caller userA = newGuest();
		String sessionId = insertSessionRow(userA.userId(), SessionRow.full());

		MvcResult result = mockMvc.perform(post(JOURNEYS_URL).header("X-User-Id", userA.userId())
				.contentType(MediaType.APPLICATION_JSON).content(journeyBody(sessionId))).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-F9 승격 연속성: 게스트의 세션 → AUTH-01 승격 → 새 회원 토큰으로 JRN-01 → 201, journey.user_id = 기존 userId")
	void upgradedMemberKeepsOwnership() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionRow(guest.userId(), SessionRow.full());
		Caller member = upgrade(guest);

		JsonNode data = createJourneyData(member, sessionId);

		assertThat(member.userId()).isEqualTo(guest.userId());
		assertThat(journeyRow(data.get("journeyId").stringValue()).userId()).isEqualTo(guest.userId());
	}

	@Test
	@DisplayName("AC-F11 성공 응답 본문에 토큰·스택트레이스가 없다")
	void successResponseDoesNotLeak() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());

		MvcResult result = createJourney(owner, sessionId);

		ApiJson.successData(result, 201);
		ContractAssertions.assertNoLeak(result, owner.token(), owner.userId());
	}

	// ---- AC-R ----

	@Test
	@DisplayName("AC-R1 같은 세션으로 2회 → title·origin·출발 시각·항목·귀가 값이 같다 (id·생성 시각 제외)")
	void sameSessionTwiceGivesSameContent() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());

		String first = createJourneyData(owner, sessionId).get("journeyId").stringValue();
		String second = createJourneyData(owner, sessionId).get("journeyId").stringValue();

		assertThat(contentOf(second)).isEqualTo(contentOf(first));
	}

	@Test
	@DisplayName("AC-R2 내용이 같은 서로 다른 두 세션 → 같은 구성")
	void identicalSessionsGiveSameContent() throws Exception {
		String first = createFull().journeyId();
		String second = createFull().journeyId();

		assertThat(contentOf(second)).isEqualTo(contentOf(first));
	}

	// ---- AC-L2 ----

	@Test
	@DisplayName("AC-L2 [PERF] journey.create.display_ms: 첫 호출(콜드)과 이후 5회를 읽어 출력한다 (Fake 포트, Testcontainers PostgreSQL, 기준 10초)")
	void reportsDisplayMilliseconds(TestReporter reporter) throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		List<Long> measured = new ArrayList<>();

		for (int call = 0; call < 6; call++) {
			try (LogCapture logs = LogCapture.of(com.npjourney.pipeline.orchestration.JourneyOrchestrator.class)) {
				createJourneyData(owner, sessionId);
				List<String> lines = logs.messages().stream().filter(line -> line.contains("display_ms=")).toList();
				assertThat(lines).hasSize(1);
				Matcher matcher = DISPLAY_MS.matcher(lines.get(0));
				assertThat(matcher.find()).as(lines.get(0)).isTrue();
				measured.add(Long.parseLong(matcher.group(1)));
			}
		}

		for (int call = 0; call < measured.size(); call++) {
			String label = call == 0 ? "cold" : "warm#" + call;
			String line = "[PERF] journey.create.display_ms=" + measured.get(call) + " (" + label + ")";
			System.out.println(line);
			reporter.publishEntry("journey.create.display_ms." + label, String.valueOf(measured.get(call)));
		}
		assertThat(measured).hasSize(6).allSatisfy(ms -> assertThat(ms).isLessThan(10_000L));
	}
}
