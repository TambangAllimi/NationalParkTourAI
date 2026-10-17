package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.session.support.ContractAssertions;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/** JRN-03 목록(AC-JR-L1~L6, L8). L7(승격 연속성)은 JourneyReadIntegrationTest 에 있다. */
@DisplayName("JRN-03 목록 (통합: 실제 Security·PostgreSQL, 직접 삽입 픽스처)")
class JourneyListIntegrationTest extends JourneyIntegrationSupport {

	private static final String LIST_CONTRACT = "journey.list.json";
	private static final Set<String> SUMMARY_KEYS = Set.of("journeyId", "title", "region", "status", "startDate",
			"itemCount");
	private static final OffsetDateTime BASE = OffsetDateTime.of(2026, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);

	/** 사용자 A: 계획중(3항목, 가장 오래됨)·진행중(1항목)·계획중(5항목, 가장 최근). 사용자 B: 1개. */
	private record Scenario(Caller userA, Caller userB, UUID oldestPlanning, UUID inProgress, UUID newestPlanning,
			UUID ofB) {
	}

	private Scenario arrange() throws Exception {
		Caller userA = newGuest();
		Caller userB = newGuest();
		UUID oldestPlanning = fixtures.insertJourneyWithItems(
				JourneySpec.of(userA.userId()).withTitle("가장 오래된 계획").withUpdatedAt(BASE.plusHours(1)), 3);
		UUID inProgress = fixtures.insertJourneyWithItems(JourneySpec.of(userA.userId()).withTitle("진행중 여행")
				.withStatus(JourneyDbFixtures.STATUS_IN_PROGRESS).withUpdatedAt(BASE.plusHours(2)), 1);
		UUID newestPlanning = fixtures.insertJourneyWithItems(
				JourneySpec.of(userA.userId()).withTitle("가장 최근 계획").withUpdatedAt(BASE.plusHours(3)), 5);
		UUID ofB = fixtures.insertJourneyWithItems(
				JourneySpec.of(userB.userId()).withTitle("B의 여행").withUpdatedAt(BASE.plusHours(4)), 2);
		return new Scenario(userA, userB, oldestPlanning, inProgress, newestPlanning, ofB);
	}

	private static List<String> idsOf(JsonNode list) {
		return list.valueStream().map(item -> item.get("journeyId").stringValue()).toList();
	}

	@Test
	@DisplayName("AC-JR-L1 쿼리 없이 호출하면 본인 Journey 만 최근 수정순으로 나오고 itemCount·키 집합이 맞으며 B 의 journeyId 는 어디에도 없다")
	void listsOwnJourneysNewestFirst() throws Exception {
		Scenario s = arrange();

		MvcResult result = listJourneys(s.userA().token(), null, null);

		JsonNode list = ApiJson.successData(result, 200);
		assertThat(idsOf(list)).containsExactly(s.newestPlanning().toString(), s.inProgress().toString(),
				s.oldestPlanning().toString());
		assertThat(list.valueStream().map(item -> item.get("itemCount").intValue()).toList()).containsExactly(5, 1, 3);
		assertThat(list.valueStream().map(item -> item.get("status").stringValue()).toList())
				.containsExactly("PLANNING", "IN_PROGRESS", "PLANNING");
		for (JsonNode item : list) {
			assertThat(ApiJson.keys(item)).isEqualTo(new java.util.TreeSet<>(SUMMARY_KEYS));
			assertThat(item.get("region").stringValue()).isEqualTo("NAEJANGSAN");
			assertThat(item.get("startDate").stringValue()).isEqualTo("2026-10-17");
		}
		assertThat(ApiJson.bodyText(result)).doesNotContain(s.ofB().toString()).doesNotContain(s.userB().userId());
	}

	@Test
	@DisplayName("AC-JR-L2 status 필터: PLANNING → 2개, IN_PROGRESS → 1개, COMPLETED → 200 과 빈 배열")
	void filtersByStatus() throws Exception {
		Scenario s = arrange();

		JsonNode planning = ApiJson.successData(listJourneys(s.userA().token(), null, "PLANNING"), 200);
		JsonNode inProgress = ApiJson.successData(listJourneys(s.userA().token(), null, "IN_PROGRESS"), 200);
		JsonNode completed = ApiJson.successData(listJourneys(s.userA().token(), null, "COMPLETED"), 200);

		assertThat(idsOf(planning)).containsExactly(s.newestPlanning().toString(), s.oldestPlanning().toString());
		assertThat(idsOf(inProgress)).containsExactly(s.inProgress().toString());
		assertThat(completed.isArray()).isTrue();
		assertThat(completed.size()).isZero();
	}

	@Test
	@DisplayName("AC-JR-L3 userId 가 본인이면 L1 과 같은 결과다")
	void ownUserIdGivesSameResult() throws Exception {
		Scenario s = arrange();

		JsonNode withoutUserId = ApiJson.successData(listJourneys(s.userA().token(), null, null), 200);
		JsonNode withOwnUserId = ApiJson.successData(listJourneys(s.userA().token(), s.userA().userId(), null), 200);

		assertThat(withOwnUserId).isEqualTo(withoutUserId);
		assertThat(withOwnUserId.size()).isEqualTo(3);
	}

	@ParameterizedTest(name = "[{index}] userId={0}")
	@ValueSource(strings = {"other", "does-not-exist-0000"})
	@DisplayName("AC-JR-L3 userId 가 다른 사용자(또는 존재하지 않는 값)면 403 FORBIDDEN(계약 403)이고 목록 내용이 새지 않는다")
	void otherUserIdIsForbidden(String kind) throws Exception {
		Scenario s = arrange();
		String requested = kind.equals("other") ? s.userB().userId() : kind;

		MvcResult result = listJourneys(s.userA().token(), requested, null);

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, LIST_CONTRACT, "/responses/403");
		assertThat(ApiJson.bodyText(result)).doesNotContain(s.ofB().toString())
				.doesNotContain(s.newestPlanning().toString());
	}

	@ParameterizedTest(name = "[{index}] userId=\"{0}\"")
	@ValueSource(strings = {"", " ", "   "})
	@DisplayName("AC-JR-L3 userId 가 비어 있거나 공백이면 400 INVALID_REQUEST")
	void blankUserIdIsBadRequest(String userId) throws Exception {
		Scenario s = arrange();

		MvcResult result = listJourneys(s.userA().token(), userId, null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
	}

	@ParameterizedTest(name = "[{index}] status=\"{0}\"")
	@ValueSource(strings = {"DONE", "planning", "계획중", ""})
	@DisplayName("AC-JR-L4 status 가 허용값(PLANNING/IN_PROGRESS/COMPLETED, 대소문자 구분) 밖이면 400 INVALID_REQUEST(계약 400)")
	void invalidStatusIsBadRequest(String status) throws Exception {
		Scenario s = arrange();

		MvcResult result = listJourneys(s.userA().token(), null, status);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, LIST_CONTRACT,
				"/responses/400/invalidStatus");
	}

	@Test
	@DisplayName("AC-JR-L5 Journey 가 없는 사용자는 200 과 빈 배열이고, 항목 0개 Journey 는 itemCount 0 으로 포함된다")
	void emptyListAndJourneyWithoutItems() throws Exception {
		Caller nobody = newGuest();
		Caller owner = newGuest();
		UUID noItems = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()), 0);

		JsonNode empty = ApiJson.successData(listJourneys(nobody.token(), null, null), 200);
		JsonNode withEmptyJourney = ApiJson.successData(listJourneys(owner.token(), null, null), 200);

		assertThat(empty.isArray()).isTrue();
		assertThat(empty.size()).isZero();
		assertThat(idsOf(withEmptyJourney)).containsExactly(noItems.toString());
		assertThat(withEmptyJourney.get(0).get("itemCount").intValue()).isZero();
	}

	@Test
	@DisplayName("AC-JR-L6 N+1 없음: Journey·항목 수와 무관하게 SQL 문장 1회, 엔티티 로드 0, 컬렉션 지연 로딩 0 (필터 없음·status 있음)")
	void usesSingleStatementRegardlessOfSize() throws Exception {
		Caller small = newGuest();
		fixtures.insertJourneyWithItems(JourneySpec.of(small.userId()), 1);
		Caller large = newGuest();
		for (int n = 0; n < 10; n++) {
			JourneySpec spec = JourneySpec.of(large.userId()).withUpdatedAt(BASE.plusHours(n));
			fixtures.insertJourneyWithItems(
					n % 2 == 0 ? spec : spec.withStatus(JourneyDbFixtures.STATUS_IN_PROGRESS), 1 + n % 6);
		}

		long[] smallAll = measure(small, null);
		long[] largeAll = measure(large, null);
		long[] smallFiltered = measure(small, "PLANNING");
		long[] largeFiltered = measure(large, "PLANNING");

		assertThat(smallAll).as("U1 필터 없음 [문장, 엔티티 로드, 컬렉션 fetch]").containsExactly(1, 0, 0);
		assertThat(largeAll).as("U2 필터 없음").containsExactly(1, 0, 0);
		assertThat(smallFiltered).as("U1 status=PLANNING").containsExactly(1, 0, 0);
		assertThat(largeFiltered).as("U2 status=PLANNING").containsExactly(1, 0, 0);
	}

	/** 호출 한 번의 [prepared statement 수, 엔티티 로드 수, 컬렉션 fetch 수]. 응답은 200 이어야 한다. */
	private long[] measure(Caller caller, String statusOrNull) throws Exception {
		queries.clear();
		MvcResult result = listJourneys(caller.token(), null, statusOrNull);
		long[] counts = { queries.preparedStatementCount(), queries.entityLoadCount(), queries.collectionFetchCount() };
		ApiJson.successData(result, 200);
		return counts;
	}

	@Test
	@DisplayName("AC-JR-L8 전이 연동: PLANNING 목록의 Journey 를 IN_PROGRESS 로 바꾸면 PLANNING 목록에서 사라지고 IN_PROGRESS 목록 맨 앞에 나온다")
	void statusChangeMovesJourneyBetweenTabs() throws Exception {
		Scenario s = arrange();
		String token = s.userA().token();
		String target = s.oldestPlanning().toString();
		assertThat(idsOf(ApiJson.successData(listJourneys(token, null, "PLANNING"), 200))).contains(target);

		ApiJson.successData(patchStatusTo(token, s.inProgress().toString(), "COMPLETED"), 200);
		ApiJson.successData(patchStatusTo(token, target, "IN_PROGRESS"), 200);

		JsonNode planning = ApiJson.successData(listJourneys(token, null, "PLANNING"), 200);
		JsonNode inProgress = ApiJson.successData(listJourneys(token, null, "IN_PROGRESS"), 200);
		JsonNode completed = ApiJson.successData(listJourneys(token, null, "COMPLETED"), 200);
		assertThat(idsOf(planning)).doesNotContain(target);
		assertThat(idsOf(inProgress)).containsExactly(target);
		assertThat(idsOf(completed)).containsExactly(s.inProgress().toString());
	}
}
