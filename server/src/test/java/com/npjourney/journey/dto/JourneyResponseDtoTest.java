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
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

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

	// ---- AC-JR-T1: 응답 시각 +09:00 정규화 ----

	private static final ZoneOffset SEOUL = ZoneOffset.ofHours(9);

	/** 시각을 Z·+00:00·-05:00·+09:00 으로 섞어 채운 Journey(순간은 storedJourney 와 같다). */
	private static Journey journeyWithMixedOffsets() {
		Journey journey = storedJourney();
		journey.recordDeparture(ORIGIN_NAME, new GeoPoint(JEONJU.lat(), JEONJU.lng()),
				OffsetDateTime.parse("2026-10-16T23:00:00Z"), 70, false, 60, true);
		journey.getItems().get(0).schedule(OffsetDateTime.parse("2026-10-17T00:10:00+00:00"),
				OffsetDateTime.parse("2026-10-16T20:40:00-05:00"), 90, 5, true);
		journey.getItems().get(1).schedule(OffsetDateTime.parse("2026-10-17T10:45:00+09:00"),
				OffsetDateTime.parse("2026-10-17T02:45:00Z"), 60, 25, false);
		journey.getItems().get(2).schedule(OffsetDateTime.parse("2026-10-16T22:10:00-05:00"),
				OffsetDateTime.parse("2026-10-17T03:50:00Z"), 40, null, false);
		ReflectionTestUtils.setField(journey, "createdAt", OffsetDateTime.parse("2026-10-16T12:30:00Z"));
		ReflectionTestUtils.setField(journey, "updatedAt", OffsetDateTime.parse("2026-10-16T07:30:07-05:00"));
		return journey;
	}

	/** AssertJ 의 OffsetDateTime isEqualTo 는 순간만 비교하므로, 오프셋까지 같은지는 문자열로 비교한다. */
	private static void assertSameTextAs(OffsetDateTime actual, OffsetDateTime expectedKst) {
		assertThat(actual).isNotNull();
		assertThat(actual.toString()).isEqualTo(expectedKst.toString());
	}

	@Test
	@DisplayName("AC-JR-T1 timing·items·createdAt·updatedAt 의 오프셋이 모두 정확히 +09:00 이다(입력 오프셋은 Z/+00:00/-05:00/+09:00 혼합)")
	void normalizesEveryTimestampToSeoulOffset() {
		JourneyResponseDto dto = JourneyResponseDto.from(journeyWithMixedOffsets());

		assertThat(dto.timing().departureTime().getOffset()).isEqualTo(SEOUL);
		assertThat(dto.timing().returnArrivalTime().getOffset()).isEqualTo(SEOUL);
		assertThat(dto.items()).allSatisfy(item -> {
			assertThat(item.arrivalTime().getOffset()).isEqualTo(SEOUL);
			assertThat(item.departureTime().getOffset()).isEqualTo(SEOUL);
		});
		assertThat(dto.createdAt().getOffset()).isEqualTo(SEOUL);
		assertThat(dto.updatedAt().getOffset()).isEqualTo(SEOUL);
	}

	@Test
	@DisplayName("AC-JR-T1 정규화 후에도 같은 순간이다: 같은 값의 KST 시각과 equals 이고 toInstant 가 원본과 같다")
	void normalizationKeepsTheInstant() {
		JourneyResponseDto dto = JourneyResponseDto.from(journeyWithMixedOffsets());

		assertSameTextAs(dto.timing().departureTime(), kst("08:00"));
		assertThat(dto.timing().departureTime().toInstant())
				.isEqualTo(OffsetDateTime.parse("2026-10-16T23:00:00Z").toInstant());
		assertSameTextAs(dto.items().get(0).arrivalTime(), kst("09:10"));
		assertSameTextAs(dto.items().get(0).departureTime(), kst("10:40"));
		assertSameTextAs(dto.items().get(1).arrivalTime(), kst("10:45"));
		assertSameTextAs(dto.items().get(1).departureTime(), kst("11:45"));
		assertSameTextAs(dto.items().get(2).arrivalTime(), kst("12:10"));
		assertSameTextAs(dto.items().get(2).departureTime(), kst("12:50"));
		assertSameTextAs(dto.createdAt(), CREATED_AT);
		assertSameTextAs(dto.updatedAt(), OffsetDateTime.of(2026, 10, 16, 21, 30, 7, 0, SEOUL));
	}

	@Test
	@DisplayName("AC-JR-T1 returnArrivalTime 은 원본 마지막 출발(UTC 표기) + 귀가 분과 같은 순간이고 +09:00 이다")
	void returnArrivalIsComputedFromOriginalThenNormalized() {
		JourneyResponseDto dto = JourneyResponseDto.from(journeyWithMixedOffsets());

		OffsetDateTime expectedInstant = OffsetDateTime.parse("2026-10-17T03:50:00Z").plusMinutes(60);
		assertThat(dto.timing().returnArrivalTime().toInstant()).isEqualTo(expectedInstant.toInstant());
		assertSameTextAs(dto.timing().returnArrivalTime(), kst("13:50"));
		assertThat(dto.timing().returnArrivalTime().toString()).endsWith("+09:00");
	}

	@Test
	@DisplayName("AC-JR-T1 null 시각은 null 로 남고 startDate 는 변하지 않는다(UTC 로는 하루 전인 출발 시각이어도)")
	void keepsNullTimesAndStartDate() {
		Journey journey = journeyWithMixedOffsets();
		journey.getItems().get(0).schedule(null, null, 90, 5, true);
		ReflectionTestUtils.setField(journey, "createdAt", null);
		ReflectionTestUtils.setField(journey, "updatedAt", null);

		JourneyResponseDto dto = JourneyResponseDto.from(journey);

		assertThat(dto.items().get(0).arrivalTime()).isNull();
		assertThat(dto.items().get(0).departureTime()).isNull();
		assertThat(dto.createdAt()).isNull();
		assertThat(dto.updatedAt()).isNull();
		assertThat(dto.startDate()).isEqualTo(DATE);
		assertThat(dto.timing().departureTime().toLocalDate()).isEqualTo(DATE);
	}

	@Test
	@DisplayName("AC-JR-T1 마지막 항목 출발 시각이 null 이면 returnArrivalTime 은 null 이고 timing 의 나머지는 정규화된다")
	void nullLastDepartureKeepsReturnArrivalNull() {
		Journey journey = journeyWithMixedOffsets();
		journey.getItems().get(2).schedule(OffsetDateTime.parse("2026-10-17T03:10:00Z"), null, 40, null, false);

		JourneyTimingDto timing = JourneyResponseDto.from(journey).timing();

		assertThat(timing.returnArrivalTime()).isNull();
		assertSameTextAs(timing.departureTime(), kst("08:00"));
	}

	@Test
	@DisplayName("AC-JR-T1 JourneyItemResponseDto.from 도 항목 시각을 +09:00 으로 정규화한다")
	void itemFromNormalizesOffsets() {
		Journey journey = journeyWithMixedOffsets();

		JourneyItemResponseDto item = JourneyItemResponseDto.from(journey.getItems().get(0));

		assertSameTextAs(item.arrivalTime(), kst("09:10"));
		assertSameTextAs(item.departureTime(), kst("10:40"));
		assertThat(item.arrivalTime().getOffset()).isEqualTo(SEOUL);
		assertThat(item.departureTime().getOffset()).isEqualTo(SEOUL);
	}

	@Test
	@DisplayName("AC-JR-T1 엔티티 값은 바뀌지 않는다(변환 계층만 정규화)")
	void doesNotMutateEntityTimes() {
		Journey journey = journeyWithMixedOffsets();
		OffsetDateTime originalDeparture = journey.getDepartureTime();
		OffsetDateTime originalArrival = journey.getItems().get(0).getArrivalTime();

		JourneyResponseDto.from(journey);

		assertThat(journey.getDepartureTime()).isSameAs(originalDeparture);
		assertThat(journey.getItems().get(0).getArrivalTime()).isSameAs(originalArrival);
		assertThat(journey.getDepartureTime().getOffset()).isEqualTo(ZoneOffset.UTC);
	}

	@ParameterizedTest(name = "[{index}] {0} → +09:00")
	@ValueSource(strings = {"2026-10-17T00:00:00Z", "2026-10-17T00:00:00+00:00", "2026-10-16T10:00:00-05:00",
			"2026-10-17T09:00:00+09:00", "2026-10-17T14:00:00+14:00", "2026-10-16T20:00:00-05:00"})
	@DisplayName("AC-JR-T1 ResponseTimes.toSeoul: 어떤 오프셋이든 같은 순간의 +09:00 을 돌려준다(날짜 경계 포함)")
	void toSeoulKeepsInstantAndUsesKstOffset(String value) {
		OffsetDateTime source = OffsetDateTime.parse(value);

		OffsetDateTime converted = ResponseTimes.toSeoul(source);

		assertThat(converted.getOffset()).isEqualTo(SEOUL);
		assertThat(converted.toInstant()).isEqualTo(source.toInstant());
	}

	@Test
	@DisplayName("AC-JR-T1 ResponseTimes.toSeoul(null) 은 null 이고 날짜가 바뀌는 경우도 올바르다")
	void toSeoulHandlesNullAndDateRollover() {
		assertThat(ResponseTimes.toSeoul(null)).isNull();
		assertSameTextAs(ResponseTimes.toSeoul(OffsetDateTime.parse("2026-10-16T20:00:00-05:00")),
				OffsetDateTime.of(2026, 10, 17, 10, 0, 0, 0, SEOUL));
	}
}
