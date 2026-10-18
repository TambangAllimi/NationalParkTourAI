package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.TransportType;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * 재계획 확정 직후 EDT-02 편집의 앵커 시각(AC-MG-A1 통합, A6, T2). 현재 위치를 마지막 동결 항목(2번)의 좌표로 두고 11:10 에
 * 확정하면 동결 항목 출발(10:55)과 새 첫 항목 도착 사이에 휴식이 아닌 대기 15분이 생긴다. 새 첫 항목을 다른 장소로 교체하면
 * 그 대기가 보존돼 새 도착이 현재 시각(11:10)보다 이르지 않아야 한다. 단위 재현은 {@code EditPlannerAnchorTest}.
 */
@DisplayName("재계획 직후 편집의 앵커 시각 (통합: 실제 재계획 확정 → EDT-02, Fake 이동시간)")
class EditAnchorAfterReplanIntegrationTest extends ManageIntegrationSupport {

	private static final TransportType TRANSPORT = TransportType.PRIVATE_CAR;
	private static final int FIRST_NEW_INDEX = 2;

	@Test
	@DisplayName("AC-MG-A1 재계획 확정(11:10, 현재 위치=동결 2번 좌표) 뒤 새 첫 항목을 REPLACE 하면 새 도착 = 저장된 첫 새 항목 도착 − 경계 이동 + 새 이동 이고 현재 시각(11:10)보다 이르지 않다 — 수정 전에는 10:55 + 새 이동")
	void replacingTheFirstReplannedItemKeepsTheWaitUntilTheCurrentTime() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(List.of(spot(3).candidate(0.9), spot(4).candidate(0.8), spot(5).candidate(0.7)));
		GeoPointDto boundaryPoint = spot(2).point();
		JsonNode replanned = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10").from(boundaryPoint));
		JsonNode boundary = replanned.get("items").get(FIRST_NEW_INDEX - 1);
		JsonNode firstNew = replanned.get("items").get(FIRST_NEW_INDEX);
		assertThat(gapMinutes(boundary, firstNew)).as("전제: 동결 항목 출발과 첫 새 항목 도착 사이에 휴식이 아닌 대기가 있다")
				.isPositive();
		assertThat(instantOf(firstNew.get("arrivalTime"))).as("전제: 첫 새 항목은 현재 시각 이후").isAfterOrEqualTo(instantAt("11:10"));

		JsonNode edited = ApiJson.successData(applyEdit(editCase.token(), editCase.id(),
				ops(replaceOp(firstNew.get("itemId").longValue(), spot(6)))), 200);

		JsonNode placed = edited.get("items").get(FIRST_NEW_INDEX);
		assertThat(placed.get("placeRefId").longValue()).isEqualTo(spot(6).placeRefId());
		long newLegMin = fakeLegMin(boundaryPoint, spot(6).point(), TRANSPORT);
		Instant expected = instantOf(firstNew.get("arrivalTime"))
				.plusSeconds(60L * (newLegMin - boundary.get("travelTimeToNextMin").intValue()));
		assertThat(instantOf(placed.get("arrivalTime"))).as("새 첫 항목 도착").isEqualTo(expected);
		assertThat(instantOf(placed.get("arrivalTime"))).as("현재 시각 11:10 보다 이르지 않다")
				.isAfterOrEqualTo(instantAt("11:10"));
	}

	@Test
	@DisplayName("AC-MG-A1 같은 상황에서 새 첫 항목을 REMOVE 해도 다음 항목의 도착이 현재 시각(11:10)보다 이르지 않다")
	void removingTheFirstReplannedItemDoesNotPullTheNextItemBeforeTheCurrentTime() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(List.of(spot(3).candidate(0.9), spot(4).candidate(0.8), spot(5).candidate(0.7)));
		GeoPointDto boundaryPoint = spot(2).point();
		JsonNode replanned = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10").from(boundaryPoint));
		assertThat(replanned.get("items").size()).as("전제: 새 항목이 2개 이상").isGreaterThanOrEqualTo(FIRST_NEW_INDEX + 2);
		JsonNode firstNew = replanned.get("items").get(FIRST_NEW_INDEX);
		JsonNode second = replanned.get("items").get(FIRST_NEW_INDEX + 1);

		JsonNode edited = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(removeOp(firstNew.get("itemId").longValue()))), 200);

		JsonNode next = edited.get("items").get(FIRST_NEW_INDEX);
		assertThat(next.get("placeRefId").longValue()).isEqualTo(second.get("placeRefId").longValue());
		assertThat(instantOf(next.get("arrivalTime"))).as("현재 시각 11:10 보다 이르지 않다").isAfterOrEqualTo(instantAt("11:10"));
	}

	@Test
	@DisplayName("AC-MG-T2 앵커 보정 뒤 EDT-02 응답의 모든 시각 문자열은 +09:00 이다(재계획 확정 응답도 같다)")
	void everyTimestampStaysInKoreanOffset() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(List.of(spot(3).candidate(0.9), spot(4).candidate(0.8), spot(5).candidate(0.7)));
		JsonNode replanned = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10").from(spot(2).point()));
		long firstNewId = replanned.get("items").get(FIRST_NEW_INDEX).get("itemId").longValue();

		JsonNode edited = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(firstNewId, spot(6)))), 200);

		assertAllTimestampsAreKst(replanned);
		assertAllTimestampsAreKst(edited);
	}

	@Test
	@DisplayName("AC-MG-A6 전체 재계획(동결 0) 뒤 첫 항목 편집은 기존과 같다: 앵커는 출발지·출발 시각이고 새 도착 = 출발 시각 + 출발지→새 장소 이동이다")
	void firstItemEditAfterFullReplanKeepsUsingTheOriginAnchor() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		JsonNode replanned = confirmed(editCase, Req.of(ReplanReason.DELAY).at("09:30"));
		long firstId = replanned.get("items").get(0).get("itemId").longValue();

		JsonNode edited = ApiJson.successData(applyEdit(editCase.token(), editCase.id(),
				ops(replaceOp(firstId, spot(6)))), 200);

		JsonNode placed = edited.get("items").get(0);
		int originLegMin = (int) fakeLegMin(EditFixtures.ORIGIN, spot(6).point(), TRANSPORT);
		assertThat(placed.get("placeRefId").longValue()).isEqualTo(spot(6).placeRefId());
		assertThat(edited.get("timing").get("originTravelMin").intValue()).isEqualTo(originLegMin);
		assertThat(instantOf(placed.get("arrivalTime")))
				.isEqualTo(instantOf(edited.get("timing").get("departureTime")).plusSeconds(60L * originLegMin));
		assertThat(instantOf(edited.get("timing").get("departureTime"))).as("재계획 확정 시각 이전으로 가지 않는다")
				.isEqualTo(instantAt("09:30"));
	}
}
