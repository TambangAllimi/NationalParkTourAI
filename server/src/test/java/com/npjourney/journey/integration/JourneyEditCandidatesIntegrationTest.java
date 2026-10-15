package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * EDT-03 대체 후보(통합). CandidateSearch 스텁이 돌려주는 후보에서 같은 카테고리·일정에 없는 장소를 결정적 순서로 4곳까지
 * 고른다(AC-ED-K1·K2·K4·K5·K6·K7).
 */
@DisplayName("EDT-03 대체 후보 (통합: Testcontainers PostgreSQL, Fake 프로필, CandidateSearch 스텁)")
class JourneyEditCandidatesIntegrationTest extends JourneyEditIntegrationSupport {

	private static PlaceCandidateDto extra(long refId, PlaceType type, PlaceCategory category, double score) {
		return new PlaceCandidateDto(type, refId, "후보-" + refId, category, spot(6).point(), DataSource.PLAN_B_PUBLIC,
				"https://example.test/" + refId, 30, null, null, null, score);
	}

	private void respondWith(List<PlaceCandidateDto> candidates) {
		candidateSearch.respondWith(condition -> new CandidateSetDto(candidates, RelaxationStage.ALL_CONDITIONS,
				List.of()));
	}

	private static List<Long> refIds(JsonNode rows) {
		List<Long> ids = new ArrayList<>();
		rows.forEach(row -> ids.add(row.get("placeRefId").longValue()));
		return ids;
	}

	@Test
	@DisplayName("AC-ED-K1 같은 category 5곳(일정에 있는 장소 포함)과 다른 category 2곳 중 일정에 없는 같은 category 4곳이 score↓·placeType·placeRefId 순으로 나오고 원소 키는 정확히 8개다")
	void selectsFourSameCategoryCandidates() throws Exception {
		EditCase editCase = newEditCase();
		respondWith(List.of(
				extra(930_005L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.40),
				spot(4).candidate(0.99),
				extra(930_003L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.70),
				extra(930_002L, PlaceType.PARK_COURSE, PlaceCategory.SIGHTSEEING, 0.70),
				spot(3).candidate(0.98),
				extra(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.90),
				extra(930_004L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.50),
				extra(940_001L, PlaceType.LOCAL_POI, PlaceCategory.FOOD, 0.99),
				extra(940_002L, PlaceType.LOCAL_POI, PlaceCategory.TRAIL, 0.99)));

		JsonNode data = ApiJson.successData(getCandidates(editCase.token(), editCase.id(), editCase.itemId(3)), 200);

		assertThat(refIds(data)).containsExactly(930_001L, 930_003L, 930_002L, 930_004L);
		for (JsonNode row : data) {
			assertThat(ApiJson.keys(row)).containsExactlyInAnyOrder("placeType", "placeRefId", "placeName",
					"category", "lat", "lng", "source", "sourceUrl");
			assertThat(row.get("category").stringValue()).isEqualTo("SIGHTSEEING");
		}
		assertThat(data.get(0).get("placeName").stringValue()).isEqualTo("후보-930001");
		assertThat(data.get(0).get("source").stringValue()).isEqualTo("PLAN_B_PUBLIC");
		assertThat(data.get(0).get("sourceUrl").stringValue()).isEqualTo("https://example.test/930001");
		assertThat(candidateSearch.log().count()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-ED-K2 후보가 3·2·1·0곳이면 있는 만큼, 0곳이면 data=[] 200 이다")
	void returnsAvailableCountOrEmpty() throws Exception {
		EditCase editCase = newEditCase();
		List<PlaceCandidateDto> pool = List.of(
				extra(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.9),
				extra(930_002L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.8),
				extra(930_003L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.7));

		for (int size = 3; size >= 0; size--) {
			respondWith(pool.subList(0, size));

			JsonNode data = ApiJson.successData(getCandidates(editCase.token(), editCase.id(), editCase.itemId(3)),
					200);

			assertThat(data.isArray()).isTrue();
			assertThat(data.size()).as("후보 %d곳", size).isEqualTo(size);
		}
	}

	@Test
	@DisplayName("AC-ED-K2 Fake 데이터(권역당 FOOD 1곳)에서 FOOD 항목의 후보는 [] 다")
	void fakeDataFoodItemHasNoCandidates() throws Exception {
		NewJourney created = createFullJourney();
		long foodItemId = itemRows(created.journeyId()).stream()
				.filter(row -> row.category().equals(PlaceCategory.FOOD.dbValue())).findFirst().orElseThrow()
				.itemId();

		JsonNode data = ApiJson.successData(getCandidates(created.owner().token(), created.journeyId(), foodItemId),
				200);

		assertThat(data.isArray()).isTrue();
		assertThat(data.size()).isZero();
	}

	@Test
	@DisplayName("AC-ED-K4 스텁의 반환 순서를 섞어도·두 번 호출해도 결과가 같다")
	void resultIsDeterministic() throws Exception {
		EditCase editCase = newEditCase();
		List<PlaceCandidateDto> pool = new ArrayList<>(List.of(
				extra(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.9),
				extra(930_002L, PlaceType.PARK_COURSE, PlaceCategory.SIGHTSEEING, 0.7),
				extra(930_003L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.7),
				extra(930_004L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.7),
				extra(930_005L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.5)));
		respondWith(pool);
		JsonNode first = ApiJson.successData(getCandidates(editCase.token(), editCase.id(), editCase.itemId(3)), 200);
		JsonNode again = ApiJson.successData(getCandidates(editCase.token(), editCase.id(), editCase.itemId(3)), 200);
		Collections.reverse(pool);
		respondWith(pool);

		JsonNode shuffled = ApiJson.successData(getCandidates(editCase.token(), editCase.id(), editCase.itemId(3)),
				200);

		assertThat(again).isEqualTo(first);
		assertThat(shuffled).isEqualTo(first);
		assertThat(refIds(first)).containsExactly(930_001L, 930_003L, 930_004L, 930_002L);
	}

	@Test
	@DisplayName("AC-ED-K5 없는 itemId·다른 Journey 의 itemId → 404 JOURNEY_ITEM_NOT_FOUND, 남의 Journey 403, 없는 Journey 404, 토큰 없음 401")
	void errorCases() throws Exception {
		EditCase editCase = newEditCase();
		EditCase other = newEditCase();
		String journeyId = editCase.id();

		ApiJson.error(getCandidates(editCase.token(), journeyId, 999_999L), ErrorCode.JOURNEY_ITEM_NOT_FOUND);
		ApiJson.error(getCandidates(editCase.token(), journeyId, other.itemId(1)), ErrorCode.JOURNEY_ITEM_NOT_FOUND);
		ApiJson.error(getCandidates(other.token(), journeyId, editCase.itemId(1)), ErrorCode.FORBIDDEN);
		ApiJson.error(getCandidates(editCase.token(), UUID.randomUUID().toString(), editCase.itemId(1)),
				ErrorCode.JOURNEY_NOT_FOUND);
		ApiJson.errorWithDefaultMessage(getCandidates(null, journeyId, editCase.itemId(1)), ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(getCandidates(JwtTestSupport.expiredToken(editCase.owner().userId(), true),
				journeyId, editCase.itemId(1)), ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(getCandidates(editCase.token(), journeyId, "abc"), ErrorCode.INVALID_REQUEST);
		assertThat(candidateSearch.log().count()).as("404·403·401 에서는 검색하지 않는다").isZero();
	}

	@Test
	@DisplayName("AC-ED-K6 session_id 가 NULL 이면 [] 200 이고 CandidateSearch 호출 0 이다")
	void withoutSessionReturnsEmpty() throws Exception {
		EditCase editCase = newEditCaseWithoutSession(EditFixtures.scenario());
		respondWith(List.of(extra(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.9)));

		JsonNode data = ApiJson.successData(getCandidates(editCase.token(), editCase.id(), editCase.itemId(3)), 200);

		assertThat(data.size()).isZero();
		assertThat(candidateSearch.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-ED-K7 DB 변화 0·LLM 0·COMPLETED Journey 에서도 200, CandidateSearch 는 트랜잭션 밖에서 호출된다")
	void isReadOnly() throws Exception {
		EditCase closed = newEditCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED));
		respondWith(List.of(extra(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.9)));
		String before = stateOf(closed.id());

		JsonNode data = ApiJson.successData(getCandidates(closed.token(), closed.id(), closed.itemId(3)), 200);

		assertThat(refIds(data)).containsExactly(930_001L);
		assertThat(stateOf(closed.id())).isEqualTo(before);
		assertThat(reasonGeneration.count()).isZero();
		assertThat(countEventRows(closed.id())).isZero();
		assertThat(candidateSearch.log().calls()).hasSize(1).allMatch(call -> !call.transactionActive());
		MvcResult again = getCandidates(closed.token(), closed.id(), closed.itemId(1));
		assertThat(again.getResponse().getStatus()).isEqualTo(200);
	}
}
