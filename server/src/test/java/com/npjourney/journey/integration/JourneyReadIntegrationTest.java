package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.session.support.ContractAssertions;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * JRN-02 상세 조회와 JRN-02~05 공통 보안·시각·계약(AC-JR-G1~G7, T2~T4, W1~W6, C4, L7).
 * 읽기 테스트의 사전 데이터는 {@link JourneyDbFixtures} 로 직접 넣는다(쓰기 API 결함이 번지지 않게). JRN-01 응답과의
 * 비교가 필요한 테스트만 JRN-01 을 호출하며, 이때 Step E 는 게이트가 닫혀 PENDING 으로 남는다.
 */
@DisplayName("JRN-02 상세·응답 시각·보안·계약 (통합: 실제 Security·PostgreSQL, 직접 삽입 픽스처)")
class JourneyReadIntegrationTest extends JourneyIntegrationSupport {

	private static final String CREATE_CONTRACT = "journey.create.json";
	private static final String CREATE_DATA = "/responses/201/data";
	private static final ZoneOffset KST = ZoneOffset.ofHours(9);
	// 통합 픽스처 restLevel "자주" → restMin 30 (PlanInputAssembler.restMinOf), 방문 사이 간격
	private static final int REST_MIN = 30;

	private UUID insertOwned(Caller owner, int itemCount) {
		return fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()), itemCount);
	}

	private JsonNode getData(Caller caller, UUID journeyId) throws Exception {
		return ApiJson.successData(getJourney(caller.token(), journeyId.toString()), 200);
	}

	private MvcResult call(String method, String token, String journeyId) throws Exception {
		return switch (method) {
			case "GET" -> getJourney(token, journeyId);
			case "PATCH" -> patchStatusTo(token, journeyId, "IN_PROGRESS");
			case "PUT" -> putMemoText(token, journeyId, "새 메모");
			default -> throw new IllegalArgumentException(method);
		};
	}

	private static String contractOf(String method) {
		return switch (method) {
			case "GET" -> "journey.get.json";
			case "PATCH" -> "journey.status.json";
			case "PUT" -> "journey.memo.json";
			default -> throw new IllegalArgumentException(method);
		};
	}

	private static void assertSeoulOffset(JsonNode time, String what) {
		assertThat(time.isNull()).as("%s 는 null 이 아니다", what).isFalse();
		String text = time.stringValue();
		assertThat(text).as(what).endsWith("+09:00");
		assertThat(OffsetDateTime.parse(text).getOffset()).as(what).isEqualTo(KST);
	}

	private static void assertAllTimesAreSeoul(JsonNode data) {
		assertSeoulOffset(data.get("createdAt"), "createdAt");
		assertSeoulOffset(data.get("updatedAt"), "updatedAt");
		JsonNode timing = data.get("timing");
		assertSeoulOffset(timing.get("departureTime"), "timing.departureTime");
		assertSeoulOffset(timing.get("returnArrivalTime"), "timing.returnArrivalTime");
		for (int k = 0; k < data.get("items").size(); k++) {
			assertSeoulOffset(data.get("items").get(k).get("arrivalTime"), "items[" + k + "].arrivalTime");
			assertSeoulOffset(data.get("items").get(k).get("departureTime"), "items[" + k + "].departureTime");
		}
	}

	// ---- AC-JR-G ----

	@Test
	@DisplayName("AC-JR-G1 JRN-01 로 만든 본인 Journey: 헤더·origin·timing(returnArrivalTime)·items(itemId 포함 18필드)·segments·routeEstimated·mapRoute 가 DB 행과 같다")
	void returnsValuesEqualToDatabase() throws Exception {
		NewJourney created = createFullJourney();

		MvcResult result = getJourney(created.owner().token(), created.journeyId());

		JsonNode data = ApiJson.successData(result, 200);
		assertResponseMatchesDatabase(data, created.journeyId());
		assertThat(data.get("items").size()).isEqualTo(3);
		assertThat(data.get("segments").size()).isEqualTo(3);
		assertThat(data.get("mapRoute").size()).isEqualTo(4);
		ContractAssertions.assertNoLeak(result, created.owner().token(), created.owner().userId());
	}

	@Test
	@DisplayName("AC-JR-G2 JRN-01 응답과 같은 키 집합(items 길이 3 포함)이고 createdAt·updatedAt(1초 이내)을 뺀 값이 모두 같다")
	void hasSameShapeAndValuesAsCreateResponse() throws Exception {
		NewJourney created = createFullJourney();

		JsonNode got = getData(created.owner(), UUID.fromString(created.journeyId()));

		ContractAssertions.assertSameShape(got, created.data(), "data");
		ContractAssertions.assertSameShape(got, ApiJson.contract(CREATE_CONTRACT).at(CREATE_DATA), "data");
		assertThat(Duration.between(instantOf(got.get("createdAt")), instantOf(created.data().get("createdAt"))).abs())
				.isLessThan(Duration.ofSeconds(1));
		assertThat(Duration.between(instantOf(got.get("updatedAt")), instantOf(created.data().get("updatedAt"))).abs())
				.isLessThan(Duration.ofSeconds(1));
		ObjectNode gotWithoutAudit = (ObjectNode) got.deepCopy();
		gotWithoutAudit.remove("createdAt");
		gotWithoutAudit.remove("updatedAt");
		ObjectNode createdWithoutAudit = (ObjectNode) created.data().deepCopy();
		createdWithoutAudit.remove("createdAt");
		createdWithoutAudit.remove("updatedAt");
		assertThat(gotWithoutAudit).isEqualTo(createdWithoutAudit);
	}

	@ParameterizedTest(name = "[{index}] reason_status={0}")
	@CsvSource({"PENDING", "DONE", "FAILED"})
	@DisplayName("AC-JR-G3 reason_status 별: reasonStatus 가 같고 DONE 의 추천 이유는 저장된 문구, PENDING·FAILED 는 null")
	void reflectsReasonStatusAndStoredReasons(String reasonStatus) throws Exception {
		Caller owner = newGuest();
		boolean done = reasonStatus.equals("DONE");
		List<ItemSpec> items = List.of(
				ItemSpec.standard(1, false).withRecommendReason(done ? "첫째 이유" : null),
				ItemSpec.standard(2, false).withRecommendReason(done ? "둘째 이유" : null),
				ItemSpec.standard(3, true).withRecommendReason(done ? "셋째 이유" : null));
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withReasonStatus(reasonStatus), items);

		JsonNode data = getData(owner, id);

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo(reasonStatus);
		for (int k = 0; k < 3; k++) {
			JsonNode reason = data.get("items").get(k).get("recommendReason");
			if (done) {
				assertThat(reason.stringValue()).isEqualTo(List.of("첫째 이유", "둘째 이유", "셋째 이유").get(k));
			}
			else {
				assertThat(reason.isNull()).isTrue();
			}
		}
		assertResponseMatchesDatabase(data, id.toString());
	}

	@Test
	@DisplayName("AC-JR-G4 null 안전: 출발지 좌표·출발 시각이 NULL 이고 항목이 0개 → 200, origin·timing 은 null, items·segments·mapRoute 는 [], 17개 키는 모두 존재한다")
	void handlesNullDepartureAndNoItems() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withoutDeparture(), 0);

		JsonNode data = getData(owner, id);

		assertThat(data.get("origin").isNull()).isTrue();
		assertThat(data.get("timing").isNull()).isTrue();
		assertThat(data.get("items").isArray()).isTrue();
		assertThat(data.get("items").size()).isZero();
		assertThat(data.get("segments").size()).isZero();
		assertThat(data.get("mapRoute").size()).isZero();
		assertThat(data.get("routeEstimated").booleanValue()).isFalse();
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(CREATE_CONTRACT, CREATE_DATA));
		assertResponseMatchesDatabase(data, id.toString());
	}

	@Test
	@DisplayName("AC-JR-G4 null 안전: title·duration_type·transport·start_date 가 NULL 이어도 200 이고 해당 키는 null 로 존재한다")
	void handlesNullOptionalHeaderColumns() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withoutOptionalHeader(), 2);

		JsonNode data = getData(owner, id);

		for (String key : List.of("title", "durationType", "transport", "startDate")) {
			assertThat(data.has(key)).as("키 %s", key).isTrue();
			assertThat(data.get(key).isNull()).as("%s 는 null", key).isTrue();
		}
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(CREATE_CONTRACT, CREATE_DATA));
		assertResponseMatchesDatabase(data, id.toString());
	}

	@Test
	@DisplayName("AC-JR-G4 null 안전: source·source_url 이 NULL 인 항목 → source·sourceUrl 키는 존재하며 null")
	void handlesItemWithoutSource() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()),
				List.of(ItemSpec.standard(1, true).withoutSource()));

		JsonNode item = getData(owner, id).get("items").get(0);

		assertThat(item.has("source")).isTrue();
		assertThat(item.get("source").isNull()).isTrue();
		assertThat(item.has("sourceUrl")).isTrue();
		assertThat(item.get("sourceUrl").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-JR-G5 seq_no 를 3,1,2 순으로 삽입해도 items·segments·mapRoute 는 seqNo 오름차순이다")
	void sortsBySeqNo() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()), List.of(
				ItemSpec.standard(3, true), ItemSpec.standard(1, false), ItemSpec.standard(2, false)));

		JsonNode data = getData(owner, id);

		assertThat(data.get("items")).extracting(item -> item.get("seqNo").intValue()).containsExactly(1, 2, 3);
		assertThat(data.get("segments")).extracting(segment -> segment.get("fromSeqNo").intValue())
				.containsExactly(0, 1, 2);
		assertThat(data.get("segments")).extracting(segment -> segment.get("toSeqNo").intValue())
				.containsExactly(1, 2, 3);
		assertThat(data.get("mapRoute")).extracting(point -> point.get("lat").doubleValue())
				.containsExactly(35.847, 35.41, 35.42, 35.43);
		assertResponseMatchesDatabase(data, id.toString());
	}

	@Test
	@DisplayName("AC-JR-G6 쿼리 수: 항목 1개와 5개 Journey 의 GET 은 SQL 문장 수가 같고(≤ 2) 컬렉션 지연 로딩이 0 이다")
	void queryCountDoesNotDependOnItemCount() throws Exception {
		Caller owner = newGuest();
		UUID one = insertOwned(owner, 1);
		UUID five = insertOwned(owner, 5);

		queries.clear();
		getData(owner, one);
		long statementsForOne = queries.preparedStatementCount();
		long collectionFetchesForOne = queries.collectionFetchCount();
		queries.clear();
		getData(owner, five);
		long statementsForFive = queries.preparedStatementCount();
		long collectionFetchesForFive = queries.collectionFetchCount();

		assertThat(statementsForFive).isEqualTo(statementsForOne);
		assertThat(statementsForOne).isBetween(1L, 2L);
		assertThat(collectionFetchesForOne).isZero();
		assertThat(collectionFetchesForFive).isZero();
	}

	@Test
	@DisplayName("AC-JR-G7 is_completed=true 항목과 memo 값이 completed·memo 로 나온다")
	void showsCompletedItemsAndMemo() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withMemo("오늘 단풍이 좋았다"),
				List.of(ItemSpec.standard(1, false), ItemSpec.standard(2, false).withCompleted(true),
						ItemSpec.standard(3, true)));

		JsonNode data = getData(owner, id);

		assertThat(data.get("memo").stringValue()).isEqualTo("오늘 단풍이 좋았다");
		assertThat(data.get("items")).extracting(item -> item.get("completed").booleanValue())
				.containsExactly(false, true, false);
	}

	// ---- AC-JR-T ----

	@Test
	@DisplayName("AC-JR-T2 DB 에 UTC 로 저장된 출발·도착·출발·createdAt·updatedAt 이 응답에서 +09:00 으로 끝나고, DB 에서 직접 읽은 값과 같은 순간이다")
	void normalizesUtcValuesFromDatabaseToSeoul() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()), 3);

		JsonNode data = getData(owner, id);

		JsonNode timing = data.get("timing");
		assertThat(timing.get("departureTime").stringValue()).isEqualTo("2026-10-17T09:00:00+09:00");
		assertThat(data.get("items").get(0).get("arrivalTime").stringValue()).isEqualTo("2026-10-17T09:30:00+09:00");
		assertThat(data.get("items").get(0).get("departureTime").stringValue()).isEqualTo("2026-10-17T10:00:00+09:00");
		assertAllTimesAreSeoul(data);
		OffsetDateTime dbDeparture = jdbc.queryForObject(
				"select departure_time from journey where journey_id = cast(? as uuid)", OffsetDateTime.class,
				id.toString());
		OffsetDateTime dbCreated = jdbc.queryForObject(
				"select created_at from journey where journey_id = cast(? as uuid)", OffsetDateTime.class,
				id.toString());
		OffsetDateTime dbUpdated = updatedAtOf(id.toString());
		assertThat(instantOf(timing.get("departureTime"))).isEqualTo(dbDeparture.toInstant());
		assertThat(instantOf(data.get("createdAt"))).isEqualTo(dbCreated.toInstant());
		assertThat(instantOf(data.get("updatedAt"))).isEqualTo(dbUpdated.toInstant());
		List<ItemRow> rows = itemRows(id.toString());
		for (int k = 0; k < rows.size(); k++) {
			OffsetDateTime dbArrival = jdbc.queryForObject(
					"select arrival_time from journey_item where item_id = ?", OffsetDateTime.class,
					rows.get(k).itemId());
			OffsetDateTime dbItemDeparture = jdbc.queryForObject(
					"select departure_time from journey_item where item_id = ?", OffsetDateTime.class,
					rows.get(k).itemId());
			assertThat(instantOf(data.get("items").get(k).get("arrivalTime"))).isEqualTo(dbArrival.toInstant());
			assertThat(instantOf(data.get("items").get(k).get("departureTime"))).isEqualTo(dbItemDeparture.toInstant());
		}
		OffsetDateTime lastDeparture = rows.get(2).departureTime();
		assertThat(instantOf(timing.get("returnArrivalTime")))
				.isEqualTo(lastDeparture.plusMinutes(60).toInstant());
	}

	@Test
	@DisplayName("AC-JR-T3 JRN-01 응답의 모든 시각(createdAt·updatedAt 포함)과 JRN-05 응답의 updatedAt 이 +09:00 오프셋이다")
	void createAndMemoResponsesUseSeoulOffset() throws Exception {
		NewJourney created = createFullJourney();
		assertAllTimesAreSeoul(created.data());

		JsonNode memoData = ApiJson.successData(putMemoText(created.owner().token(), created.journeyId(), "시각 확인"),
				200);

		assertAllTimesAreSeoul(memoData);
		assertSeoulOffset(memoData.get("updatedAt"), "JRN-05 updatedAt");
	}

	@Test
	@DisplayName("AC-JR-T4 GET 응답에서도 시각 관계가 유지된다: arrival_1 = 출발 + 출발지 이동, departure = arrival + 체류, arrival_{k+1} = departure_k + 이동, returnArrival = 마지막 출발 + 귀가")
	void timeRelationsHoldAfterNormalization() throws Exception {
		NewJourney created = createFullJourney();

		JsonNode data = getData(created.owner(), UUID.fromString(created.journeyId()));

		JsonNode timing = data.get("timing");
		JsonNode items = data.get("items");
		assertThat(instantOf(items.get(0).get("arrivalTime"))).isEqualTo(
				instantOf(timing.get("departureTime")).plusSeconds(60L * timing.get("originTravelMin").intValue()));
		for (int k = 0; k < items.size(); k++) {
			JsonNode item = items.get(k);
			assertThat(instantOf(item.get("departureTime"))).as("departure_%d", k + 1).isEqualTo(
					instantOf(item.get("arrivalTime")).plusSeconds(60L * item.get("durationMin").intValue()));
			if (k + 1 < items.size()) {
				assertThat(instantOf(items.get(k + 1).get("arrivalTime"))).as("arrival_%d", k + 2).isEqualTo(
						instantOf(item.get("departureTime")).plusSeconds(60L * (item.get("travelTimeToNextMin").intValue() + REST_MIN)));
			}
		}
		assertThat(instantOf(timing.get("returnArrivalTime"))).isEqualTo(instantOf(items.get(2).get("departureTime"))
				.plusSeconds(60L * timing.get("returnTravelMin").intValue()));
	}

	// ---- AC-JR-W ----

	@Test
	@DisplayName("AC-JR-W1 토큰 없음 → 4개 엔드포인트 모두 401 UNAUTHORIZED(계약 401), WWW-Authenticate: Bearer, DB 불변")
	void withoutTokenIsUnauthorized() throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwned(owner, 3);
		JourneyRow before = journeyRow(id.toString());
		OffsetDateTime updatedBefore = updatedAtOf(id.toString());

		for (String method : List.of("GET", "PATCH", "PUT")) {
			MvcResult result = call(method, null, id.toString());
			ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, contractOf(method), "/responses/401");
			assertThat(result.getResponse().getHeader("WWW-Authenticate")).startsWith("Bearer");
		}
		MvcResult list = listJourneys(null, null, null);
		ContractAssertions.assertContractError(list, ErrorCode.UNAUTHORIZED, "journey.list.json", "/responses/401");
		assertThat(journeyRow(id.toString())).isEqualTo(before);
		assertThat(updatedAtOf(id.toString())).isEqualTo(updatedBefore);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-JR-W1 만료·위조 토큰 → 4개 엔드포인트 모두 401, DB 불변")
	void badTokensAreUnauthorized(String description, String token) throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwned(owner, 3);
		JourneyRow before = journeyRow(id.toString());

		for (String method : List.of("GET", "PATCH", "PUT")) {
			ApiJson.errorWithDefaultMessage(call(method, token, id.toString()), ErrorCode.UNAUTHORIZED);
		}
		ApiJson.errorWithDefaultMessage(listJourneys(token, null, null), ErrorCode.UNAUTHORIZED);
		assertThat(journeyRow(id.toString())).isEqualTo(before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"GET", "PATCH", "PUT"})
	@DisplayName("AC-JR-W2 남의 Journey → 403 FORBIDDEN(data=null, 계약 403), 본문에 A 의 userId·제목·메모가 없고 PATCH·PUT 은 DB 불변")
	void otherUsersJourneyIsForbidden(String method) throws Exception {
		Caller userA = newGuest();
		Caller userB = newGuest();
		UUID id = fixtures.insertJourneyWithItems(
				JourneySpec.of(userA.userId()).withTitle("A의 비밀 제목").withMemo("A의비밀메모-77e1"), 3);
		JourneyRow before = journeyRow(id.toString());
		List<ItemRow> itemsBefore = itemRows(id.toString());
		OffsetDateTime updatedBefore = updatedAtOf(id.toString());

		MvcResult result = call(method, userB.token(), id.toString());

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, contractOf(method), "/responses/403");
		ContractAssertions.assertNoLeak(result, userA.userId(), "A의 비밀 제목", "A의비밀메모-77e1", userB.token());
		assertThat(journeyRow(id.toString())).isEqualTo(before);
		assertThat(itemRows(id.toString())).isEqualTo(itemsBefore);
		assertThat(updatedAtOf(id.toString())).isEqualTo(updatedBefore);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"GET", "PATCH", "PUT"})
	@DisplayName("AC-JR-W3 존재하지 않는 UUID → 404 JOURNEY_NOT_FOUND(메시지는 계약 404 와 같다)")
	void missingJourneyIsNotFound(String method) throws Exception {
		Caller owner = newGuest();

		MvcResult result = call(method, owner.token(), UUID.randomUUID().toString());

		ContractAssertions.assertContractError(result, ErrorCode.JOURNEY_NOT_FOUND, contractOf(method),
				"/responses/404");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"GET", "PATCH", "PUT"})
	@DisplayName("AC-JR-W3 소유자가 NULL 인 Journey 는 누구에게나 403 이고 PATCH·PUT 은 DB 불변이다")
	void journeyWithoutOwnerIsForbidden(String method) throws Exception {
		Caller caller = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(null).withMemo("주인 없는 메모"), 3);
		JourneyRow before = journeyRow(id.toString());

		MvcResult result = call(method, caller.token(), id.toString());

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, contractOf(method), "/responses/403");
		assertThat(journeyRow(id.toString())).isEqualTo(before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"GET", "PATCH", "PUT"})
	@DisplayName("AC-JR-W4 경로의 journeyId 가 UUID 형식이 아니면 400 INVALID_REQUEST(404·500 아님)")
	void malformedJourneyIdIsBadRequest(String method) throws Exception {
		Caller owner = newGuest();

		MvcResult result = call(method, owner.token(), "abc");

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("AC-JR-W5 사칭 방지: B 토큰 + X-User-Id: A 로 A 의 Journey → 403, JRN-03 에서 B 토큰 + userId=A → 403, 토큰 없이 헤더만 → 401")
	void headersAndQueryCannotImpersonateOwner() throws Exception {
		Caller userA = newGuest();
		Caller userB = newGuest();
		UUID id = insertOwned(userA, 3);

		MvcResult forbiddenDetail = mockMvc.perform(withToken(get(JOURNEYS_URL + "/" + id), userB.token())
				.header("X-User-Id", userA.userId())).andReturn();
		MvcResult forbiddenList = mockMvc.perform(withToken(get(JOURNEYS_URL), userB.token())
				.header("X-User-Id", userA.userId()).param("userId", userA.userId())).andReturn();
		MvcResult unauthorized = mockMvc
				.perform(get(JOURNEYS_URL + "/" + id).header("X-User-Id", userA.userId())).andReturn();

		ApiJson.error(forbiddenDetail, ErrorCode.FORBIDDEN);
		ApiJson.error(forbiddenList, ErrorCode.FORBIDDEN);
		ApiJson.errorWithDefaultMessage(unauthorized, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-JR-W6 승격 연속성: 게스트가 만든 Journey 를 AUTH-01 승격 후 새 회원 토큰으로 GET·PATCH·PUT → 모두 200")
	void upgradedMemberKeepsAccess() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionRow(guest.userId(), SessionRow.full());
		String id = createJourneyData(guest, sessionId).get("journeyId").stringValue();
		Caller member = upgrade(guest);

		JsonNode detail = ApiJson.successData(getJourney(member.token(), id), 200);
		JsonNode status = ApiJson.successData(patchStatusTo(member.token(), id, "IN_PROGRESS"), 200);
		JsonNode memo = ApiJson.successData(putMemoText(member.token(), id, "승격 후 메모"), 200);

		assertThat(member.userId()).isEqualTo(guest.userId());
		assertThat(detail.get("journeyId").stringValue()).isEqualTo(id);
		assertThat(status.get("status").stringValue()).isEqualTo("IN_PROGRESS");
		assertThat(memo.get("memo").stringValue()).isEqualTo("승격 후 메모");
	}

	// ---- AC-JR-L7 ----

	@Test
	@DisplayName("AC-JR-L7 승격 연속성: 게스트로 Journey 를 만든 뒤 승격하면 새 토큰의 목록에 기존 Journey 가 보인다")
	void upgradedMemberSeesGuestJourneyInList() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionRow(guest.userId(), SessionRow.full());
		String id = createJourneyData(guest, sessionId).get("journeyId").stringValue();
		Caller member = upgrade(guest);

		JsonNode list = ApiJson.successData(listJourneys(member.token(), null, null), 200);

		assertThat(list).extracting(item -> item.get("journeyId").stringValue()).contains(id);
	}

	// ---- AC-JR-C4 / C5 ----

	@Test
	@DisplayName("AC-JR-C4 실제 JRN-02·03·04·05 응답 data 가 계약 예시와 같은 키 집합이다(JRN-02·05 는 JRN-01 계약과도 같다)")
	void actualResponsesMatchContractShapes() throws Exception {
		NewJourney created = createFullJourney();
		Caller owner = created.owner();
		fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withStatus(JourneyDbFixtures.STATUS_IN_PROGRESS), 5);
		fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withStatus(JourneyDbFixtures.STATUS_COMPLETED), 4);

		JsonNode detail = ApiJson.successData(getJourney(owner.token(), created.journeyId()), 200);
		JsonNode list = ApiJson.successData(listJourneys(owner.token(), null, null), 200);
		JsonNode status = ApiJson.successData(patchStatusTo(owner.token(), created.journeyId(), "IN_PROGRESS"), 200);
		JsonNode memo = ApiJson.successData(putMemoText(owner.token(), created.journeyId(), "계약 확인"), 200);

		ContractAssertions.assertSameShape(detail, ApiJson.contract("journey.get.json").at("/responses/200/data"),
				"get.data");
		ContractAssertions.assertSameShape(list, ApiJson.contract("journey.list.json").at("/responses/200/data"),
				"list.data");
		ContractAssertions.assertSameShape(status, ApiJson.contract("journey.status.json").at("/responses/200/data"),
				"status.data");
		ContractAssertions.assertSameShape(memo, ApiJson.contract("journey.memo.json").at("/responses/200/data"),
				"memo.data");
		ContractAssertions.assertSameShape(memo, ApiJson.contract(CREATE_CONTRACT).at(CREATE_DATA), "memo.data");
	}

	@Test
	@DisplayName("AC-JR-C5 실제 400(UUID 형식) 응답이 계약 get.400.invalidId 와 code·message 가 같다")
	void invalidIdMatchesContract() throws Exception {
		Caller owner = newGuest();

		MvcResult result = getJourney(owner.token(), "abc");

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, "journey.get.json",
				"/responses/400/invalidId");
	}
}
