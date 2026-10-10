package com.npjourney.journey.dto;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JEONJU;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JOURNEY_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.ORIGIN_NAME;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.CREATED_AT;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.DATE;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.headerOnly;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.kst;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.storedJourney;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.storedJourneyWithItemsReversed;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.entity.Journey;
import java.lang.reflect.RecordComponent;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("JourneyResponseDto.from / JourneyItemResponseDto.from (Spring 없음, dto 는 JaCoCo 제외라 AC 로 직접 보호)")
class JourneyResponseDtoTest {

	private static final GeoPointDto TRAIL = new GeoPointDto(35.489, 126.889);
	private static final GeoPointDto FOOD = new GeoPointDto(35.5, 126.88);
	private static final GeoPointDto VIEW = new GeoPointDto(35.485, 126.895);

	// ---- AC-M1 ----

	@Test
	@DisplayName("AC-M1 헤더 필드가 엔티티 값 그대로 매핑된다(journeyId·title·region·status·durationType·transport·startDate·reasonStatus·memo)")
	void mapsHeaderFields() {
		JourneyResponseDto dto = JourneyResponseDto.from(storedJourney());

		assertThat(dto.journeyId()).isEqualTo(JOURNEY_ID);
		assertThat(dto.title()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(dto.region()).isEqualTo(ParkName.NAEJANGSAN);
		assertThat(dto.status()).isEqualTo(JourneyStatus.PLANNING);
		assertThat(dto.durationType()).isEqualTo(DurationType.DAY_TRIP);
		assertThat(dto.transport()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
		assertThat(dto.startDate()).isEqualTo(DATE);
		assertThat(dto.reasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(dto.memo()).isNull();
		assertThat(dto.createdAt()).isEqualTo(CREATED_AT);
		assertThat(dto.updatedAt()).isEqualTo(CREATED_AT);
	}

	@Test
	@DisplayName("AC-M1 origin(name+point), timing(6개 값), returnArrivalTime=마지막 departure + returnTravelMin")
	void mapsOriginAndTiming() {
		JourneyResponseDto dto = JourneyResponseDto.from(storedJourney());

		assertThat(dto.origin()).isEqualTo(new JourneyEndpointDto(ORIGIN_NAME, JEONJU));
		assertThat(dto.timing()).isEqualTo(new JourneyTimingDto(kst("08:00"), 70, false, 60, true, kst("13:50")));
	}

	@Test
	@DisplayName("AC-M1 segments 는 (0,1,70,false),(1,2,5,true),(2,3,25,false), routeEstimated=true, mapRoute 4점")
	void mapsSegmentsRouteAndMapRoute() {
		JourneyResponseDto dto = JourneyResponseDto.from(storedJourney());

		assertThat(dto.segments()).containsExactly(new RouteSegmentDto(0, 1, 70, false),
				new RouteSegmentDto(1, 2, 5, true), new RouteSegmentDto(2, 3, 25, false));
		assertThat(dto.routeEstimated()).isTrue();
		assertThat(dto.mapRoute()).containsExactly(JEONJU, TRAIL, FOOD, VIEW);
	}

	@Test
	@DisplayName("AC-M1 items[0..2] 전 필드: itemId·seqNo·placeType/placeRefId·이름·카테고리·좌표·시각·분·추정·완료·출처·addedVia")
	void mapsItems() {
		List<JourneyItemResponseDto> items = JourneyResponseDto.from(storedJourney()).items();

		assertThat(items).hasSize(3);
		assertThat(items.get(0)).isEqualTo(new JourneyItemResponseDto(101L, 1, PlaceType.PARK_COURSE, 900001L,
				"내장산 단풍길 탐방로(샘플)", PlaceCategory.TRAIL, 35.489, 126.889, kst("09:10"), kst("10:40"), 90, 5, true,
				false, null, DataSource.PLAN_A_OFFICIAL, "https://www.knps.or.kr", AddedVia.INITIAL));
		assertThat(items.get(1)).isEqualTo(new JourneyItemResponseDto(102L, 2, PlaceType.LOCAL_POI, 900002L,
				"정읍 한식당(샘플)", PlaceCategory.FOOD, 35.5, 126.88, kst("10:45"), kst("11:45"), 60, 25, false, false,
				null, DataSource.PLAN_B_TEAM, null, AddedVia.INITIAL));
		assertThat(items.get(2)).isEqualTo(new JourneyItemResponseDto(103L, 3, PlaceType.LOCAL_POI, 900003L,
				"내장호 전망대(샘플)", PlaceCategory.SIGHTSEEING, 35.485, 126.895, kst("12:10"), kst("12:50"), 40, null,
				false, false, null, null, null, AddedVia.INITIAL));
	}

	@Test
	@DisplayName("AC-M1 JourneyItemResponseDto.from 은 항목 하나를 단독으로 변환한다")
	void mapsSingleItem() {
		Journey journey = storedJourney();

		JourneyItemResponseDto dto = JourneyItemResponseDto.from(journey.getItems().get(1));

		assertThat(dto.itemId()).isEqualTo(102L);
		assertThat(dto.placeName()).isEqualTo("정읍 한식당(샘플)");
		assertThat(dto.lat()).isEqualTo(35.5);
		assertThat(dto.lng()).isEqualTo(126.88);
		assertThat(dto.source()).isEqualTo(DataSource.PLAN_B_TEAM);
		assertThat(dto.sourceUrl()).isNull();
	}

	// ---- AC-M2 ----

	@Test
	@DisplayName("AC-M2 returnArrivalTime = 마지막 departure(12:50) + returnTravelMin(60) = 13:50+09:00")
	void computesReturnArrival() {
		assertThat(JourneyResponseDto.from(storedJourney()).timing().returnArrivalTime()).isEqualTo(kst("13:50"));
	}

	@Test
	@DisplayName("AC-M2 returnTravelMin 이 null 이면 returnArrivalTime 은 null")
	void returnArrivalIsNullWithoutReturnTravel() {
		Journey journey = storedJourney();
		journey.recordDeparture(ORIGIN_NAME, new GeoPoint(JEONJU.lat(), JEONJU.lng()), kst("08:00"), 70, false, null,
				false);

		JourneyTimingDto timing = JourneyResponseDto.from(journey).timing();

		assertThat(timing).isNotNull();
		assertThat(timing.returnTravelMin()).isNull();
		assertThat(timing.returnArrivalTime()).isNull();
	}

	@Test
	@DisplayName("AC-M2 항목이 없으면 returnArrivalTime 은 null")
	void returnArrivalIsNullWithoutItems() {
		JourneyTimingDto timing = JourneyResponseDto.from(headerOnly(false, false)).timing();

		assertThat(timing).isNotNull();
		assertThat(timing.returnArrivalTime()).isNull();
	}

	@Test
	@DisplayName("AC-M2 마지막 항목의 departureTime 이 null 이면 returnArrivalTime 은 null")
	void returnArrivalIsNullWithoutLastDeparture() {
		Journey journey = storedJourney();
		journey.getItems().get(2).schedule(kst("12:10"), null, 40, null, false);

		assertThat(JourneyResponseDto.from(journey).timing().returnArrivalTime()).isNull();
	}

	@Test
	@DisplayName("AC-M2 departureTime 이 null 이면 timing 자체가 null")
	void timingIsNullWithoutDepartureTime() {
		Journey journey = storedJourney();
		journey.recordDeparture(ORIGIN_NAME, new GeoPoint(JEONJU.lat(), JEONJU.lng()), null, 70, false, 60, true);

		assertThat(JourneyResponseDto.from(journey).timing()).isNull();
	}

	// ---- AC-M3 ----

	static Stream<Arguments> routeEstimatedCases() {
		return Stream.of(
				Arguments.of("(i) 모두 false", false, false, false, false, false, false),
				Arguments.of("(ii) 출발 구간만 true", true, false, false, false, false, true),
				Arguments.of("(iii) 귀가 구간만 true", false, true, false, false, false, true),
				Arguments.of("(iv-1) 첫 항목만 true", false, false, true, false, false, true),
				Arguments.of("(iv-2) 둘째 항목만 true", false, false, false, true, false, true),
				Arguments.of("(iv-3) 마지막 항목만 true", false, false, false, false, true, true));
	}

	@ParameterizedTest(name = "[{index}] {0} → {6}")
	@MethodSource("routeEstimatedCases")
	@DisplayName("AC-M3 routeEstimated = originEstimated ∨ returnEstimated ∨ 어떤 item.travelEstimated")
	void computesRouteEstimated(String label, boolean origin, boolean returned, boolean item1, boolean item2,
			boolean item3, boolean expected) {
		Journey journey = storedJourney(origin, returned, item1, item2, item3);

		assertThat(JourneyResponseDto.from(journey).routeEstimated()).isEqualTo(expected);
	}

	// ---- AC-M4 ----

	@Test
	@DisplayName("AC-M4 items 를 seqNo 역순으로 넣어도 응답 items·segments·mapRoute 가 seqNo 오름차순")
	void sortsBySeqNo() {
		Journey reversed = storedJourneyWithItemsReversed();
		assertThat(reversed.getItems()).extracting(item -> item.getSeqNo()).containsExactly(3, 2, 1);

		JourneyResponseDto dto = JourneyResponseDto.from(reversed);

		assertThat(dto.items()).extracting(JourneyItemResponseDto::seqNo).containsExactly(1, 2, 3);
		assertThat(dto.segments()).extracting(RouteSegmentDto::toSeqNo).containsExactly(1, 2, 3);
		assertThat(dto.segments()).extracting(RouteSegmentDto::fromSeqNo).containsExactly(0, 1, 2);
		assertThat(dto.mapRoute()).containsExactly(JEONJU, TRAIL, FOOD, VIEW);
		assertThat(dto.timing().returnArrivalTime()).isEqualTo(kst("13:50"));
	}

	// ---- AC-M5 ----

	@Test
	@DisplayName("AC-M5 origin lat/lng 가 null 이면 origin=null, mapRoute 는 항목 좌표만")
	void handlesNullOriginCoordinates() {
		Journey journey = storedJourney();
		journey.recordDeparture(ORIGIN_NAME, new GeoPoint(null, null), kst("08:00"), 70, false, 60, true);

		JourneyResponseDto dto = JourneyResponseDto.from(journey);

		assertThat(dto.origin()).isNull();
		assertThat(dto.mapRoute()).containsExactly(TRAIL, FOOD, VIEW);
	}

	@Test
	@DisplayName("AC-M5 origin 의 lat 만 있고 lng 가 null 이어도 origin=null")
	void handlesHalfOriginCoordinates() {
		Journey journey = storedJourney();
		journey.recordDeparture(ORIGIN_NAME, new GeoPoint(35.0, null), kst("08:00"), 70, false, 60, true);

		assertThat(JourneyResponseDto.from(journey).origin()).isNull();
	}

	@Test
	@DisplayName("AC-M5 origin 객체 자체가 null 이어도 origin=null")
	void handlesNullOrigin() {
		Journey journey = storedJourney();
		journey.recordDeparture(ORIGIN_NAME, null, kst("08:00"), 70, false, 60, true);

		JourneyResponseDto dto = JourneyResponseDto.from(journey);

		assertThat(dto.origin()).isNull();
		assertThat(dto.mapRoute()).hasSize(3);
	}

	@Test
	@DisplayName("AC-M5 sourceInfo 가 null 인 항목은 source·sourceUrl 이 null")
	void handlesNullSourceInfo() {
		JourneyItemResponseDto third = JourneyResponseDto.from(storedJourney()).items().get(2);

		assertThat(third.source()).isNull();
		assertThat(third.sourceUrl()).isNull();
	}

	@Test
	@DisplayName("AC-M5 항목 0개 → segments=[], mapRoute=[origin], items=[]")
	void handlesNoItems() {
		JourneyResponseDto dto = JourneyResponseDto.from(headerOnly(false, false));

		assertThat(dto.items()).isEmpty();
		assertThat(dto.segments()).isEmpty();
		assertThat(dto.mapRoute()).containsExactly(JEONJU);
	}

	// ---- AC-M6 ----

	@Test
	@DisplayName("AC-M6 PENDING: recommendReason 이 모두 null 이어도 그대로 null")
	void keepsNullRecommendReasons() {
		JourneyResponseDto dto = JourneyResponseDto.from(storedJourney());

		assertThat(dto.reasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(dto.items()).extracting(JourneyItemResponseDto::recommendReason).containsOnlyNulls();
	}

	@Test
	@DisplayName("AC-M6 엔티티가 recommendReason 을 가지면 그 값이 나온다")
	void mapsRecommendReasonWhenPresent() {
		Journey journey = storedJourney();
		journey.getItems().get(0).updateReason("단풍길이라 첫 일정으로 부담이 적어요.");

		List<JourneyItemResponseDto> items = JourneyResponseDto.from(journey).items();

		assertThat(items.get(0).recommendReason()).isEqualTo("단풍길이라 첫 일정으로 부담이 적어요.");
		assertThat(items.get(1).recommendReason()).isNull();
	}

	// ---- AC-M7 / M8 ----

	@ParameterizedTest(name = "AC-M7: {0} 의 구성요소 타입에 엔티티·임베더블이 없다")
	@ValueSource(classes = {JourneyResponseDto.class, JourneyItemResponseDto.class, JourneyTimingDto.class,
			RouteSegmentDto.class, JourneyEndpointDto.class})
	void doesNotExposeEntitiesOrEmbeddables(Class<?> record) {
		for (RecordComponent component : record.getRecordComponents()) {
			String typeName = component.getGenericType().getTypeName();
			assertThat(typeName).as("%s.%s", record.getSimpleName(), component.getName())
					.doesNotContain("journey.entity").doesNotContain("common.embeddable");
		}
	}

	@Test
	@DisplayName("AC-M8 키 불변: JourneyResponseDto 17개, JourneyItemResponseDto 18개, JourneyTimingDto 6개, RouteSegmentDto 4개, JourneyEndpointDto 2개")
	void keepsComponentCounts() {
		assertThat(JourneyResponseDto.class.getRecordComponents()).hasSize(17);
		assertThat(JourneyItemResponseDto.class.getRecordComponents()).hasSize(18);
		assertThat(JourneyTimingDto.class.getRecordComponents()).hasSize(6);
		assertThat(RouteSegmentDto.class.getRecordComponents()).hasSize(4);
		assertThat(JourneyEndpointDto.class.getRecordComponents()).hasSize(2);
	}

	@Test
	@DisplayName("AC-M8 구성요소 이름이 session.handoff 2.4 와 같다")
	void keepsComponentNames() {
		assertThat(names(JourneyResponseDto.class)).containsExactly("journeyId", "title", "region", "status",
				"durationType", "transport", "startDate", "items", "origin", "timing", "segments", "routeEstimated",
				"reasonStatus", "memo", "mapRoute", "createdAt", "updatedAt");
		assertThat(names(JourneyItemResponseDto.class)).containsExactly("itemId", "seqNo", "placeType", "placeRefId",
				"placeName", "category", "lat", "lng", "arrivalTime", "departureTime", "durationMin",
				"travelTimeToNextMin", "travelEstimated", "completed", "recommendReason", "source", "sourceUrl",
				"addedVia");
		assertThat(names(JourneyTimingDto.class)).containsExactly("departureTime", "originTravelMin",
				"originTravelEstimated", "returnTravelMin", "returnTravelEstimated", "returnArrivalTime");
		assertThat(names(RouteSegmentDto.class)).containsExactly("fromSeqNo", "toSeqNo", "durationMin", "estimated");
		assertThat(names(JourneyEndpointDto.class)).containsExactly("name", "point");
	}

	private static List<String> names(Class<?> record) {
		return Arrays.stream(record.getRecordComponents()).map(RecordComponent::getName).toList();
	}

	@Test
	@DisplayName("AC-M1 변환 결과의 시각 값은 입력 시각과 같은 순간이다(+09:00 오프셋 유지)")
	void keepsOffsets() {
		JourneyResponseDto dto = JourneyResponseDto.from(storedJourney());

		OffsetDateTime departure = dto.timing().departureTime();
		assertThat(departure.getOffset()).isEqualTo(kst("08:00").getOffset());
		assertThat(dto.items()).allSatisfy(
				item -> assertThat(item.arrivalTime().getOffset()).isEqualTo(kst("08:00").getOffset()));
	}
}
