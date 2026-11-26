package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.pipeline.dto.WeatherForecastDto;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * JRN-06 진행 화면(통합). 현재 시각 기준 상대 시각 픽스처(±1시간 이상)로 current·next 를 확인하고 Clock 빈은 덮어쓰지 않는다
 * (AC-ED-L2·L4~L8, T1). 판정표 전체는 LiveItemSelectorTest 가 본다.
 */
@DisplayName("JRN-06 진행 화면 (통합: Testcontainers PostgreSQL, Fake 프로필, 상대 시각 픽스처, 날씨 스텁)")
class JourneyLiveIntegrationTest extends JourneyEditIntegrationSupport {

	/** 만든 Journey 와 항목 id(과거·현재·미래 순). */
	private record LiveCase(Caller owner, String sessionId, UUID journeyId, long pastId, long presentId,
			long futureId) {

		String id() {
			return journeyId.toString();
		}
	}

	/** 지금 기준 과거(4h~3h 전)·현재(1.5h 전~1.5h 후)·미래(3h 후~4h 후) 항목 3개. 모두 UTC 오프셋으로 저장한다. */
	private LiveCase newLiveCase(String dbStatus, boolean presentCompleted) throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		OffsetDateTime now = OffsetDateTime.now(java.time.ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
		UUID journeyId = fixtures.insertJourney(
				JourneySpec.of(owner.userId()).withSessionId(sessionId).withStatus(dbStatus));
		long past = fixtures.insertItem(journeyId, item(1, "과거 장소", now.minusHours(4), now.minusHours(3), false));
		long present = fixtures.insertItem(journeyId,
				item(2, "현재 장소", now.minusMinutes(90), now.plusMinutes(90), presentCompleted));
		long future = fixtures.insertItem(journeyId, item(3, "미래 장소", now.plusHours(3), now.plusHours(4), false));
		return new LiveCase(owner, sessionId, journeyId, past, present, future);
	}

	private static ItemSpec item(int seqNo, String name, OffsetDateTime arrival, OffsetDateTime departure,
			boolean completed) {
		return new ItemSpec(seqNo, "local_poi", 920_000L + seqNo, name, latOf(seqNo), lngOf(seqNo),
				"관광", arrival, departure, (int) ChronoUnit.MINUTES.between(arrival, departure), seqNo < 3 ? 10 : null,
				false, completed, null, "PLAN_B_공공", null);
	}

	private static double latOf(int seqNo) {
		return 35.40 + seqNo / 100.0;
	}

	private static double lngOf(int seqNo) {
		return 126.80 + seqNo / 100.0;
	}

	private static JsonNode data(MvcResult result) {
		return ApiJson.successData(result, 200);
	}

	@Test
	@DisplayName("AC-ED-L7 상대 시각 픽스처(과거·체류 중·미래)에서 currentItem=체류 중 항목, nextItem=미래 항목이고 시간이 지난 미완료 항목은 둘 다 아니다")
	void selectsCurrentAndNextFromRealClock() throws Exception {
		LiveCase liveCase = newLiveCase("진행중", false);

		JsonNode live = data(getLive(liveCase.owner().token(), liveCase.id()));

		assertThat(live.get("currentItem").get("itemId").longValue()).isEqualTo(liveCase.presentId());
		assertThat(live.get("nextItem").get("itemId").longValue()).isEqualTo(liveCase.futureId());
		JsonNode checklist = live.get("journey").get("items");
		assertThat(checklist.size()).isEqualTo(3);
		assertThat(checklist.get(0).get("completed").booleanValue()).as("과거 미완료는 체크리스트에 남는다").isFalse();
	}

	@Test
	@DisplayName("AC-ED-L1 체류 중인 항목이 이미 완료 처리되면 current=null, next=다음 미완료 항목이다")
	void completedPresentItemIsSkipped() throws Exception {
		LiveCase liveCase = newLiveCase("진행중", true);

		JsonNode live = data(getLive(liveCase.owner().token(), liveCase.id()));

		assertThat(live.get("currentItem").isNull()).isTrue();
		assertThat(live.get("nextItem").get("itemId").longValue()).isEqualTo(liveCase.futureId());
		assertThat(live.get("journey").get("items").get(1).get("completed").booleanValue()).isTrue();
	}

	@Test
	@DisplayName("AC-ED-L4 data 키는 정확히 journey·currentItem·nextItem·weather 이고 journey 는 17키·items[*] 는 18키이며 값이 없어도 키가 있다")
	void keysAreAlwaysPresent() throws Exception {
		LiveCase liveCase = newLiveCase("진행중", false);
		jdbc.update("update journey_item set is_completed = true where journey_id = cast(? as uuid)", liveCase.id());

		JsonNode live = data(getLive(liveCase.owner().token(), liveCase.id()));

		assertThat(ApiJson.keys(live)).containsExactly("currentItem", "journey", "nextItem", "weather");
		assertThat(live.get("currentItem").isNull()).isTrue();
		assertThat(live.get("nextItem").isNull()).isTrue();
		assertThat(ApiJson.keys(live.get("journey"))).hasSize(17);
		for (JsonNode item : live.get("journey").get("items")) {
			assertThat(ApiJson.keys(item)).hasSize(18);
			assertThat(item.get("completed").booleanValue()).isTrue();
		}
	}

	@Test
	@DisplayName("AC-ED-L2 날씨 값이 있으면 {condition, temperatureCelsius}, empty·RuntimeException 이면 200 + weather=null 이고 journey·current·next 는 그대로다")
	void weatherVariants() throws Exception {
		LiveCase liveCase = newLiveCase("진행중", false);
		weatherClient.respondWith(new WeatherForecastDto(WeatherForecastDto.WeatherCondition.RAIN, 14));
		JsonNode withWeather = data(getLive(liveCase.owner().token(), liveCase.id()));
		weatherClient.respondWith(null);
		JsonNode empty = data(getLive(liveCase.owner().token(), liveCase.id()));
		weatherClient.failWith(new IllegalStateException("기상청-비밀-8e0d"));
		MvcResult failedResult = getLive(liveCase.owner().token(), liveCase.id());
		JsonNode failed = data(failedResult);

		assertThat(ApiJson.keys(withWeather.get("weather"))).containsExactly("condition", "temperatureCelsius");
		assertThat(withWeather.get("weather").get("condition").stringValue()).isEqualTo("RAIN");
		assertThat(withWeather.get("weather").get("temperatureCelsius").intValue()).isEqualTo(14);
		assertThat(empty.get("weather").isNull()).isTrue();
		assertThat(failed.get("weather").isNull()).isTrue();
		for (String key : List.of("journey", "currentItem", "nextItem")) {
			assertThat(empty.get(key)).as(key).isEqualTo(withWeather.get(key));
			assertThat(failed.get(key)).as(key).isEqualTo(withWeather.get(key));
		}
		assertThat(ApiJson.bodyText(failedResult)).doesNotContain("기상청-비밀-8e0d");
	}

	@Test
	@DisplayName("AC-ED-L3 날씨 좌표는 current ?? next ?? 출발지다")
	void weatherCoordinates() throws Exception {
		LiveCase liveCase = newLiveCase("진행중", false);
		data(getLive(liveCase.owner().token(), liveCase.id()));
		jdbc.update("update journey_item set is_completed = true where item_id in (?, ?)", liveCase.presentId(),
				liveCase.futureId());
		data(getLive(liveCase.owner().token(), liveCase.id()));
		jdbc.update("update journey_item set is_completed = true where journey_id = cast(? as uuid)", liveCase.id());
		data(getLive(liveCase.owner().token(), liveCase.id()));

		List<ScriptableWeatherClient.Call> calls = weatherClient.calls();
		assertThat(calls).hasSize(3);
		assertThat(calls.get(0).lat()).as("current").isEqualTo(latOf(2));
		assertThat(calls.get(0).lng()).isEqualTo(lngOf(2));
		assertThat(calls.get(1).lat()).as("모두 완료·current 없음 → 출발지").isEqualTo(35.847);
		assertThat(calls.get(2).lat()).isEqualTo(35.847);
		assertThat(calls.get(2).lng()).isEqualTo(127.13);
	}

	@Test
	@DisplayName("AC-ED-L5 PLANNING·IN_PROGRESS·COMPLETED 모두 200 이다")
	void everyStatusIsReadable() throws Exception {
		for (String status : List.of("계획중", "진행중", "종료")) {
			LiveCase liveCase = newLiveCase(status, false);

			MvcResult result = getLive(liveCase.owner().token(), liveCase.id());

			assertThat(result.getResponse().getStatus()).as(status).isEqualTo(200);
		}
	}

	@Test
	@DisplayName("AC-ED-L6 토큰 없음 401, 남의 Journey 403, 없는 Journey 404, 경로 형식 오류 400")
	void authErrors() throws Exception {
		LiveCase liveCase = newLiveCase("진행중", false);
		Caller stranger = newGuest();

		ApiJson.errorWithDefaultMessage(getLive(null, liveCase.id()), ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(getLive(stranger.token(), liveCase.id()), ErrorCode.FORBIDDEN);
		ApiJson.errorWithDefaultMessage(getLive(liveCase.owner().token(), UUID.randomUUID().toString()),
				ErrorCode.JOURNEY_NOT_FOUND);
		ApiJson.errorWithDefaultMessage(getLive(liveCase.owner().token(), "abc"), ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("AC-ED-L8 DB 변화 0·LLM 0이고 날씨 호출은 트랜잭션 밖이다")
	void isReadOnly() throws Exception {
		LiveCase liveCase = newLiveCase("진행중", false);
		String before = stateOf(liveCase.id());
		weatherClient.respondWith(new WeatherForecastDto(WeatherForecastDto.WeatherCondition.CLEAR, 20));

		data(getLive(liveCase.owner().token(), liveCase.id()));

		assertThat(stateOf(liveCase.id())).isEqualTo(before);
		assertThat(reasonGeneration.count()).isZero();
		assertThat(weatherClient.calls()).hasSize(1).allMatch(call -> !call.transactionActive());
	}

	@Test
	@DisplayName("AC-ED-T1 진행 화면의 journey·currentItem·nextItem 모든 시각 문자열이 +09:00 으로 끝난다(DB 에는 UTC 로 저장)")
	void everyTimestampIsKst() throws Exception {
		LiveCase liveCase = newLiveCase("진행중", false);

		JsonNode live = data(getLive(liveCase.owner().token(), liveCase.id()));

		assertAllTimestampsAreKst(live);
		assertThat(live.get("currentItem").get("arrivalTime").stringValue()).endsWith(KST_SUFFIX);
		assertThat(live.get("nextItem").get("departureTime").stringValue()).endsWith(KST_SUFFIX);
		assertThat(live.get("journey").get("timing").get("departureTime").stringValue()).endsWith(KST_SUFFIX);
	}
}
