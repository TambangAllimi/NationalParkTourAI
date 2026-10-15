package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.session.support.ContractAssertions;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * 실제 응답 = 계약(AC-ED-F3). 6개 엔드포인트의 실제 200 응답 data 가 docs/contracts 예시와 키 집합이 같고(배열은 원소 모양),
 * 오류 예시(400·401·403·404·409·502)의 code·message 가 같다.
 */
@DisplayName("편집 계약 JSON = 실제 응답 (통합: Testcontainers PostgreSQL, Fake 프로필)")
class JourneyEditContractIntegrationTest extends JourneyEditIntegrationSupport {

	private static final String PREVIEW = "edit.preview.json";
	private static final String APPLY = "edit.apply.json";
	private static final String CANDIDATES = "item.candidates.json";
	private static final String COMPLETE = "item.complete.json";
	private static final String UNCOMPLETE = "item.uncomplete.json";
	private static final String LIVE = "journey.live.json";
	private static final String DATA_200 = "/responses/200/data";

	private static JsonNode example(String file, String pointer) {
		return ApiJson.contract(file).at(pointer);
	}

	private static PlaceCandidateDto extra(long refId, double score) {
		return new PlaceCandidateDto(PlaceType.LOCAL_POI, refId, "후보-" + refId, PlaceCategory.SIGHTSEEING,
				spot(6).point(), DataSource.PLAN_B_PUBLIC, null, 30, null, null, null, score);
	}

	@Test
	@DisplayName("AC-ED-F3 EDT-01 실제 200 data 가 계약 200 예시·variants.within 과 같은 모양이다(items 18, before/after 6)")
	void previewMatchesContract() throws Exception {
		EditCase editCase = newEditCase();

		JsonNode data = ApiJson.successData(previewEdit(editCase.token(), editCase.id(),
				ops(removeOp(editCase.itemId(3)))), 200);

		assertSameKeysDeep(data, example(PREVIEW, DATA_200), "data");
		assertSameKeysDeep(data, example(PREVIEW, "/variants/within/data"), "data");
		assertThat(data.get("alternatives").isArray()).isTrue();
	}

	@Test
	@DisplayName("AC-ED-F3 EDT-01 초과 응답이 계약 variants.overAvailable 과 같은 모양이다(alternatives 원소 8키)")
	void overAvailablePreviewMatchesContract() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario(), SessionRow.full().withTimes("08:00", "10:00"));
		candidateSearch.respondWith(condition -> new CandidateSetDto(
				List.of(extra(930_001L, 0.9), extra(930_002L, 0.8)), RelaxationStage.ALL_CONDITIONS, List.of()));

		JsonNode data = ApiJson.successData(previewEdit(editCase.token(), editCase.id(),
				ops(addOp(spot(6), 5))), 200);

		assertThat(data.get("overAvailableTime").booleanValue()).isTrue();
		assertSameKeysDeep(data, example(PREVIEW, "/variants/overAvailable/data"), "data");
		assertThat(data.get("alternatives").size()).isEqualTo(2);
	}

	@Test
	@DisplayName("AC-ED-F3 EDT-02 실제 200 data 가 계약 200 예시와 같은 모양이고 journey.get.json 과도 같은 17키다")
	void applyMatchesContract() throws Exception {
		EditCase editCase = newEditCase();

		JsonNode data = ApiJson.successData(applyEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 5))), 200);

		assertSameKeysDeep(data, example(APPLY, DATA_200), "data");
		assertSameKeysDeep(data, example("journey.get.json", DATA_200), "data");
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("AC-ED-F3 EDT-03 실제 200 data 가 계약 200 예시와 같은 모양이다(원소 8키)")
	void candidatesMatchContract() throws Exception {
		EditCase editCase = newEditCase();
		candidateSearch.respondWith(condition -> new CandidateSetDto(
				List.of(extra(930_001L, 0.9), extra(930_002L, 0.8), extra(930_003L, 0.7)),
				RelaxationStage.ALL_CONDITIONS, List.of()));

		JsonNode data = ApiJson.successData(getCandidates(editCase.token(), editCase.id(), editCase.itemId(3)), 200);

		assertThat(data.size()).isEqualTo(3);
		assertSameKeysDeep(data, example(CANDIDATES, DATA_200), "data");
	}

	@Test
	@DisplayName("AC-ED-F3 EDT-04·07 실제 200 data 가 계약 200 예시와 같은 18키다")
	void completeAndUncompleteMatchContract() throws Exception {
		EditCase editCase = newEditCase();

		JsonNode completed = ApiJson.successData(completeItem(editCase.token(), editCase.id(), editCase.itemId(2)),
				200);
		JsonNode uncompleted = ApiJson.successData(
				uncompleteItem(editCase.token(), editCase.id(), editCase.itemId(2)), 200);

		assertSameKeysDeep(completed, example(COMPLETE, DATA_200), "data");
		assertSameKeysDeep(uncompleted, example(UNCOMPLETE, DATA_200), "data");
	}

	@Test
	@DisplayName("AC-ED-F3 JRN-06 실제 200 data 가 계약 200 예시와 같은 모양이고 weather 없음은 variants.noWeather 와 같다")
	void liveMatchesContract() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS));
		weatherClient.respondWith(new WeatherForecastDto(WeatherForecastDto.WeatherCondition.CLOUDY, 14));

		JsonNode withWeather = ApiJson.successData(getLive(editCase.token(), editCase.id()), 200);
		weatherClient.respondWith(null);
		JsonNode withoutWeather = ApiJson.successData(getLive(editCase.token(), editCase.id()), 200);

		assertSameKeysDeep(withWeather, example(LIVE, DATA_200), "data");
		assertThat(withoutWeather.get("weather").isNull()).isTrue();
		assertThat(example(LIVE, "/variants/noWeather/data").get("weather").isNull()).isTrue();
		assertSameKeysDeep(withoutWeather, example(LIVE, "/variants/noWeather/data"), "data");
	}

	@Test
	@DisplayName("AC-ED-F3 오류 응답의 code·message 가 계약 오류 예시와 같다(401·403·404·400·409·502, EDT-01·02)")
	void errorsMatchContract() throws Exception {
		EditCase editCase = newEditCase();
		EditCase stranger = newEditCase();
		EditCase closed = newEditCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED));
		EditCase frozen = newEditCase(EditFixtures.scenario().completed(1, 3));
		String id = editCase.id();

		for (String file : List.of(PREVIEW, APPLY)) {
			boolean apply = file.equals(APPLY);
			ContractAssertions.assertContractError(call(apply, null, id, ops(removeOp(editCase.itemId(1)))),
					ErrorCode.UNAUTHORIZED, file, "/responses/401");
			ContractAssertions.assertContractError(call(apply, stranger.token(), id, ops(removeOp(1L))),
					ErrorCode.FORBIDDEN, file, "/responses/403");
			ContractAssertions.assertContractError(
					call(apply, editCase.token(), UUID.randomUUID().toString(), ops(removeOp(1L))),
					ErrorCode.JOURNEY_NOT_FOUND, file, "/responses/404/journey");
			ContractAssertions.assertContractError(call(apply, editCase.token(), id, ops(removeOp(999_999L))),
					ErrorCode.JOURNEY_ITEM_NOT_FOUND, file, "/responses/404/item");
			ContractAssertions.assertContractError(call(apply, editCase.token(), id,
					ops("{\"type\":\"ADD\",\"add\":{\"placeType\":\"LOCAL_POI\",\"placeRefId\":424242,"
							+ "\"afterSeqNo\":1}}")), ErrorCode.PLACE_NOT_FOUND, file, "/responses/404/place");
			ContractAssertions.assertContractError(call(apply, editCase.token(), id, ops(addOp(spot(3), 1))),
					ErrorCode.INVALID_REQUEST, file, "/responses/400/duplicatePlace");
			ContractAssertions.assertContractError(call(apply, closed.token(), closed.id(),
					ops(removeOp(closed.itemId(1)))), ErrorCode.INVALID_STATUS_TRANSITION, file,
					"/responses/409/closedJourney");
			ContractAssertions.assertContractError(call(apply, frozen.token(), frozen.id(),
					ops(removeOp(frozen.itemId(1)))), ErrorCode.INVALID_REQUEST, file, "/responses/400/completedItem");
			ContractAssertions.assertContractError(call(apply, frozen.token(), frozen.id(),
					ops(removeOp(frozen.itemId(2)))), ErrorCode.INVALID_REQUEST, file,
					"/responses/400/beforeCompleted");
			ContractAssertions.assertContractError(call(apply, editCase.token(), id,
					ops(removeOp(editCase.itemId(1)), removeOp(editCase.itemId(2)), removeOp(editCase.itemId(3)),
							removeOp(editCase.itemId(4)), removeOp(editCase.itemId(5)))),
					ErrorCode.INVALID_REQUEST, file, "/responses/400/emptyResult");
			ContractAssertions.assertContractError(call(apply, editCase.token(), id, "{\"operations\":[]}"),
					ErrorCode.INVALID_REQUEST, file, "/responses/400/operationsSize");
			ContractAssertions.assertContractError(call(apply, editCase.token(), id,
					"{\"operations\":[{\"type\":\"REMOVE\",\"itemId\":" + editCase.itemId(1)
							+ ",\"add\":{\"placeType\":\"LOCAL_POI\",\"placeRefId\":1,\"afterSeqNo\":0}}]}"),
					ErrorCode.INVALID_REQUEST, file, "/responses/400/typeFields");
		}
		travelTimeService.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));
		ContractAssertions.assertContractError(call(false, editCase.token(), id, ops(removeOp(editCase.itemId(3)))),
				ErrorCode.ROUTE_CALL_FAILED, PREVIEW, "/responses/502");
	}

	private MvcResult call(boolean apply, String token, String journeyId, String body) throws Exception {
		return apply ? applyEdit(token, journeyId, body) : previewEdit(token, journeyId, body);
	}
}
