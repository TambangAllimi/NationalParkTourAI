package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.session.support.ContractAssertions;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * 실제 응답 = 계약(AC-RP-C3). 두 엔드포인트의 실제 200 응답 data 가 docs/contracts 예시와 키 집합이 같고(배열은 원소 모양),
 * 오류 예시(400·401·403·404·409·502)의 code·message 가 같다.
 */
@DisplayName("재계획 계약 JSON = 실제 응답 (통합: Testcontainers PostgreSQL, Fake 프로필)")
class ReplanContractIntegrationTest extends ReplanIntegrationSupport {

	private static final String PROPOSE = "replan.propose.json";
	private static final String CONFIRM = "replan.confirm.json";
	private static final String DATA_200 = "/responses/200/data";

	private static JsonNode example(String file, String pointer) {
		return ApiJson.contract(file).at(pointer);
	}

	@Test
	@DisplayName("AC-RP-C3 EDT-05 실제 200 data 가 계약 200 예시·variants.fullReplan 과 같은 모양이다(before·after 18키, timing 6키, reasonCodes 문자열 배열)")
	void proposalMatchesContract() throws Exception {
		EditCase frozen = newFrozenCase();
		usePool(poolWithFrozenPlaces());
		EditCase full = newFullCase();

		JsonNode withFrozen = proposed(frozen, Req.of(ReplanReason.ADD_REST).at("11:10"));
		usePool(richPool());
		JsonNode fullReplan = proposed(full, Req.of(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST).at("09:00"));

		assertSameKeysDeep(withFrozen, example(PROPOSE, DATA_200), "data");
		assertSameKeysDeep(fullReplan, example(PROPOSE, DATA_200), "data");
		assertSameKeysDeep(fullReplan, example(PROPOSE, "/variants/fullReplan/response/data"), "data");
		assertThat(withFrozen.get("reasonCodes").isArray()).isTrue();
		assertThat(withFrozen.get("reasonCodes").get(0).isString()).isTrue();
		assertThat(ApiJson.keys(withFrozen)).isEqualTo(ApiJson.keys(example(PROPOSE, DATA_200)));
	}

	@Test
	@DisplayName("AC-RP-C3 EDT-06 실제 200 data 가 계약 200 예시와 같은 모양이고 journey.get.json 과도 같은 17키이며 reasonStatus 는 PENDING 이다")
	void confirmationMatchesContract() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(poolWithFrozenPlaces());

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.ADD_REST).at("11:10"));

		assertSameKeysDeep(data, example(CONFIRM, DATA_200), "data");
		assertSameKeysDeep(data, example("journey.get.json", DATA_200), "data");
		assertThat(ApiJson.keys(data)).hasSize(17);
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(example(CONFIRM, DATA_200 + "/reasonStatus").stringValue()).isEqualTo("PENDING");
	}

	@ParameterizedTest(name = "[{index}] confirm={0}")
	@ValueSource(booleans = { false, true })
	@DisplayName("AC-RP-C3 오류 응답의 code·message 가 계약 오류 예시와 같다(401·403·404·400 9종·409·502)")
	void errorsMatchContract(boolean confirm) throws Exception {
		String file = confirm ? CONFIRM : PROPOSE;
		EditCase editCase = newFrozenCase();
		EditCase stranger = newFullCase();
		EditCase closed = newReplanCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED));
		EditCase noSession = newEditCaseWithoutSession(EditFixtures.scenario());
		travelTimeService.reset();
		usePool(poolWithFrozenPlaces());
		String id = editCase.id();
		String valid = Req.of(ReplanReason.DELAY).at("11:10").json();

		ContractAssertions.assertContractError(call(confirm, null, id, valid), ErrorCode.UNAUTHORIZED, file,
				"/responses/401");
		ContractAssertions.assertContractError(call(confirm, stranger.token(), id, valid), ErrorCode.FORBIDDEN, file,
				"/responses/403");
		ContractAssertions.assertContractError(call(confirm, editCase.token(), UUID.randomUUID().toString(), valid),
				ErrorCode.JOURNEY_NOT_FOUND, file, "/responses/404/journey");
		ContractAssertions.assertContractError(call(confirm, noSession.token(), noSession.id(), valid),
				ErrorCode.SESSION_NOT_FOUND, file, "/responses/404/session");
		ContractAssertions.assertContractError(call(confirm, closed.token(), closed.id(), valid),
				ErrorCode.INVALID_STATUS_TRANSITION, file, "/responses/409/closedJourney");

		String reasonBody = new Req(List.of(), null, DEFAULT_TIME, CURRENT.lat(), CURRENT.lng()).json();
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id, reasonBody),
				ErrorCode.INVALID_REQUEST, file, "/responses/400/noReason");
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id, Req.ofNames("UNAVAILABLE").json()),
				ErrorCode.INVALID_REQUEST, file, "/responses/400/unavailable");
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id,
				new Req(List.of("DELAY"), null, DEFAULT_TIME, 91.0, 127.1).json()), ErrorCode.INVALID_REQUEST, file,
				"/responses/400/latitudeRange");
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id,
				new Req(List.of("DELAY"), null, DEFAULT_TIME, 35.8, 181.0).json()), ErrorCode.INVALID_REQUEST, file,
				"/responses/400/longitudeRange");
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id,
				Req.of(ReplanReason.DELAY).atIso("2026-10-18T11:10:00+09:00").json()), ErrorCode.INVALID_REQUEST, file,
				"/responses/400/otherDate");
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id,
				Req.of(ReplanReason.DELAY).at("10:00").json()), ErrorCode.INVALID_REQUEST, file,
				"/responses/400/beforeFrozen");
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id,
				Req.of(ReplanReason.DELAY).at("17:50").json()), ErrorCode.INVALID_REQUEST, file,
				"/responses/400/noFit");

		conditionExtraction.script().respondWith(List.of());
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id,
				Req.textOnly("아무 말이나").at("11:10").json()), ErrorCode.INVALID_REQUEST, file,
				"/responses/400/notUnderstood");
		usePool(List.of());
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id, valid), ErrorCode.INVALID_REQUEST,
				file, "/responses/400/noCandidate");
		usePool(poolWithFrozenPlaces());

		conditionExtraction.script().failWith(new BusinessException(ErrorCode.LLM_CALL_FAILED));
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id,
				Req.textOnly("아무 말이나").at("11:10").json()), ErrorCode.LLM_CALL_FAILED, file, "/responses/502/llm");
		travelTimeService.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));
		ContractAssertions.assertContractError(call(confirm, editCase.token(), id, valid),
				ErrorCode.ROUTE_CALL_FAILED, file, "/responses/502/route");
	}

	@Test
	@DisplayName("AC-RP-C3 확정 계약의 409 concurrentEdit 예시가 실제 EDIT_CONFLICT 응답과 같다")
	void concurrentEditMatchesContract() throws Exception {
		EditCase editCase = newFrozenCase();
		List<PlaceCandidateDto> pool = poolWithFrozenPlaces();
		candidateSearch.respondWith(condition -> {
			jdbc.update("update journey_item set is_completed = true where item_id = ?", editCase.itemId(5));
			return new CandidateSetDto(pool, RelaxationStage.ALL_CONDITIONS, List.of());
		});

		MvcResult result = confirm(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		ContractAssertions.assertContractError(result, ErrorCode.EDIT_CONFLICT, CONFIRM,
				"/responses/409/concurrentEdit");
	}

	private MvcResult call(boolean confirm, String token, String journeyId, String body) throws Exception {
		return confirm ? callConfirm(token, journeyId, body) : callPropose(token, journeyId, body);
	}
}
