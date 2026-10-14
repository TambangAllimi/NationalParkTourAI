package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Input;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.route;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.stays;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static com.npjourney.pipeline.engine.EngineFixtures.travelEstimates;
import static com.npjourney.pipeline.engine.EngineFixtures.travelsToNext;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.without;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import com.npjourney.pipeline.engine.JourneyEngine.FixedOrderScheduler;
import com.npjourney.pipeline.engine.JourneyEngine.FixedOrderScheduler.Request;
import com.npjourney.pipeline.engine.JourneyEngine.FixedOrderScheduler.Result;
import com.npjourney.pipeline.engine.JourneyEngine.FixedOrderScheduler.Visit;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * edit Handoff 6.13 E: JourneyEngine.FixedOrderScheduler(순서 보존 시각 배정). 같은 패키지의 EngineFixtures 를 쓴다.
 * 기준 시나리오: 입력 순서 [S1(체류 60), F1(체류 60), T1(체류 90)], 모든 구간 10분, 출발 09:00(+09:00), 마감 18:00.
 */
@DisplayName("FixedOrderScheduler (AC-ED-E1~E9, Spring 없음)")
class FixedOrderSchedulerTest {

	private final FixedOrderScheduler scheduler =
			new FixedOrderScheduler(new StayTimePolicy(StayTimeProperties.defaults()));

	private static List<Visit> visitsOf(PlaceCandidateDto... places) {
		return Arrays.stream(places).map(place -> new Visit(place, null)).toList();
	}

	private static Request requestFrom(OffsetDateTime anchorTime, boolean anchorIsVisit, int restMin,
			OffsetDateTime end, List<Visit> visits) {
		return new Request(O, anchorTime, anchorIsVisit, O, restMin, end, visits);
	}

	/** 출발지 앵커·휴식 0·마감 18:00 의 기준 요청. */
	private static Request baseRequest(List<Visit> visits) {
		return requestFrom(START, false, 0, at("18:00"), visits);
	}

	private static TravelTimeMatrix matrixFor(PlaceCandidateDto... places) {
		return uniformMatrix(Arrays.asList(places));
	}

	// ---- E1 ----

	@Test
	@DisplayName("AC-ED-E1 입력 순서와 카테고리·거리와 무관하게 slots 의 순서·seqNo(1..n)가 입력과 같다(같은 입력에 plan 은 다른 순서)")
	void keepsInputOrder() {
		List<PlaceCandidateDto> inputOrder = b0Candidates();
		TravelTimeMatrix matrix = b0Matrix();

		Result result = scheduler.schedule(baseRequest(visitsOf(s1(), f1(), t1())), matrix);

		assertThat(refIds(result.timeline())).containsExactly(21L, 11L, 1L);
		assertThat(result.timeline().slots()).extracting(TimelineSlotDto::seqNo).containsExactly(1, 2, 3);
		TimelineDto planned = EngineFixtures.engine().plan(b0Input(at("18:00")), matrix);
		assertThat(refIds(planned)).as("같은 입력에서 plan 은 카테고리 틀로 다른 순서를 만든다").containsExactly(1L, 11L, 21L);
		assertThat(inputOrder).extracting(PlaceCandidateDto::placeRefId).containsExactly(21L, 11L, 1L);
	}

	@Test
	@DisplayName("AC-ED-E1 입력에 없는 장소를 더하거나 빼지 않는다(2곳만 주면 2곳, 카테고리 중복도 그대로)")
	void doesNotAddOrDropVisits() {
		PlaceCandidateDto second = EngineFixtures.sightseeing(22L, 0.6);

		Result result = scheduler.schedule(baseRequest(visitsOf(s1(), second)), matrixFor(s1(), second));

		assertThat(refIds(result.timeline())).containsExactly(21L, 22L);
	}

	// ---- E2 ----

	@Test
	@DisplayName("AC-ED-E2 arrival(1)=앵커+이동, departure=arrival+stay, arrival(n+1)=departure(n)+이동, returnArrival=departure(last)+귀가 이동")
	void assignsTimesFromAnchor() {
		Result result = scheduler.schedule(baseRequest(visitsOf(s1(), f1(), t1())), matrixFor(s1(), f1(), t1()));

		TimelineDto timeline = result.timeline();
		assertThat(timeline.departure()).isEqualTo(START);
		assertThat(timeline.originTravelMin()).isEqualTo(10);
		assertThat(schedule(timeline)).containsExactly("21 09:10~10:10", "11 10:20~11:20", "1 11:30~13:00");
		assertThat(stays(timeline)).containsExactly(60, 60, 90);
		assertThat(travelsToNext(timeline)).containsExactly(10, 10, null);
		assertThat(timeline.returnTravelMin()).isEqualTo(10);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
		assertThat(result.overDeadline()).isFalse();
	}

	@Test
	@DisplayName("AC-ED-E2 estimated 는 행렬 값 그대로다(출발·방문 간·귀가 구간 모두, 마지막 슬롯은 false)")
	void keepsEstimatedFlagsFromMatrix() {
		List<PlaceCandidateDto> places = List.of(s1(), f1(), t1());
		TravelTimeMatrix matrix = uniformMatrix(O, places, 10, false)
				.with(O, s1().point(), route(10, true))
				.with(s1().point(), f1().point(), route(10, true))
				.with(t1().point(), O, route(10, true));

		TimelineDto timeline = scheduler.schedule(baseRequest(visitsOf(s1(), f1(), t1())), matrix).timeline();

		assertThat(timeline.originTravelEstimated()).isTrue();
		assertThat(travelEstimates(timeline)).containsExactly(true, false, false);
		assertThat(timeline.returnTravelEstimated()).isTrue();
	}

	@Test
	@DisplayName("AC-ED-E2 구간마다 다른 이동시간을 그대로 쓴다(출발 7, S1→F1 12, F1→T1 25, 귀가 33)")
	void usesPerLegMinutes() {
		TravelTimeMatrix matrix = EngineFixtures.withLeg(
				EngineFixtures.withLeg(
						EngineFixtures.withLeg(
								EngineFixtures.withLeg(matrixFor(s1(), f1(), t1()), O, s1().point(), 7),
								s1().point(), f1().point(), 12),
						f1().point(), t1().point(), 25),
				t1().point(), O, 33);

		TimelineDto timeline = scheduler.schedule(baseRequest(visitsOf(s1(), f1(), t1())), matrix).timeline();

		assertThat(schedule(timeline)).containsExactly("21 09:07~10:07", "11 10:19~11:19", "1 11:44~13:14");
		assertThat(timeline.returnArrival()).isEqualTo(at("13:47"));
	}

	// ---- E3 ----

	@Test
	@DisplayName("AC-ED-E3 restMin=15 이면 인접 방문 쌍 사이에만 들어가고 첫 방문 앞·귀가 앞에는 없다")
	void restGoesBetweenVisitsOnly() {
		Request request = requestFrom(START, false, 15, at("18:00"), visitsOf(s1(), f1(), t1()));

		TimelineDto timeline = scheduler.schedule(request, matrixFor(s1(), f1(), t1())).timeline();

		assertThat(schedule(timeline)).containsExactly("21 09:10~10:10", "11 10:35~11:35", "1 12:00~13:30");
		assertThat(timeline.returnArrival()).as("귀가 앞 휴식 없음").isEqualTo(at("13:40"));
		assertThat(stays(timeline)).as("휴식은 체류에 합산하지 않는다").containsExactly(60, 60, 90);
		assertThat(travelsToNext(timeline)).as("휴식은 이동에 합산하지 않는다").containsExactly(10, 10, null);
	}

	@Test
	@DisplayName("AC-ED-E3 anchorIsVisit=true 면 arrival(1) - anchorTime - 앵커→첫 이동 == restMin, false 면 0")
	void anchorVisitAddsRestBeforeFirstVisit() {
		TimelineDto afterVisit = scheduler.schedule(
				requestFrom(START, true, 20, at("18:00"), visitsOf(s1(), f1())), matrixFor(s1(), f1())).timeline();
		TimelineDto fromOrigin = scheduler.schedule(
				requestFrom(START, false, 20, at("18:00"), visitsOf(s1(), f1())), matrixFor(s1(), f1())).timeline();

		assertThat(afterVisit.slots().get(0).arrival()).isEqualTo(START.plusMinutes(10 + 20));
		assertThat(fromOrigin.slots().get(0).arrival()).isEqualTo(START.plusMinutes(10));
	}

	@Test
	@DisplayName("AC-ED-E3 restMin 이 0 이거나 음수면 휴식이 없다")
	void nonPositiveRestMeansNoRest() {
		TravelTimeMatrix matrix = matrixFor(s1(), f1(), t1());
		List<Visit> visits = visitsOf(s1(), f1(), t1());

		TimelineDto zero = scheduler.schedule(requestFrom(START, true, 0, at("18:00"), visits), matrix).timeline();
		TimelineDto negative = scheduler.schedule(requestFrom(START, true, -30, at("18:00"), visits), matrix)
				.timeline();

		assertThat(negative).isEqualTo(zero);
		assertThat(schedule(zero)).containsExactly("21 09:10~10:10", "11 10:20~11:20", "1 11:30~13:00");
	}

	// ---- E4 ----

	@Test
	@DisplayName("AC-ED-E4 Visit.stayMin 이 유효하면 그 값(0 포함), null·음수면 StayTimePolicy 값이다")
	void usesExplicitStayOrPolicy() {
		List<Visit> visits = List.of(new Visit(s1(), 0), new Visit(f1(), 25), new Visit(t1(), null));
		TimelineDto timeline = scheduler.schedule(baseRequest(visits), matrixFor(s1(), f1(), t1())).timeline();
		List<Visit> negative = List.of(new Visit(s1(), -5), new Visit(f1(), -1), new Visit(t1(), -10));
		TimelineDto fallback = scheduler.schedule(baseRequest(negative), matrixFor(s1(), f1(), t1())).timeline();

		assertThat(stays(timeline)).as("0 은 유효하고 null 은 정책(T1 durationMin 90)").containsExactly(0, 25, 90);
		assertThat(timeline.slots().get(0).departure()).isEqualTo(timeline.slots().get(0).arrival());
		assertThat(stays(fallback)).as("음수는 정책 값").containsExactly(60, 60, 90);
	}

	// ---- E5 ----

	@Test
	@DisplayName("AC-ED-E5 returnArrival == endTime 이면 false, 1분 늦으면 true, 1분 이르면 false")
	void deadlineBoundary() {
		TravelTimeMatrix matrix = matrixFor(s1(), f1(), t1());
		List<Visit> visits = visitsOf(s1(), f1(), t1());

		Result exact = scheduler.schedule(requestFrom(START, false, 0, at("13:10"), visits), matrix);
		Result late = scheduler.schedule(requestFrom(START, false, 0, at("13:09"), visits), matrix);
		Result early = scheduler.schedule(requestFrom(START, false, 0, at("13:11"), visits), matrix);

		assertThat(exact.timeline().returnArrival()).isEqualTo(at("13:10"));
		assertThat(exact.overDeadline()).isFalse();
		assertThat(late.overDeadline()).isTrue();
		assertThat(early.overDeadline()).isFalse();
	}

	@Test
	@DisplayName("AC-ED-E5 마감을 넘겨도 슬롯을 제거·교체·축소하지 않는다(타임라인은 마감과 무관)")
	void overDeadlineKeepsEverySlot() {
		TravelTimeMatrix matrix = matrixFor(s1(), f1(), t1());
		List<Visit> visits = visitsOf(s1(), f1(), t1());

		Result tight = scheduler.schedule(requestFrom(START, false, 0, at("10:00"), visits), matrix);
		Result loose = scheduler.schedule(requestFrom(START, false, 0, at("23:59"), visits), matrix);

		assertThat(tight.overDeadline()).isTrue();
		assertThat(tight.timeline()).isEqualTo(loose.timeline());
		assertThat(stays(tight.timeline())).containsExactly(60, 60, 90);
	}

	// ---- E6 ----

	@Test
	@DisplayName("AC-ED-E6 visits=[] 이면 slots=[], originTravelMin=null, returnTravelMin=앵커→귀가지, returnArrival=앵커+이동(휴식 없음)")
	void emptyVisitsReturnsDirectLegHome() {
		GeoPointDto anchor = s1().point();
		TravelTimeMatrix matrix = new TravelTimeMatrix(Map.of(new Leg(anchor, O), route(25, true)));
		Request request = new Request(anchor, at("12:30"), true, O, 30, at("18:00"), List.of());

		Result result = scheduler.schedule(request, matrix);

		TimelineDto timeline = result.timeline();
		assertThat(timeline.slots()).isEmpty();
		assertThat(timeline.departure()).isEqualTo(at("12:30"));
		assertThat(timeline.originTravelMin()).isNull();
		assertThat(timeline.returnTravelMin()).isEqualTo(25);
		assertThat(timeline.returnTravelEstimated()).isTrue();
		assertThat(timeline.returnArrival()).isEqualTo(at("12:55"));
		assertThat(result.overDeadline()).isFalse();
	}

	@Test
	@DisplayName("AC-ED-E6 visits=[] 도 마감 판정을 한다(같으면 false, 1분 늦으면 true)")
	void emptyVisitsAlsoJudgesDeadline() {
		GeoPointDto anchor = s1().point();
		TravelTimeMatrix matrix = new TravelTimeMatrix(Map.of(new Leg(anchor, O), route(25, false)));

		Result exact = scheduler.schedule(new Request(anchor, at("12:30"), false, O, 0, at("12:55"), List.of()), matrix);
		Result late = scheduler.schedule(new Request(anchor, at("12:30"), false, O, 0, at("12:54"), List.of()), matrix);

		assertThat(exact.overDeadline()).isFalse();
		assertThat(late.overDeadline()).isTrue();
	}

	// ---- E7 ----

	@Test
	@DisplayName("AC-ED-E7 필요한 구간이 행렬에 없으면 IllegalStateException 이고 메시지에 좌표가 없다")
	void missingLegThrowsWithoutCoordinates() {
		TravelTimeMatrix full = matrixFor(s1(), f1(), t1());
		List<Visit> visits = visitsOf(s1(), f1(), t1());
		List<TravelTimeMatrix> incomplete = List.of(
				without(full, O, s1().point()),
				without(full, s1().point(), f1().point()),
				without(full, f1().point(), t1().point()),
				without(full, t1().point(), O));

		for (TravelTimeMatrix matrix : incomplete) {
			assertThatThrownBy(() -> scheduler.schedule(baseRequest(visits), matrix))
					.isInstanceOf(IllegalStateException.class)
					.satisfies(error -> assertThat(error.getMessage()).isNotBlank()
							.doesNotContain("35.").doesNotContain("127."));
		}
	}

	@Test
	@DisplayName("AC-ED-E7 visits=[] 에서 앵커→귀가지 구간이 없어도 IllegalStateException 이다")
	void missingLegForEmptyVisitsThrows() {
		Request request = new Request(s1().point(), at("12:30"), false, O, 0, at("18:00"), List.of());

		assertThatThrownBy(() -> scheduler.schedule(request, TravelTimeMatrix.empty()))
				.isInstanceOf(IllegalStateException.class)
				.satisfies(error -> assertThat(error.getMessage()).doesNotContain("35.").doesNotContain("127."));
	}

	// ---- E8 ----

	@Test
	@DisplayName("AC-ED-E8 같은 입력을 두 번 계산해도 결과가 equals 이다(새로 만든 같은 값 포함)")
	void isDeterministic() {
		Request first = requestFrom(START, true, 15, at("18:00"), visitsOf(s1(), f1(), t1()));
		Request second = requestFrom(START, true, 15, at("18:00"), visitsOf(s1(), f1(), t1()));

		Result a = scheduler.schedule(first, matrixFor(s1(), f1(), t1()));
		Result b = scheduler.schedule(first, matrixFor(s1(), f1(), t1()));
		Result c = scheduler.schedule(second, matrixFor(s1(), f1(), t1()));

		assertThat(b).isEqualTo(a);
		assertThat(c).isEqualTo(a);
	}

	@Test
	@DisplayName("AC-ED-E8 모든 출력 시각이 anchorTime 의 오프셋을 유지한다(UTC 앵커 → 전부 Z)")
	void keepsAnchorOffset() {
		OffsetDateTime utcAnchor = OffsetDateTime.parse("2026-10-10T00:00:00Z");
		Request request = new Request(O, utcAnchor, false, O, 10, utcAnchor.plusHours(9), visitsOf(s1(), f1(), t1()));

		TimelineDto timeline = scheduler.schedule(request, matrixFor(s1(), f1(), t1())).timeline();

		assertThat(timeline.departure().getOffset()).isEqualTo(utcAnchor.getOffset());
		assertThat(timeline.returnArrival().getOffset()).isEqualTo(utcAnchor.getOffset());
		for (TimelineSlotDto slot : timeline.slots()) {
			assertThat(slot.arrival().getOffset()).isEqualTo(utcAnchor.getOffset());
			assertThat(slot.departure().getOffset()).isEqualTo(utcAnchor.getOffset());
		}
		assertThat(timeline.slots().get(0).arrival()).isEqualTo(utcAnchor.plusMinutes(10));
	}

	// ---- E9 ----

	@Test
	@DisplayName("AC-ED-E9 JourneyEngine 의 public 생성자는 2개, public 메서드는 plan 하나뿐이다(중첩 클래스만 추가됐다)")
	void engineKeepsPublicSurface() {
		assertThat(JourneyEngine.class.getConstructors()).hasSize(2);
		assertThat(Arrays.stream(JourneyEngine.class.getDeclaredMethods())
				.filter(method -> Modifier.isPublic(method.getModifiers()))
				.map(method -> method.getName()).toList()).containsExactly("plan");
	}

	@Test
	@DisplayName("AC-ED-E9 pipeline/engine 소스는 16개 그대로이고 JourneyEngine.java 에 금지 문자열·spring import 가 없다")
	void engineSourceStaysWithinRules() throws IOException {
		Path engineDir = Path.of("src/main/java/com/npjourney/pipeline/engine");

		try (Stream<Path> files = Files.list(engineDir)) {
			assertThat(files.filter(path -> path.toString().endsWith(".java")).count()).isEqualTo(16);
		}
		String source = Files.readString(engineDir.resolve("JourneyEngine.java"));
		assertThat(source).doesNotContain("HashMap", "HashSet", "groupingBy", "parallelStream", "Random", "now(",
				"ZoneId", "Clock", "org.springframework");
	}
}
