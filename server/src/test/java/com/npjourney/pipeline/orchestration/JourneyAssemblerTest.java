package com.npjourney.pipeline.orchestration;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.DATE;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JEONJU;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.ORIGIN_NAME;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.fingerprint;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.kst;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.plan;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.session;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.slots;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.timeline;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.timelineWith;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.tripwire;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.window;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.session.entity.SessionCondition;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("JourneyAssembler (Spring 없음, 순수 계산)")
class JourneyAssemblerTest {

	private final JourneyAssembler assembler = new JourneyAssembler();

	/** 세션은 NAEJANGSAN/DAY_TRIP, plan 의 transport 는 세션(자차)과 다른 PUBLIC_TRANSPORT. */
	private Journey assemble() {
		return assembler.assemble(session().build(), window(), plan(TransportType.PUBLIC_TRANSPORT), timeline());
	}

	@Test
	@DisplayName("AC-J1 헤더: region/title/status/durationType/startDate/originName/origin/departure/이동 분/memo/reasonStatus, 소유자는 비어 있다")
	void assemblesHeader() {
		Journey journey = assemble();

		assertThat(journey.getRegion()).isEqualTo(ParkName.NAEJANGSAN);
		assertThat(journey.getTitle()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
		assertThat(journey.getDurationType()).isEqualTo(DurationType.DAY_TRIP);
		assertThat(journey.getStartDate()).isEqualTo(DATE);
		assertThat(journey.getOriginName()).isEqualTo(ORIGIN_NAME);
		assertThat(journey.getOrigin()).isEqualTo(new GeoPoint(JEONJU.lat(), JEONJU.lng()));
		assertThat(journey.getDepartureTime()).isEqualTo(kst("08:00"));
		assertThat(journey.getOriginTravelMin()).isEqualTo(70);
		assertThat(journey.isOriginTravelEstimated()).isFalse();
		assertThat(journey.getReturnTravelMin()).isEqualTo(60);
		assertThat(journey.isReturnTravelEstimated()).isTrue();
		assertThat(journey.getMemo()).isNull();
	}

	@Test
	@DisplayName("AC-J1 transport 는 세션 값(자차)이 아니라 PlanInput 의 실제 사용 값(PUBLIC_TRANSPORT)")
	void usesPlanInputTransport() {
		assertThat(assemble().getTransport()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
	}

	@Test
	@DisplayName("AC-J1 reasonStatus=PENDING(엔티티 기본값 DONE 을 덮어쓴다), user·session 은 null")
	void marksReasonPendingAndLeavesOwnerEmpty() {
		Journey journey = assemble();

		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(journey.getUser()).isNull();
		assertThat(journey.getSession()).isNull();
	}

	@Test
	@DisplayName("AC-J2 항목 3개: seqNo·placeRef·이름·좌표·카테고리·출처·시각·durationMin=stayMin·이동 정보")
	void assemblesItems() {
		List<JourneyItem> items = assemble().getItems();

		assertThat(items).hasSize(3);
		assertThat(items).extracting(JourneyItem::getSeqNo).containsExactly(1, 2, 3);
		assertThat(items).extracting(item -> item.getPlaceRef().getPlaceType())
				.containsExactly(PlaceType.PARK_COURSE, PlaceType.LOCAL_POI, PlaceType.LOCAL_POI);
		assertThat(items).extracting(item -> item.getPlaceRef().getPlaceRefId())
				.containsExactly(900001L, 900002L, 900003L);
		assertThat(items).extracting(JourneyItem::getPlaceName)
				.containsExactly("내장산 단풍길 탐방로(샘플)", "정읍 한식당(샘플)", "내장호 전망대(샘플)");
		assertThat(items).extracting(JourneyItem::getCategory)
				.containsExactly(PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING);
		assertThat(items).extracting(JourneyItem::getPoint).containsExactly(new GeoPoint(35.489, 126.889),
				new GeoPoint(35.5, 126.88), new GeoPoint(35.485, 126.895));
		assertThat(items).extracting(JourneyItem::getArrivalTime)
				.containsExactly(kst("09:10"), kst("10:45"), kst("12:10"));
		assertThat(items).extracting(JourneyItem::getDepartureTime)
				.containsExactly(kst("10:40"), kst("11:45"), kst("12:50"));
		assertThat(items).extracting(JourneyItem::getDurationMin).containsExactly(90, 60, 40);
		assertThat(items).extracting(JourneyItem::getTravelTimeToNextMin).containsExactly(5, 25, null);
		assertThat(items).extracting(JourneyItem::isTravelEstimated).containsExactly(true, false, false);
		assertThat(items).extracting(JourneyItem::isCompleted).containsOnly(false);
		assertThat(items).extracting(JourneyItem::getRecommendReason).containsOnlyNulls();
		assertThat(items).extracting(JourneyItem::getAddedVia).containsOnly(AddedVia.INITIAL);
	}

	@Test
	@DisplayName("AC-J2 sourceInfo: 세 번째 항목은 source·url 이 모두 null 이어도 생성된다")
	void assemblesSourceInfo() {
		List<JourneyItem> items = assemble().getItems();

		assertThat(items.get(0).getSourceInfo().getSource()).isEqualTo(DataSource.PLAN_A_OFFICIAL);
		assertThat(items.get(0).getSourceInfo().getSourceUrl()).isEqualTo("https://www.knps.or.kr");
		assertThat(items.get(1).getSourceInfo().getSource()).isEqualTo(DataSource.PLAN_B_TEAM);
		assertThat(items.get(1).getSourceInfo().getSourceUrl()).isNull();
		assertThat(items.get(2).getSourceInfo()).isNotNull();
		assertThat(items.get(2).getSourceInfo().getSource()).isNull();
		assertThat(items.get(2).getSourceInfo().getSourceUrl()).isNull();
	}

	@Test
	@DisplayName("AC-J2 각 item.getJourney() 는 헤더와 같은 인스턴스(양방향 연결)")
	void linksItemsToHeader() {
		Journey journey = assemble();

		assertThat(journey.getItems()).allSatisfy(item -> assertThat(item.getJourney()).isSameAs(journey));
	}

	@ParameterizedTest(name = "[{index}] {0}, {1} → {2}")
	@CsvSource(value = {"NAEJANGSAN, DAY_TRIP, 내장산 국립공원 당일여행", "DEOGYUSAN, ONE_NIGHT, 덕유산 국립공원 1박2일 여행",
			"NAEJANGSAN, NIL, 내장산 국립공원 당일여행", "DEOGYUSAN, DAY_TRIP, 덕유산 국립공원 당일여행",
			"NAEJANGSAN, ONE_NIGHT, 내장산 국립공원 1박2일 여행"}, nullValues = "NIL")
	@DisplayName("AC-J3 제목 규칙: ONE_NIGHT 이면 1박2일 여행, 그 외(DAY_TRIP·null)는 당일여행")
	void buildsTitle(ParkName region, DurationType durationType, String expected) {
		assertThat(JourneyAssembler.titleOf(region, durationType)).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-J3 assemble 의 제목도 titleOf 규칙을 따른다(durationType null → 당일여행, 헤더 durationType 은 null)")
	void assembleAppliesTitleRuleForNullDuration() {
		SessionCondition noDuration = session().durationType(null).build();

		Journey journey = assembler.assemble(noDuration, window(), plan(TransportType.PRIVATE_CAR), timeline());

		assertThat(journey.getTitle()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(journey.getDurationType()).isNull();
	}

	@Test
	@DisplayName("AC-J4 slots 가 비면 IllegalStateException(빈 타임라인은 호출 전에 걸러진다)")
	void rejectsEmptySlots() {
		SessionCondition session = session().build();
		TimelineDto empty = timelineWith(List.of());

		assertThatThrownBy(() -> assembler.assemble(session, window(), plan(TransportType.PRIVATE_CAR), empty))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("AC-J4 region 이 null 인 세션은 NullPointerException (후보가 있는데 region 이 없는 것은 계약 위반)")
	void rejectsNullRegion() {
		SessionCondition noRegion = session().region(null).build();

		assertThatThrownBy(() -> assembler.assemble(noRegion, window(), plan(TransportType.PRIVATE_CAR), timeline()))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-J5 순수성: 생성자 인자 0개, 인스턴스 필드(주입) 없음")
	void hasNoInjectedDependencies() {
		for (Constructor<?> constructor : JourneyAssembler.class.getDeclaredConstructors()) {
			assertThat(constructor.getParameterCount()).isZero();
		}
		for (Field field : JourneyAssembler.class.getDeclaredFields()) {
			assertThat(Modifier.isStatic(field.getModifiers())).as(field.getName()).isTrue();
		}
	}

	@Test
	@DisplayName("AC-J5 입력 timeline·plan·window·세션을 변경하지 않는다")
	void doesNotMutateInputs() {
		SessionCondition session = session().build();
		TimelineDto timeline = timeline();
		AssembledPlanInput plan = plan(TransportType.PUBLIC_TRANSPORT);
		ScheduleWindow window = window();
		List<TimelineSlotDto> slotsBefore = List.copyOf(timeline.slots());

		assembler.assemble(session, window, plan, timeline);

		assertThat(timeline).isEqualTo(timeline());
		assertThat(timeline.slots()).isEqualTo(slotsBefore).isEqualTo(slots());
		assertThat(plan).isEqualTo(plan(TransportType.PUBLIC_TRANSPORT));
		assertThat(window).isEqualTo(window());
		assertThat(session.getRegion()).isEqualTo(ParkName.NAEJANGSAN);
		assertThat(session.getTransport()).isEqualTo(TransportType.PRIVATE_CAR);
	}

	@Test
	@DisplayName("AC-J6·E11 tripwire 세션(getUser/getTheme 접근 시 실패)으로 조립이 통과한다")
	void doesNotTouchLazyAssociations() {
		SessionCondition guarded = tripwire(session().build());

		assertThatCode(() -> assembler.assemble(guarded, window(), plan(TransportType.PRIVATE_CAR), timeline()))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-J7 returnTravelMin·originTravelMin 이 null 이어도 그대로 옮긴다")
	void passesNullTravelMinutesThrough() {
		TimelineDto nulls = new TimelineDto(kst("08:00"), null, false, slots(), null, false, kst("13:50"));

		Journey journey = assembler.assemble(session().build(), window(), plan(TransportType.PRIVATE_CAR), nulls);

		assertThat(journey.getOriginTravelMin()).isNull();
		assertThat(journey.getReturnTravelMin()).isNull();
		assertThat(journey.isOriginTravelEstimated()).isFalse();
		assertThat(journey.isReturnTravelEstimated()).isFalse();
	}

	@Test
	@DisplayName("AC-R3 같은 입력으로 두 번 조립하면 헤더·항목 필드가 모두 같다(엔티티는 equals 없음 → 필드 비교)")
	void assemblingTwiceGivesSameFields() {
		Journey first = assemble();
		Journey second = assemble();

		assertThat(second).isNotSameAs(first);
		assertThat(fingerprint(second)).isEqualTo(fingerprint(first));
	}
}
