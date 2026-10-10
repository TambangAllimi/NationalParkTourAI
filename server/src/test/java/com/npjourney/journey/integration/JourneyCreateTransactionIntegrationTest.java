package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.npjourney.journey.integration.JourneyPortStubs.PortCall;
import com.npjourney.journey.integration.JourneyPortStubs.RepositoryCalls;
import com.npjourney.journey.integration.JourneyPortStubs.RepositoryCalls.RepoCall;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * 외부 호출은 트랜잭션 밖, 저장은 짧은 트랜잭션 안(TODO-01 DoD, ADR-0050). 포트 스텁이 호출 시점의
 * isActualTransactionActive 를 기록하고, Repository 프록시 기록기가 save 안의 호출 시점을 기록한다.
 * 테스트 클래스에 @Transactional 을 붙이지 않는다(붙이면 모든 호출이 테스트 트랜잭션에 들어간다).
 */
@DisplayName("JRN-01 트랜잭션 경계 (통합: 호출 시점 기록)")
class JourneyCreateTransactionIntegrationTest extends JourneyIntegrationSupport {

	private JsonNode createWithGeocode() throws Exception {
		Caller owner = newGuest();
		// 좌표 NULL + 문자열 → GeocodeClient 가 호출되는 세션
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full().withCoordinates(null, null));
		// 사용자 생성(USR-01)이 남긴 Repository 호출 기록은 지우고 JRN-01 호출만 남긴다.
		RepositoryCalls.clear();
		return createJourneyData(owner, sessionId);
	}

	// ---- AC-T1 ----

	@Test
	@DisplayName("AC-T1 CandidateSearch.search / TravelTimeService.buildMatrix / GeocodeClient.geocode 가 각각 1회 이상 호출됐고 모두 트랜잭션 밖이다")
	void externalCallsRunOutsideTransactions() throws Exception {
		createWithGeocode();

		assertThat(candidateSearch.log().calls()).isNotEmpty().allSatisfy(call -> assertThat(call.transactionActive())
				.as("CandidateSearch 호출 시점의 트랜잭션").isFalse());
		assertThat(travelTimeService.log().calls()).isNotEmpty().allSatisfy(call -> assertThat(call.transactionActive())
				.as("TravelTimeService 호출 시점의 트랜잭션").isFalse());
		assertThat(geocodeClient.log().calls()).isNotEmpty().allSatisfy(call -> assertThat(call.transactionActive())
				.as("GeocodeClient 호출 시점의 트랜잭션").isFalse());
	}

	// ---- AC-T2 ----

	@Test
	@DisplayName("AC-T2 JourneyService.save 안: getReferenceById(user/session)·saveAndFlush 호출 시점에 트랜잭션이 활성이다")
	void saveRunsInsideATransaction() throws Exception {
		createWithGeocode();

		List<RepoCall> userRefs = RepositoryCalls.of("AppUserRepository", "getReferenceById");
		List<RepoCall> sessionRefs = RepositoryCalls.of("SessionConditionRepository", "getReferenceById");
		List<RepoCall> saves = RepositoryCalls.of("JourneyRepository", "saveAndFlush");
		assertThat(userRefs).hasSize(1).allSatisfy(call -> assertThat(call.transactionActive()).isTrue());
		assertThat(sessionRefs).hasSize(1).allSatisfy(call -> assertThat(call.transactionActive()).isTrue());
		assertThat(saves).hasSize(1).allSatisfy(call -> assertThat(call.transactionActive()).isTrue());
	}

	@Test
	@DisplayName("AC-T2 소유자 참조 조회는 SELECT 없는 getReferenceById 이고 findById 는 호출되지 않는다(JourneyRepository·AppUser·Session)")
	void ownerLinkingUsesReferencesOnly() throws Exception {
		createWithGeocode();

		assertThat(RepositoryCalls.of("AppUserRepository", "findById")).isEmpty();
		assertThat(RepositoryCalls.of("JourneyRepository", "findById")).isEmpty();
		// 세션 확인(getOwnedSession)은 findById 를 쓰므로 SessionConditionRepository.findById 는 정확히 1회(저장 단계가 아님)
		assertThat(RepositoryCalls.of("SessionConditionRepository", "findById")).hasSize(1);
	}

	// ---- AC-T4 ----

	@Test
	@DisplayName("AC-T4 전체 흐름이 LazyInitializationException 없이 201 로 끝난다(저장 후 DTO 변환이 트랜잭션 안에서 이뤄진다)")
	void fullFlowFinishesWithoutLazyInitialization() throws Exception {
		JsonNode data = createWithGeocode();

		assertThat(data.get("items").size()).isEqualTo(3);
		assertThat(data.get("journeyId").stringValue()).isNotBlank();
	}

	// ---- AC-T5 ----

	@Test
	@DisplayName("AC-T5 (선택) 외부 포트 호출 시점에 Hikari 사용 중 커넥션이 0이다 (Hikari 가 아니면 건너뛴다)")
	void noConnectionIsHeldDuringExternalCalls() throws Exception {
		createWithGeocode();

		List<PortCall<?>> calls = new java.util.ArrayList<>();
		calls.addAll(candidateSearch.log().calls());
		calls.addAll(travelTimeService.log().calls());
		calls.addAll(geocodeClient.log().calls());
		assumeTrue(calls.stream().noneMatch(call -> call.activeConnections() < 0), "DataSource 가 Hikari 가 아니라 측정 불가");

		assertThat(calls).isNotEmpty().allSatisfy(call -> assertThat(call.activeConnections())
				.as("포트 호출 시점의 사용 중 커넥션").isZero());
	}
}
