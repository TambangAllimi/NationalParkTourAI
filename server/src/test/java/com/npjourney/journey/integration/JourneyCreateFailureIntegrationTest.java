package com.npjourney.journey.integration;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.NO_CANDIDATE_CODE;
import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.orchestration.JourneyOrchestrator;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.pipeline.orchestration.PlanInputAssembler;
import com.npjourney.session.support.ContractAssertions;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("JRN-01 실패 경로 (통합: 스크립트 포트 스텁, journey·journey_item 행 수 불변)")
class JourneyCreateFailureIntegrationTest extends JourneyIntegrationSupport {

	private static final String CONTRACT = "journey.create.json";
	private static final String NO_CANDIDATE_POINTER = "/responses/400/noCandidate";
	private static final String INVALID_WINDOW_POINTER = "/responses/400/invalidWindow";
	private static final String EMPTY_TIMELINE_POINTER = "/responses/400/emptyTimeline";

	private int journeysBefore;
	private int itemsBefore;

	private void rememberRowCounts() {
		journeysBefore = countJourneys();
		itemsBefore = countItems();
	}

	/** journey·journey_item 행 수가 그대로이고 JourneyRepository.saveAndFlush 가 호출되지 않았다. */
	private void assertNothingPersisted() {
		assertThat(countJourneys()).as("journey 행 수").isEqualTo(journeysBefore);
		assertThat(countItems()).as("journey_item 행 수").isEqualTo(itemsBefore);
		assertThat(JourneyPortStubs.RepositoryCalls.of("JourneyRepository", "saveAndFlush")).isEmpty();
	}

	private Caller newOwner() throws Exception {
		return newGuest();
	}

	// ---- AC-C1 ~ C3 후보 없음 ----

	@Test
	@DisplayName("AC-C1 region NULL 세션(Fake → THEME_FALLBACK) → 400, 후보 없음 메시지·키워드, data=null, 오류 키 code·message, Geocode·행렬 0회, 미저장")
	void rejectsWhenNoCandidates() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(),
				SessionRow.blank().withDeparturePoint("전주시 덕진구"));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		JsonNode error = ApiJson.error(result, NO_CANDIDATE_CODE);
		assertThat(error.get("message").stringValue()).isEqualTo(JourneyOrchestrator.NO_CANDIDATE_MESSAGE)
				.contains("후보 장소").doesNotContain("방문할 수 있는 장소").doesNotContain("종료 시각");
		ContractAssertions.assertContractError(result, NO_CANDIDATE_CODE, CONTRACT, NO_CANDIDATE_POINTER);
		assertThat(candidateSearch.log().count()).isEqualTo(1);
		assertThat(geocodeClient.log().count()).as("GeocodeClient 호출").isZero();
		assertThat(travelTimeService.log().count()).as("TravelTimeService(=JourneyEngine 이전 단계) 호출").isZero();
		assertThat(journeyRowsOfSession(sessionId)).isEmpty();
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C2 stage=WITHOUT_COMPANION 이어도 candidates 가 비면 C1 과 같은 응답·미저장")
	void rejectsEmptyCandidatesRegardlessOfStage() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		candidateSearch.respondWith(
				session -> new CandidateSetDto(List.of(), RelaxationStage.WITHOUT_COMPANION, List.of()));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		ContractAssertions.assertContractError(result, NO_CANDIDATE_CODE, CONTRACT, NO_CANDIDATE_POINTER);
		assertThat(geocodeClient.log().count()).isZero();
		assertThat(travelTimeService.log().count()).isZero();
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C3 THEME_FALLBACK + fallbackThemeIds=[10,20] → 400, 응답에 fallback 문자열 없음, WARN 로그에는 개수(fallbackThemeCount=2)만 있고 ID 값은 없다")
	void doesNotExposeFallbackThemeIds() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		candidateSearch.respondWith(session -> new CandidateSetDto(List.of(), RelaxationStage.THEME_FALLBACK,
				List.of(10L, 20L)));
		rememberRowCounts();

		try (LogCapture logs = LogCapture.of(JourneyOrchestrator.class)) {
			MvcResult result = createJourney(owner, sessionId);

			ApiJson.error(result, NO_CANDIDATE_CODE);
			assertThat(ApiJson.bodyText(result).toLowerCase()).doesNotContain("fallback");
			List<ILoggingEvent> rejected = logs.eventsContaining("journey.create.rejected");
			assertThat(rejected).hasSize(1);
			assertThat(rejected.get(0).getLevel()).isEqualTo(Level.WARN);
			String line = rejected.get(0).getFormattedMessage();
			assertThat(line).contains("fallbackThemeCount=2");
			assertThat(Pattern.compile("\\b(10|20)\\b").matcher(line).find()).as(line).isFalse();
			assertThat(line).doesNotContain("[10, 20]");
		}
		assertNothingPersisted();
	}

	// ---- AC-C4 ~ C6 가용 시간 ----

	@Test
	@DisplayName("AC-C4 available_time_start=18:00, end=08:00 → 400 INVALID_WINDOW_MESSAGE(종료 시각), CandidateSearch·Geocode·TravelTime 호출 0, 미저장")
	void rejectsReversedWindowBeforeAnyExternalCall() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full().withTimes("18:00", "08:00"));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isEqualTo(PlanInputAssembler.INVALID_WINDOW_MESSAGE)
				.contains("종료 시각");
		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CONTRACT, INVALID_WINDOW_POINTER);
		assertThat(candidateSearch.log().count()).as("CandidateSearch").isZero();
		assertThat(geocodeClient.log().count()).as("GeocodeClient").isZero();
		assertThat(travelTimeService.log().count()).as("TravelTimeService").isZero();
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C5 start == end(09:00/09:00) → 400 같은 응답")
	void rejectsEqualStartAndEnd() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full().withTimes("09:00", "09:00"));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CONTRACT, INVALID_WINDOW_POINTER);
		assertThat(candidateSearch.log().count()).isZero();
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C5 end = start + 1분(09:00/09:01) 은 시간 검증을 통과하고(검색 1회) 이후 빈 타임라인으로 400")
	void oneMinuteWindowPassesValidationThenFailsAsEmptyTimeline() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full().withTimes("09:00", "09:01"));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CONTRACT, EMPTY_TIMELINE_POINTER);
		assertThat(candidateSearch.log().count()).as("시간 검증 통과 후 검색 호출").isEqualTo(1);
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C6 start=19:00 + end NULL(기본 18:00) → 400")
	void rejectsLateStartWithDefaultEnd() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full().withTimes("19:00", null));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CONTRACT, INVALID_WINDOW_POINTER);
		assertThat(candidateSearch.log().count()).isZero();
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C6 end=08:30 + start NULL(기본 09:00) → 400")
	void rejectsEarlyEndWithDefaultStart() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full().withTimes(null, "08:30"));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CONTRACT, INVALID_WINDOW_POINTER);
		assertThat(candidateSearch.log().count()).isZero();
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C6 start=10:00 + end NULL(기본 18:00) → 201, 출발 10:00(+09:00)")
	void acceptsStartOnlyBeforeDefaultEnd() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full().withTimes("10:00", null));

		JsonNode data = createJourneyData(owner, sessionId);

		assertThat(data.get("timing").get("departureTime").stringValue()).isEqualTo("2026-10-17T10:00:00+09:00");
	}

	// ---- AC-C7 ~ C9 ----

	@Test
	@DisplayName("AC-C7 08:00~08:30 → 엔진 슬롯 없음 → 400 EMPTY_TIMELINE_MESSAGE(방문할 수 있는 장소, 후보 장소 아님), JourneyRepository.saveAndFlush 호출 0, 행 불변")
	void rejectsEmptyTimeline() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full().withTimes("08:00", "08:30"));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isEqualTo(JourneyOrchestrator.EMPTY_TIMELINE_MESSAGE)
				.contains("방문할 수 있는 장소").doesNotContain("후보 장소");
		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CONTRACT, EMPTY_TIMELINE_POINTER);
		assertThat(travelTimeService.log().count()).as("엔진 이전 단계는 실행됨").isEqualTo(1);
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C8 후보가 있는데 빈 행렬 → 500 INTERNAL_ERROR(기본 메시지), 본문에 좌표·TravelTimeMatrix 없음, 400 으로 바뀌지 않음, 행 불변")
	void missingMatrixLegsAreServerErrors() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		travelTimeService.respondWith(TravelTimeMatrix.empty());
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		// 행렬 호출 이후(엔진 단계)에서 난 오류여야 한다: 흐름 앞단의 다른 500 과 구분한다.
		assertThat(travelTimeService.log().count()).isEqualTo(1);
		String body = ApiJson.bodyText(result);
		assertThat(body).doesNotContain("TravelTimeMatrix").doesNotContain("35.4").doesNotContain("126.8")
				.doesNotContain("35.847").doesNotContain("127.13");
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C9 TravelTimeService 가 ROUTE_CALL_FAILED 를 던지면 502 ROUTE_CALL_FAILED, 행렬 호출 1회, 행 불변")
	void propagatesRouteCallFailure() throws Exception {
		Caller owner = newOwner();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		travelTimeService.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));
		rememberRowCounts();

		MvcResult result = createJourney(owner, sessionId);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.ROUTE_CALL_FAILED);
		assertThat(travelTimeService.log().count()).isEqualTo(1);
		assertNothingPersisted();
	}

	// ---- AC-C10 오류 순서 ----

	@Test
	@DisplayName("AC-C10 남의 세션 + 시간 역전 → 400 이 아니라 403 (소유권이 시간 검증보다 먼저)")
	void ownershipIsCheckedBeforeWindowValidation() throws Exception {
		Caller userA = newOwner();
		Caller userB = newOwner();
		String sessionId = insertSessionRow(userA.userId(), SessionRow.full().withTimes("18:00", "08:00"));
		rememberRowCounts();

		MvcResult result = createJourney(userB, sessionId);

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, CONTRACT, "/responses/403");
		assertThat(candidateSearch.log().count()).isZero();
		assertNothingPersisted();
	}

	@Test
	@DisplayName("AC-C10 없는 세션 → 404")
	void missingSessionIsNotFound() throws Exception {
		Caller owner = newOwner();
		rememberRowCounts();

		MvcResult result = createJourney(owner, UUID.randomUUID().toString());

		ContractAssertions.assertContractError(result, ErrorCode.SESSION_NOT_FOUND, CONTRACT, "/responses/404");
		assertNothingPersisted();
	}
}
