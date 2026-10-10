package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.journey.integration.JourneyPortStubs.ScriptableCandidateSearch.Seen;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.session.entity.SessionCondition;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

@DisplayName("JRN-01 조건 반영 (통합: transport 로 달라지는 Fake 행렬, 조건-민감 CandidateSearch 스텁)")
class JourneyCreateConditionsIntegrationTest extends JourneyIntegrationSupport {

	private static final Instant END_OF_DAY = java.time.OffsetDateTime.parse("2026-10-17T18:00:00+09:00").toInstant();

	/** B3 의 조건-민감 규칙: EASY 면 TRAIL 제외, 동반자가 "아이와 함께" 면 SIGHTSEEING 제외, 나머지는 Fake 후보. */
	private CandidateSetDto conditionSensitive(SessionCondition session) {
		List<PlaceCandidateDto> base = candidateSearch.fakeCandidatesFor(session);
		boolean easy = session.getMaxWalkLevel() == WalkLevel.EASY;
		boolean withChild = "아이와 함께".equals(session.getCompanion());
		List<PlaceCandidateDto> filtered = base.stream()
				.filter(place -> !(easy && place.category() == PlaceCategory.TRAIL))
				.filter(place -> !(withChild && place.category() == PlaceCategory.SIGHTSEEING))
				.toList();
		return new CandidateSetDto(filtered, RelaxationStage.ALL_CONDITIONS, List.of());
	}

	private String createJourneyId(SessionRow row) throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), row);
		return createJourneyData(owner, sessionId).get("journeyId").stringValue();
	}

	private List<Long> refIdsOf(String journeyId) {
		return itemRows(journeyId).stream().map(ItemRow::placeRefId).toList();
	}

	// ---- AC-B1 ----

	@Test
	@DisplayName("AC-B1 PRIVATE_CAR vs PUBLIC_TRANSPORT: journey.transport 자차/대중교통, 대중교통의 출발 이동이 더 길고 첫 도착이 더 늦다, 구성 같음, 귀가 ≤ 18:00")
	void transportChangesTheTravelTimes() throws Exception {
		Caller owner = newGuest();
		String carSession = insertSessionRow(owner.userId(), SessionRow.full().withTransport("자차"));
		String busSession = insertSessionRow(owner.userId(), SessionRow.full().withTransport("대중교통"));

		JsonNode car = createJourneyData(owner, carSession);
		JsonNode bus = createJourneyData(owner, busSession);

		assertThat(journeyRow(car.get("journeyId").stringValue()).transport()).isEqualTo("자차");
		assertThat(journeyRow(bus.get("journeyId").stringValue()).transport()).isEqualTo("대중교통");
		assertThat(car.get("transport").stringValue()).isEqualTo("PRIVATE_CAR");
		assertThat(bus.get("transport").stringValue()).isEqualTo("PUBLIC_TRANSPORT");
		assertThat(bus.get("timing").get("originTravelMin").intValue())
				.isGreaterThan(car.get("timing").get("originTravelMin").intValue());
		assertThat(instantOf(bus.get("items").get(0).get("arrivalTime")))
				.isAfter(instantOf(car.get("items").get(0).get("arrivalTime")));
		assertThat(refIdsOf(bus.get("journeyId").stringValue())).isEqualTo(refIdsOf(car.get("journeyId").stringValue()));
		assertThat(instantOf(car.get("timing").get("returnArrivalTime"))).isBeforeOrEqualTo(END_OF_DAY);
		assertThat(instantOf(bus.get("timing").get("returnArrivalTime"))).isBeforeOrEqualTo(END_OF_DAY);
	}

	// ---- AC-B2 ----

	@Test
	@DisplayName("AC-B2 max_walk_level='어려움'·companion='친구' 세션 → CandidateSearch 가 받은 세션의 값이 HARD·친구 (DB 저장값과 같다)")
	void candidateSearchReceivesStoredConditions() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(),
				SessionRow.full().withWalkLevel("어려움").withCompanion("친구"));

		createJourneyData(owner, sessionId);

		assertThat(candidateSearch.log().calls()).hasSize(1);
		Seen seen = candidateSearch.log().calls().get(0).argument();
		assertThat(seen.maxWalkLevel()).isEqualTo(WalkLevel.HARD);
		assertThat(seen.companion()).isEqualTo("친구");
		assertThat(sessionRow(sessionId).get("max_walk_level")).isEqualTo("어려움");
		assertThat(sessionRow(sessionId).get("companion")).isEqualTo("친구");
	}

	// ---- AC-B3 ----

	@Test
	@DisplayName("AC-B3 조건-민감 스텁: (HARD,친구) → {900001,900002,900003}, (EASY,친구) → {900002,900003}(seq 1,2), (HARD,아이와 함께) → {900001,900002}")
	void differentConditionsGiveDifferentJourneys() throws Exception {
		candidateSearch.respondWith(this::conditionSensitive);

		String hardFriend = createJourneyId(SessionRow.full().withWalkLevel("어려움").withCompanion("친구"));
		String easyFriend = createJourneyId(SessionRow.full().withWalkLevel("쉬움").withCompanion("친구"));
		String hardChild = createJourneyId(SessionRow.full().withWalkLevel("어려움").withCompanion("아이와 함께"));

		assertThat(refIdsOf(hardFriend)).containsExactlyInAnyOrder(900001L, 900002L, 900003L);
		assertThat(refIdsOf(easyFriend)).containsExactlyInAnyOrder(900002L, 900003L);
		assertThat(itemRows(easyFriend)).extracting(ItemRow::seqNo).containsExactly(1, 2);
		assertThat(refIdsOf(hardChild)).containsExactlyInAnyOrder(900001L, 900002L);
		assertThat(itemRows(hardChild)).extracting(ItemRow::seqNo).containsExactly(1, 2);
		assertThat(contentOf(easyFriend)).isNotEqualTo(contentOf(hardFriend));
		assertThat(contentOf(hardChild)).isNotEqualTo(contentOf(hardFriend));
	}

	// ---- AC-B4 ----

	@Test
	@DisplayName("AC-B4 한계 고정: Fake CandidateSearch 만 쓰면 (EASY,친구) 와 (HARD,아이와 함께) 의 장소 구성이 같다 (③ 합류 시 기대를 바꾼다)")
	void fakeCandidateSearchIgnoresWalkLevelAndCompanion() throws Exception {
		String easyFriend = createJourneyId(SessionRow.full().withWalkLevel("쉬움").withCompanion("친구"));
		String hardChild = createJourneyId(SessionRow.full().withWalkLevel("어려움").withCompanion("아이와 함께"));

		assertThat(refIdsOf(easyFriend)).isEqualTo(refIdsOf(hardChild))
				.containsExactly(900001L, 900002L, 900003L);
	}
}
