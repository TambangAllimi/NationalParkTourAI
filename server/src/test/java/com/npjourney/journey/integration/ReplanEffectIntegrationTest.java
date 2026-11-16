package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.JourneyPortStubs.PortCall;
import com.npjourney.journey.integration.JourneyPortStubs.ScriptableTravelTimeService.Request;
import com.npjourney.journey.replan.ReplanFixtures;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * 사유별 효과(AC-RP-U1~U7)와 새 구간 계산 규칙(F3·F9·F11). 모두 같은 일정·같은 후보 풀에서 사유 DELAY 단독(기준선)과
 * 비교한다. 환경은 Fake 이동시간(자차 40km/h·대중교통 20km/h)이며 후보는 스크립트한 풀 또는 Fake 권역 후보다.
 */
@DisplayName("재계획 사유별 효과 (통합: Testcontainers PostgreSQL, Fake 포트 환경)")
class ReplanEffectIntegrationTest extends ReplanIntegrationSupport {

	private static final GeoPointDto NAEJANGSAN_AREA = new GeoPointDto(35.4890, 126.8890);
	private static final GeoPointDto DEOGYUSAN_AREA = new GeoPointDto(35.8604, 127.7466);

	private JsonNode baseline(EditCase editCase, Req request) throws Exception {
		return proposed(editCase, request.withCodes(ReplanReason.DELAY).withText(null));
	}

	private static GeoPointDto pointOf(JsonNode item) {
		return new GeoPointDto(item.get("lat").doubleValue(), item.get("lng").doubleValue());
	}

	// =====================================================================
	// U1 REDUCE_WALK
	// =====================================================================

	@Test
	@DisplayName("AC-RP-U1 REDUCE_WALK 가 결과를 바꾼다(교체): 세션 보통에서 기준선 TRAIL=T_N(NORMAL), REDUCE_WALK TRAIL=T_E(EASY)이고 이동시간 후보에서 T_N 이 빠진다")
	void reduceWalkReplacesTheTrail() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());

		JsonNode base = baseline(editCase, Req.of(ReplanReason.DELAY).at("09:00"));
		JsonNode reduced = proposed(editCase, Req.of(ReplanReason.REDUCE_WALK).at("09:00"));

		assertThat(refIds(base.get("after"))).contains(ReplanFixtures.TRAIL_N_ID)
				.doesNotContain(ReplanFixtures.TRAIL_E_ID);
		assertThat(refIds(reduced.get("after"))).contains(ReplanFixtures.TRAIL_E_ID)
				.doesNotContain(ReplanFixtures.TRAIL_N_ID);
		assertThat(reduced.get("after")).isNotEqualTo(base.get("after"));
		assertThat(categories(reduced.get("after"))).isEqualTo(categories(base.get("after")));
		assertThat(reduced.get("reasonText").stringValue()).isEqualTo(TEXT_REDUCE_WALK);
		List<PortCall<Request>> calls = travelTimeService.log().calls();
		assertThat(calls.get(0).argument().candidateCount()).as("기준선: 풀 5 + 귀가지").isEqualTo(6);
		assertThat(calls.get(1).argument().candidateCount()).as("REDUCE_WALK: T_N 제거 후 풀 4 + 귀가지").isEqualTo(5);
	}

	@Test
	@DisplayName("AC-RP-U1 REDUCE_WALK 가 결과를 바꾼다(제거): Fake 권역 덕유산(NORMAL 코스)에서 TRAIL 슬롯이 사라져 슬롯 수가 줄어든다")
	void reduceWalkRemovesNormalCourseInDeogyusan() throws Exception {
		EditCase editCase = newReplanCase(EditFixtures.scenario(), plainSession().withRegion("덕유산"));
		Req request = Req.of(ReplanReason.DELAY).at("09:00").from(DEOGYUSAN_AREA);

		JsonNode base = baseline(editCase, request);
		JsonNode reduced = proposed(editCase, request.withCodes(ReplanReason.REDUCE_WALK));

		assertThat(categories(base.get("after"))).contains("TRAIL");
		assertThat(categories(reduced.get("after"))).doesNotContain("TRAIL");
		assertThat(reduced.get("after").size()).isEqualTo(base.get("after").size() - 1);
		assertThat(reduced.get("after").size()).isGreaterThan(0);
	}

	@Test
	@DisplayName("AC-RP-U1c 변화가 없는 정상 케이스: Fake 권역 내장산(EASY 코스)·세션 쉬움은 REDUCE_WALK 로 결과가 바뀌지 않고 200 이다(오류 아님)")
	void reduceWalkDoesNotChangeEasyCourses() throws Exception {
		EditCase naejangsan = newReplanCase(EditFixtures.scenario(), plainSession().withRegion("내장산"));
		Req request = Req.of(ReplanReason.DELAY).at("09:00").from(NAEJANGSAN_AREA);

		JsonNode base = baseline(naejangsan, request);
		JsonNode reduced = proposed(naejangsan, request.withCodes(ReplanReason.REDUCE_WALK));

		assertThat(reduced.get("after")).isEqualTo(base.get("after"));
		assertThat(reduced.get("afterTiming")).isEqualTo(base.get("afterTiming"));
		assertThat(categories(reduced.get("after"))).contains("TRAIL");

		EditCase easySession = newReplanCase(EditFixtures.scenario(), plainSession().withWalkLevel("쉬움"));
		usePool(List.of(trailEasy(), food(), sight()));
		JsonNode easyBase = baseline(easySession, Req.of(ReplanReason.DELAY).at("09:00"));
		JsonNode easyReduced = proposed(easySession, Req.of(ReplanReason.REDUCE_WALK).at("09:00"));

		assertThat(easyReduced.get("after")).isEqualTo(easyBase.get("after"));
		assertThat(easyReduced.get("afterTiming")).isEqualTo(easyBase.get("afterTiming"));
	}

	// =====================================================================
	// U2 ADD_REST
	// =====================================================================

	@Test
	@DisplayName("AC-RP-U2 ADD_REST: 세션 휴식 없음(0)에서 새 구간 인접 쌍의 휴식이 0 → 30 이 되고 기준선과 도착 시각이 다르다")
	void addRestInsertsThirtyMinutes() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());

		JsonNode base = baseline(editCase, Req.of(ReplanReason.DELAY).at("09:00"));
		JsonNode rested = proposed(editCase, Req.of(ReplanReason.ADD_REST).at("09:00"));

		JsonNode baseItems = base.get("after");
		JsonNode restedItems = rested.get("after");
		assertThat(restedItems.size()).isGreaterThanOrEqualTo(2);
		for (int index = 0; index + 1 < baseItems.size(); index++) {
			assertThat(gapMinutes(baseItems.get(index), baseItems.get(index + 1))).isZero();
		}
		for (int index = 0; index + 1 < restedItems.size(); index++) {
			assertThat(gapMinutes(restedItems.get(index), restedItems.get(index + 1)))
					.as("쌍 (%d,%d) 의 휴식", index + 1, index + 2).isEqualTo(30);
		}
		assertThat(restedItems.get(1).get("arrivalTime")).isNotEqualTo(baseItems.get(1).get("arrivalTime"));
		assertThat(rested.get("reasonText").stringValue()).isEqualTo(TEXT_ADD_REST);
	}

	@Test
	@DisplayName("AC-RP-U2 세션 휴식이 이미 자주(30)이면 ADD_REST 는 max 라 결과가 기준선과 같다")
	void addRestIsNoOpForOftenSession() throws Exception {
		EditCase editCase = newReplanCase(EditFixtures.scenario(), withRestLevel(plainSession(), "자주"));
		usePool(richPool());

		JsonNode base = baseline(editCase, Req.of(ReplanReason.DELAY).at("09:00"));
		JsonNode rested = proposed(editCase, Req.of(ReplanReason.ADD_REST).at("09:00"));

		assertThat(rested.get("after")).isEqualTo(base.get("after"));
		assertThat(rested.get("afterTiming")).isEqualTo(base.get("afterTiming"));
	}

	// =====================================================================
	// U3 PREFER_TRANSIT
	// =====================================================================

	@Test
	@DisplayName("AC-RP-U3 PREFER_TRANSIT: TravelTimeService 가 PUBLIC_TRANSPORT 를 받고(기준선 PRIVATE_CAR, journey.transport 는 불변) 이동시간이 달라져 시각이 바뀐다")
	void preferTransitChangesTransportAndTimes() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		String transportBefore = journeyRow(editCase.id()).transport();

		JsonNode base = baseline(editCase, Req.of(ReplanReason.DELAY).at("09:00"));
		JsonNode transit = proposed(editCase, Req.of(ReplanReason.PREFER_TRANSIT).at("09:00"));

		assertThat(travelTimeService.log().calls()).extracting(call -> call.argument().transport())
				.containsExactly(TransportType.PRIVATE_CAR, TransportType.PUBLIC_TRANSPORT);
		assertThat(journeyRow(editCase.id()).transport()).isEqualTo(transportBefore);
		GeoPointDto baseFirst = pointOf(base.get("after").get(0));
		GeoPointDto transitFirst = pointOf(transit.get("after").get(0));
		assertThat(base.get("afterTiming").get("originTravelMin").intValue())
				.isEqualTo(fakeLegMin(CURRENT, baseFirst, TransportType.PRIVATE_CAR));
		assertThat(transit.get("afterTiming").get("originTravelMin").intValue())
				.isEqualTo(fakeLegMin(CURRENT, transitFirst, TransportType.PUBLIC_TRANSPORT));
		assertThat(transit.get("after")).isNotEqualTo(base.get("after"));
		assertThat(transit.get("reasonText").stringValue()).isEqualTo(TEXT_PREFER_TRANSIT);
	}

	// =====================================================================
	// U4 DELAY
	// =====================================================================

	@Test
	@DisplayName("AC-RP-U4 DELAY: 새 첫 항목 도착 = currentTime + 이동(현재 위치→첫 항목), TravelTimeService origin 은 요청 위치이고 before 의 남은 구간 시각과 다르다")
	void delayStartsFromCurrentTimeAndPlace() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(poolWithFrozenPlaces());

		JsonNode data = proposed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		JsonNode firstNew = data.get("after").get(2);
		int leg = fakeLegMin(CURRENT, pointOf(firstNew), TransportType.PRIVATE_CAR);
		assertThat(instantOf(firstNew.get("arrivalTime"))).isEqualTo(instantAt("11:10").plusSeconds(leg * 60L));
		assertThat(travelTimeService.log().calls().get(0).argument().origin()).isEqualTo(CURRENT);
		assertThat(firstNew.get("arrivalTime")).isNotEqualTo(data.get("before").get(2).get("arrivalTime"));
		assertThat(data.get("reasonText").stringValue()).isEqualTo(TEXT_DELAY);
		assertThat(codesOf(data.get("reasonCodes"))).containsExactly("DELAY");
	}

	// =====================================================================
	// U5 WEATHER
	// =====================================================================

	@Test
	@DisplayName("AC-RP-U5 WEATHER: 후보에 TRAIL·SIGHTSEEING·FOOD 가 있으면 새 구간에 TRAIL·SIGHTSEEING 슬롯이 없다")
	void weatherPrefersIndoor() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());

		JsonNode base = baseline(editCase, Req.of(ReplanReason.DELAY).at("09:00"));
		JsonNode indoor = proposed(editCase, Req.of(ReplanReason.WEATHER).at("09:00"));

		assertThat(categories(base.get("after"))).contains("TRAIL", "SIGHTSEEING");
		assertThat(indoor.get("after").size()).isGreaterThan(0);
		assertThat(categories(indoor.get("after"))).doesNotContain("TRAIL", "SIGHTSEEING").contains("FOOD");
		assertThat(indoor.get("reasonText").stringValue()).isEqualTo(TEXT_WEATHER);
	}

	@Test
	@DisplayName("AC-RP-U5 후보가 TRAIL·SIGHTSEEING 뿐이면 WEATHER 로 제외하지 않고 그대로 계획된다(200)")
	void weatherKeepsOutdoorWhenNothingElseExists() throws Exception {
		EditCase editCase = newFullCase();
		usePool(List.of(trailNormal(), sight()));

		JsonNode data = proposed(editCase, Req.of(ReplanReason.WEATHER).at("09:00"));

		assertThat(categories(data.get("after"))).containsExactlyInAnyOrder("TRAIL", "SIGHTSEEING");
	}

	// =====================================================================
	// U6 복합 · U7 서버 날씨 미판단
	// =====================================================================

	@Test
	@DisplayName("AC-RP-U6 복합(REDUCE_WALK+ADD_REST+PREFER_TRANSIT, 입력 순서 뒤섞임): 세 조정이 모두 반영되고 변경 이유는 3문장, reasonCodes 는 선언 순서다")
	void combinedReasons() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());

		JsonNode data = proposed(editCase,
				Req.ofNames("PREFER_TRANSIT", "REDUCE_WALK", "ADD_REST").at("09:00"));

		assertThat(refIds(data.get("after"))).contains(ReplanFixtures.TRAIL_E_ID)
				.doesNotContain(ReplanFixtures.TRAIL_N_ID);
		assertThat(travelTimeService.log().calls().get(0).argument().transport())
				.isEqualTo(TransportType.PUBLIC_TRANSPORT);
		JsonNode items = data.get("after");
		for (int index = 0; index + 1 < items.size(); index++) {
			assertThat(gapMinutes(items.get(index), items.get(index + 1))).isEqualTo(30);
		}
		assertThat(data.get("reasonText").stringValue())
				.isEqualTo(String.join(" ", TEXT_REDUCE_WALK, TEXT_ADD_REST, TEXT_PREFER_TRANSIT));
		assertThat(codesOf(data.get("reasonCodes"))).containsExactly("REDUCE_WALK", "ADD_REST", "PREFER_TRANSIT");
	}

	@Test
	@DisplayName("AC-RP-U7 서버는 날씨를 판단하지 않는다: WEATHER 제안·확정에서 WeatherClient 호출이 0회다")
	void serverDoesNotCallWeather() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());

		proposed(editCase, Req.of(ReplanReason.WEATHER).at("09:00"));
		confirmed(editCase, Req.of(ReplanReason.WEATHER).at("09:00"));

		assertThat(weatherClient.callCount()).isZero();
	}

	// =====================================================================
	// F3 연결 값 · F9 휴식 관계식 · F11 모두 완료
	// =====================================================================

	@Test
	@DisplayName("AC-RP-F3 연결 항목의 travelTimeToNextMin = min(이동(연결→새 첫), 새 첫 도착 − 연결 출발), estimated = 그 구간 값이고 시각은 그대로다(간격보다 긴 이동은 간격으로 클램프)")
	void boundaryTravelIsClampedToTheGap() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(poolWithFrozenPlaces());

		JsonNode data = proposed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		JsonNode boundary = data.get("after").get(1);
		JsonNode firstNew = data.get("after").get(2);
		JsonNode stored = data.get("before").get(1);
		int leg = fakeLegMin(spot(2).point(), pointOf(firstNew), TransportType.PRIVATE_CAR);
		long gap = Duration.between(instantOf(boundary.get("departureTime")), instantOf(firstNew.get("arrivalTime")))
				.toMinutes();
		assertThat(leg).as("이 시나리오는 이동이 간격보다 길다").isGreaterThan((int) gap);
		assertThat(boundary.get("travelTimeToNextMin").intValue()).isEqualTo((int) gap);
		assertThat(boundary.get("travelEstimated").booleanValue())
				.isEqualTo(fakeLegEstimated(spot(2).point(), pointOf(firstNew), TransportType.PRIVATE_CAR));
		assertThat(gapMinutes(boundary, firstNew)).isZero();
		assertThat(boundary.get("arrivalTime")).isEqualTo(stored.get("arrivalTime"));
		assertThat(boundary.get("departureTime")).isEqualTo(stored.get("departureTime"));
		assertThat(boundary.get("itemId")).isEqualTo(stored.get("itemId"));
		assertThat(boundary.get("completed").booleanValue()).isTrue();
	}

	@Test
	@DisplayName("AC-RP-F3 이동이 간격 안이면 이동값 그대로이고 연결 지점의 간격은 휴식이 아니라 0 이상의 대기·지연이다(15:00 에 재계획)")
	void boundaryTravelKeepsLegWithinGap() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(freshPool());

		JsonNode data = proposed(editCase, Req.of(ReplanReason.DELAY).at("15:00"));

		JsonNode boundary = data.get("after").get(1);
		JsonNode firstNew = data.get("after").get(2);
		int leg = fakeLegMin(spot(2).point(), pointOf(firstNew), TransportType.PRIVATE_CAR);
		long gap = Duration.between(instantOf(boundary.get("departureTime")), instantOf(firstNew.get("arrivalTime")))
				.toMinutes();
		assertThat(leg).isLessThan((int) gap);
		assertThat(boundary.get("travelTimeToNextMin").intValue()).isEqualTo(leg);
		assertThat(gapMinutes(boundary, firstNew)).isEqualTo(gap - leg).isGreaterThan(0);
	}

	@Test
	@DisplayName("AC-RP-F9 세션 휴식 자주(30)·동결 구간 있음: 새 구간 인접 쌍 휴식 30, 첫 새 항목 도착 = currentTime + 이동, 귀가 도착 = 마지막 출발 + 귀가 이동, 연결 지점 간격은 0 이상")
	void restRelationWithFrozenPrefix() throws Exception {
		EditCase editCase = newReplanCase(EditFixtures.scenario().completed(1, 2),
				withRestLevel(plainSession(), "자주"));
		usePool(List.of(spot(1).candidate(0.95), spot(2).candidate(0.9), sight(), experience(), sightAlt(), food()));

		JsonNode data = proposed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		JsonNode after = data.get("after");
		assertThat(after.size()).isGreaterThanOrEqualTo(4);
		for (int index = 2; index + 1 < after.size(); index++) {
			assertThat(gapMinutes(after.get(index), after.get(index + 1))).as("새 구간 쌍 %d", index + 1).isEqualTo(30);
		}
		JsonNode firstNew = after.get(2);
		assertThat(instantOf(firstNew.get("arrivalTime")))
				.isEqualTo(instantAt("11:10").plusSeconds(60L * fakeLegMin(CURRENT, pointOf(firstNew),
						TransportType.PRIVATE_CAR)));
		assertThat(gapMinutes(after.get(1), firstNew)).isGreaterThanOrEqualTo(0);
		JsonNode last = after.get(after.size() - 1);
		assertThat(instantOf(data.get("afterTiming").get("returnArrivalTime")))
				.isEqualTo(instantOf(last.get("departureTime")).plusSeconds(
						60L * data.get("afterTiming").get("returnTravelMin").intValue()));
		assertThat(data.get("afterTiming").get("returnTravelMin").intValue())
				.isEqualTo(fakeLegMin(pointOf(last), EditFixtures.ORIGIN, TransportType.PRIVATE_CAR));
	}

	@Test
	@DisplayName("AC-RP-F9 전체 재계획에서도 첫 새 항목 도착 = currentTime + 출발 이동(휴식 없음), 헤더 originTravelMin 은 그 이동이다")
	void restRelationForFullReplan() throws Exception {
		EditCase editCase = newReplanCase(EditFixtures.scenario(), withRestLevel(plainSession(), "자주"));
		usePool(richPool());

		JsonNode data = proposed(editCase, Req.of(ReplanReason.DELAY).at("09:20"));

		JsonNode items = data.get("after");
		int originLeg = data.get("afterTiming").get("originTravelMin").intValue();
		assertThat(instantOf(items.get(0).get("arrivalTime"))).isEqualTo(instantAt("09:20").plusSeconds(60L * originLeg));
		assertThat(originLeg).isEqualTo(fakeLegMin(CURRENT, pointOf(items.get(0)), TransportType.PRIVATE_CAR));
		for (int index = 0; index + 1 < items.size(); index++) {
			assertThat(gapMinutes(items.get(index), items.get(index + 1))).isEqualTo(30);
		}
	}

	@Test
	@DisplayName("AC-RP-F11 모든 항목이 완료되고 새 후보가 있으면 새 구간이 뒤에 이어지고(동결 불변), 새 후보가 없으면(동결 장소뿐) 400 NO_CANDIDATE 다")
	void allItemsCompleted() throws Exception {
		EditCase editCase = newReplanCase(EditFixtures.scenario().spots(1, 2).completed(1, 2));
		usePool(List.of(spot(1).candidate(), spot(2).candidate(), sight(), experience()));
		JsonNode before = ApiJson.successData(getJourney(editCase.token(), editCase.id()), 200).get("items");

		JsonNode data = proposed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		JsonNode after = data.get("after");
		assertThat(after.size()).isGreaterThan(2);
		for (int index = 0; index < 2; index++) {
			assertThat(after.get(index).get("itemId")).isEqualTo(before.get(index).get("itemId"));
			assertThat(after.get(index).get("arrivalTime")).isEqualTo(before.get(index).get("arrivalTime"));
			assertThat(after.get(index).get("completed").booleanValue()).isTrue();
		}
		assertThat(after.get(2).get("itemId").isNull()).isTrue();
		assertThat(after.get(2).get("seqNo").intValue()).isEqualTo(3);
		assertThat(categories(after).subList(2, after.size())).doesNotContain("TRAIL", "FOOD");

		usePool(List.of(spot(1).candidate(), spot(2).candidate()));
		String state = stateOf(editCase.id());
		assertRejectedWithoutChange(propose(editCase, Req.of(ReplanReason.DELAY).at("11:10")), editCase, state,
				ErrorCode.INVALID_REQUEST, MSG_NO_CANDIDATE);
	}
}
