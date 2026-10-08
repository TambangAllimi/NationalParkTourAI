package com.npjourney.journey.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.RouteSegmentDto;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("StubJourneyFactory 단위 테스트 (고정값·시간 정합성·결정론)")
class StubJourneyFactoryTest {

	private static final ZoneOffset KST = ZoneOffset.ofHours(9);

	private final JourneyResponseDto stub = StubJourneyFactory.naejangsanDayTrip();

	@Test
	@DisplayName("AC-F3 기본 값: 고정 journeyId, 내장산·계획중·당일·자차, reasonStatus=DONE, memo=null, 고정 createdAt")
	void hasFixedHeaderValues() {
		assertThat(stub.journeyId()).isEqualTo(UUID.fromString("00000000-0000-4000-8000-000000000001"));
		assertThat(stub.title()).isEqualTo("내장산 국립공원 당일여행 (예시)");
		assertThat(stub.region()).isEqualTo(ParkName.NAEJANGSAN);
		assertThat(stub.status()).isEqualTo(JourneyStatus.PLANNING);
		assertThat(stub.durationType()).isEqualTo(DurationType.DAY_TRIP);
		assertThat(stub.transport()).isEqualTo(TransportType.PRIVATE_CAR);
		assertThat(stub.startDate()).isEqualTo(LocalDate.of(2026, 10, 17));
		assertThat(stub.reasonStatus()).isEqualTo(ReasonStatus.DONE);
		assertThat(stub.memo()).isNull();
		OffsetDateTime fixed = OffsetDateTime.of(2026, 10, 8, 9, 0, 0, 0, KST);
		assertThat(stub.createdAt()).isEqualTo(fixed);
		assertThat(stub.updatedAt()).isEqualTo(fixed);
	}

	@Test
	@DisplayName("AC-F3 items 3개, seqNo 1·2·3, 모두 INITIAL·미완료, 추천 이유가 비어 있지 않다")
	void hasThreeInitialItems() {
		assertThat(stub.items()).extracting(JourneyItemResponseDto::seqNo).containsExactly(1, 2, 3);
		assertThat(stub.items()).extracting(JourneyItemResponseDto::itemId).containsExactly(1L, 2L, 3L);
		assertThat(stub.items()).extracting(JourneyItemResponseDto::placeRefId)
				.containsExactly(990001L, 990002L, 990003L);
		assertThat(stub.items()).extracting(JourneyItemResponseDto::placeType)
				.containsExactly(PlaceType.PARK_COURSE, PlaceType.LOCAL_POI, PlaceType.LOCAL_POI);
		assertThat(stub.items()).extracting(JourneyItemResponseDto::source)
				.containsExactly(DataSource.PLAN_A_OFFICIAL, DataSource.PLAN_B_PUBLIC, DataSource.PLAN_B_TEAM);
		assertThat(stub.items()).extracting(JourneyItemResponseDto::sourceUrl)
				.containsExactly("https://www.knps.or.kr", null, null);
		assertThat(stub.items()).allSatisfy(item -> {
			assertThat(item.addedVia()).isEqualTo(AddedVia.INITIAL);
			assertThat(item.completed()).isFalse();
			assertThat(item.recommendReason()).isNotBlank();
			assertThat(item.arrivalTime().getOffset()).isEqualTo(KST);
			assertThat(item.departureTime().getOffset()).isEqualTo(KST);
		});
		assertThat(stub.items().get(2).travelTimeToNextMin()).isNull();
	}

	@Test
	@DisplayName("AC-F4 항목 시간 정합성: durationMin = 출발-도착, 다음 도착 = 출발 + 다음까지 이동")
	void itemTimesAreConsistent() {
		List<JourneyItemResponseDto> items = stub.items();
		for (int i = 0; i < items.size(); i++) {
			JourneyItemResponseDto item = items.get(i);
			assertThat(minutesBetween(item.arrivalTime(), item.departureTime())).as("item %d 체류", i + 1)
					.isEqualTo(item.durationMin().longValue());
			if (i + 1 < items.size()) {
				assertThat(item.departureTime().plusMinutes(item.travelTimeToNextMin()))
						.as("item %d → %d", i + 1, i + 2).isEqualTo(items.get(i + 1).arrivalTime());
			}
		}
	}

	@Test
	@DisplayName("AC-F4 timing 정합성: 첫 도착 = 출발 + originTravelMin, 귀가 = 마지막 출발 + returnTravelMin")
	void timingIsConsistent() {
		JourneyTimingDto timing = stub.timing();
		List<JourneyItemResponseDto> items = stub.items();

		assertThat(timing.departureTime().plusMinutes(timing.originTravelMin())).isEqualTo(items.get(0).arrivalTime());
		assertThat(items.get(items.size() - 1).departureTime().plusMinutes(timing.returnTravelMin()))
				.isEqualTo(timing.returnArrivalTime());
		assertThat(timing.departureTime()).isEqualTo(OffsetDateTime.of(2026, 10, 17, 8, 0, 0, 0, KST));
		assertThat(timing.returnArrivalTime()).isEqualTo(OffsetDateTime.of(2026, 10, 17, 14, 10, 0, 0, KST));
	}

	@Test
	@DisplayName("AC-F4 segments: 출발지→1번 + 장소 간 구간(n개), 귀가 구간은 없다")
	void segmentsMatchItems() {
		List<RouteSegmentDto> segments = stub.segments();
		List<JourneyItemResponseDto> items = stub.items();
		JourneyTimingDto timing = stub.timing();

		assertThat(segments).hasSize(items.size());
		assertThat(segments.get(0)).isEqualTo(
				new RouteSegmentDto(0, 1, timing.originTravelMin(), timing.originTravelEstimated()));
		for (int k = 1; k < segments.size(); k++) {
			JourneyItemResponseDto from = items.get(k - 1);
			assertThat(segments.get(k)).as("segment %d", k)
					.isEqualTo(new RouteSegmentDto(k, k + 1, from.travelTimeToNextMin(), from.travelEstimated()));
		}
	}

	@Test
	@DisplayName("AC-F4 routeEstimated 는 출발·귀가·어느 항목 이동이든 근사치가 있으면 true (스텁은 ①→② 하나)")
	void routeEstimatedFollowsDefinition() {
		boolean anyEstimated = stub.timing().originTravelEstimated() || stub.timing().returnTravelEstimated()
				|| stub.items().stream().anyMatch(JourneyItemResponseDto::travelEstimated);

		assertThat(stub.routeEstimated()).isEqualTo(anyEstimated).isTrue();
		assertThat(stub.segments()).filteredOn(RouteSegmentDto::estimated)
				.containsExactly(new RouteSegmentDto(1, 2, 5, true));
	}

	@Test
	@DisplayName("AC-F4 mapRoute = [origin.point, items 좌표...]")
	void mapRouteFollowsOriginAndItems() {
		List<GeoPointDto> mapRoute = stub.mapRoute();

		assertThat(mapRoute).hasSize(stub.items().size() + 1);
		assertThat(mapRoute.get(0)).isEqualTo(stub.origin().point());
		assertThat(stub.origin().name()).isEqualTo("전주시 덕진구");
		assertThat(stub.origin().point()).isEqualTo(new GeoPointDto(35.847, 127.13));
		for (int i = 0; i < stub.items().size(); i++) {
			JourneyItemResponseDto item = stub.items().get(i);
			assertThat(mapRoute.get(i + 1)).isEqualTo(new GeoPointDto(item.lat(), item.lng()));
		}
	}

	@Test
	@DisplayName("AC-F4 결정론: 두 번 호출한 결과가 equals 이다")
	void isDeterministic() {
		assertThat(StubJourneyFactory.naejangsanDayTrip()).isEqualTo(StubJourneyFactory.naejangsanDayTrip());
	}

	private static long minutesBetween(OffsetDateTime from, OffsetDateTime to) {
		return ChronoUnit.MINUTES.between(from, to);
	}
}
