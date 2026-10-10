package com.npjourney.pipeline.orchestration;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.DATE;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JEONJU;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.ORIGIN_NAME;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.emptySession;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.fakeCandidates;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.kst;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.session;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.tripwire;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.window;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.GeocodeResultDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.port.GeocodeClient;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
import com.npjourney.user.repository.UserProfileRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("PlanInputAssembler (Spring 없음: Clock.fixed, Mockito GeocodeClient·UserProfileRepository)")
class PlanInputAssemblerTest {

	private static final Clock CLOCK = OrchestrationFixtures.clockAt("2026-10-09T03:00:00Z");
	private static final GeoPointDto NAEJANGSAN_ANCHOR = new GeoPointDto(35.4880, 126.8860);
	private static final GeoPointDto DEOGYUSAN_ANCHOR = new GeoPointDto(35.8640, 127.7420);

	private GeocodeClient geocode;
	private UserProfileRepository profiles;
	private PlanInputAssembler assembler;

	@BeforeEach
	void setUp() {
		geocode = mock(GeocodeClient.class);
		profiles = mock(UserProfileRepository.class);
		given(geocode.geocode(anyString())).willReturn(Optional.empty());
		given(profiles.findById(any())).willReturn(Optional.empty());
		assembler = new PlanInputAssembler(CLOCK, geocode, profiles);
	}

	private PlanInputDto assembleInput(SessionCondition session) {
		return assembleResult(session).input();
	}

	private AssembledPlanInput assembleResult(SessionCondition session) {
		ScheduleWindow window = assembler.resolveWindow(session);
		return assembler.assemble(session, USER_ID, window, fakeCandidates(ParkName.NAEJANGSAN));
	}

	@Nested
	@DisplayName("일정 창 resolveWindow (AC-E1~E5)")
	class ResolveWindow {

		@Test
		@DisplayName("AC-E1 정상: date 2026-10-17, 08:00~18:00 → ScheduleWindow(+09:00)")
		void resolvesWindowFromSession() {
			ScheduleWindow result = assembler.resolveWindow(session().build());

			assertThat(result).isEqualTo(new ScheduleWindow(DATE, kst("08:00"), kst("18:00")));
			assertThat(result.startTime().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
			assertThat(result.endTime().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
		}

		@ParameterizedTest(name = "[{index}] clock={0} → date={1}")
		@CsvSource({"2026-10-09T14:59:59Z, 2026-10-09", "2026-10-09T15:00:00Z, 2026-10-10",
				"2026-10-09T00:00:00Z, 2026-10-09"})
		@DisplayName("AC-E2 date·시간이 모두 null 이면 서울 기준 오늘, 09:00~18:00 (UTC 날짜가 아니다)")
		void defaultsToTodayInSeoulAndDefaultTimes(String instant, String expectedDate) {
			PlanInputAssembler atClock = new PlanInputAssembler(OrchestrationFixtures.clockAt(instant), geocode,
					profiles);

			ScheduleWindow result = atClock.resolveWindow(emptySession().build());

			LocalDate expected = LocalDate.parse(expectedDate);
			assertThat(result.date()).isEqualTo(expected);
			assertThat(result.startTime()).isEqualTo(expected.atTime(9, 0).atOffset(ZoneOffset.ofHours(9)));
			assertThat(result.endTime()).isEqualTo(expected.atTime(18, 0).atOffset(ZoneOffset.ofHours(9)));
		}

		@ParameterizedTest(name = "[{index}] start={0}, end={1} → 400")
		@CsvSource(value = {"18:00, 08:00", "09:00, 09:00", "19:00, NIL", "NIL, 08:30", "10:00, 09:59"},
				nullValues = "NIL")
		@DisplayName("AC-E3 end <= start (한쪽만 있어도 기본값과 비교) → BusinessException(INVALID_REQUEST, INVALID_WINDOW_MESSAGE)")
		void rejectsReversedOrEqualWindow(String start, String end) {
			SessionCondition session = session().times(parse(start), parse(end)).build();

			assertThatThrownBy(() -> assembler.resolveWindow(session))
					.isExactlyInstanceOf(BusinessException.class)
					.isInstanceOfSatisfying(BusinessException.class, e -> {
						assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
						assertThat(e.getMessage()).isEqualTo(PlanInputAssembler.INVALID_WINDOW_MESSAGE);
					});
		}

		@ParameterizedTest(name = "[{index}] start={0}, end={1} → 통과")
		@CsvSource(value = {"09:00, 09:01", "10:00, NIL", "NIL, 18:00", "NIL, NIL", "NIL, 09:01"}, nullValues = "NIL")
		@DisplayName("AC-E3·C5·C6 경계: end = start + 1분, 시작만/끝만 값이 있고 기본값보다 앞서면 통과")
		void acceptsValidWindow(String start, String end) {
			SessionCondition session = session().times(parse(start), parse(end)).build();

			assertThatCode(() -> assembler.resolveWindow(session)).doesNotThrowAnyException();
		}

		@Test
		@DisplayName("AC-E3 시간 검증은 IllegalArgumentException 이 아니다(500 이 되므로)")
		void reversedWindowIsNotIllegalArgument() {
			SessionCondition session = session().times(LocalTime.of(18, 0), LocalTime.of(8, 0)).build();

			assertThatThrownBy(() -> assembler.resolveWindow(session))
					.isInstanceOf(BusinessException.class)
					.isNotInstanceOf(IllegalArgumentException.class);
		}

		@Test
		@DisplayName("AC-E4 ONE_NIGHT 도 같은 날짜의 startTime/endTime (1박2일을 하루로 처리)")
		void oneNightUsesSameDay() {
			ScheduleWindow result = assembler.resolveWindow(session().durationType(DurationType.ONE_NIGHT).build());

			assertThat(result.date()).isEqualTo(DATE);
			assertThat(result.startTime().toLocalDate()).isEqualTo(DATE);
			assertThat(result.endTime().toLocalDate()).isEqualTo(DATE);
		}

		@Test
		@DisplayName("AC-E5 과거 날짜(2000-01-01)도 허용한다")
		void allowsPastDate() {
			SessionCondition session = session().date(LocalDate.of(2000, 1, 1)).build();

			ScheduleWindow result = assembler.resolveWindow(session);

			assertThat(result.date()).isEqualTo(LocalDate.of(2000, 1, 1));
		}

		@Test
		@DisplayName("AC-E11 tripwire 세션(getUser/getTheme 접근 시 실패)으로 resolveWindow 가 통과한다")
		void resolveWindowDoesNotTouchLazyAssociations() {
			SessionCondition guarded = tripwire(session().build());

			assertThatCode(() -> assembler.resolveWindow(guarded)).doesNotThrowAnyException();
		}

		private LocalTime parse(String hhmm) {
			return hhmm == null ? null : LocalTime.parse(hhmm);
		}
	}

	@Nested
	@DisplayName("기본값 · 필드 조립 assemble (AC-E6~E9, E11, R3)")
	class Assemble {

		@Test
		@DisplayName("AC-E6 transport/maxWalkLevel 이 null 이면 PRIVATE_CAR/NORMAL")
		void appliesDefaultsWhenNull() {
			PlanInputDto input = assembleInput(session().transport(null).walkLevel(null).build());

			assertThat(input.transport()).isEqualTo(TransportType.PRIVATE_CAR);
			assertThat(input.walkLevel()).isEqualTo(WalkLevel.NORMAL);
		}

		@Test
		@DisplayName("AC-E6 값이 있으면 그대로(PUBLIC_TRANSPORT, HARD)")
		void keepsGivenValues() {
			PlanInputDto input = assembleInput(
					session().transport(TransportType.PUBLIC_TRANSPORT).walkLevel(WalkLevel.HARD).build());

			assertThat(input.transport()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
			assertThat(input.walkLevel()).isEqualTo(WalkLevel.HARD);
		}

		@Test
		@DisplayName("AC-E7 필드 조립: candidates 순서·원소 그대로, 창, returnPoint==origin, lockedItems 빈 목록")
		void assemblesFields() {
			SessionCondition session = session().walkLevel(WalkLevel.HARD).companion("아이와 함께").build();
			ScheduleWindow window = assembler.resolveWindow(session);
			List<PlaceCandidateDto> candidates = fakeCandidates(ParkName.NAEJANGSAN);

			PlanInputDto input = assembler.assemble(session, USER_ID, window, candidates).input();

			assertThat(input.candidates()).containsExactlyElementsOf(candidates);
			assertThat(input.startTime()).isEqualTo(window.startTime());
			assertThat(input.endTime()).isEqualTo(window.endTime());
			assertThat(input.origin()).isEqualTo(JEONJU);
			assertThat(input.returnPoint()).isEqualTo(input.origin());
			assertThat(input.lockedItems()).isEmpty();
		}

		@Test
		@DisplayName("AC-E7 walkLevel=세션 maxWalkLevel(HARD), companion=세션 값 그대로(\"아이와 함께\")")
		void passesWalkLevelAndCompanionThrough() {
			PlanInputDto input = assembleInput(session().walkLevel(WalkLevel.HARD).companion("아이와 함께").build());

			assertThat(input.walkLevel()).isEqualTo(WalkLevel.HARD);
			assertThat(input.companion()).isEqualTo("아이와 함께");
		}

		@Test
		@DisplayName("AC-E7 companion null 도 그대로 null")
		void passesNullCompanionThrough() {
			assertThat(assembleInput(session().companion(null).build()).companion()).isNull();
		}

		@Test
		@DisplayName("AC-E7·R3 같은 입력으로 두 번 호출하면 결과가 equals")
		void sameInputGivesEqualResult() {
			SessionCondition session = session().build();
			ScheduleWindow window = assembler.resolveWindow(session);
			List<PlaceCandidateDto> candidates = fakeCandidates(ParkName.NAEJANGSAN);

			AssembledPlanInput first = assembler.assemble(session, USER_ID, window, candidates);
			AssembledPlanInput second = assembler.assemble(session, USER_ID, window, candidates);

			assertThat(second).isEqualTo(first);
		}

		@Test
		@DisplayName("AC-R3 assemble 는 입력 후보 목록과 창을 바꾸지 않는다")
		void doesNotMutateInputs() {
			SessionCondition session = session().build();
			ScheduleWindow window = assembler.resolveWindow(session);
			List<PlaceCandidateDto> candidates = fakeCandidates(ParkName.NAEJANGSAN);
			List<PlaceCandidateDto> candidatesBefore = List.copyOf(candidates);
			ScheduleWindow windowBefore = new ScheduleWindow(window.date(), window.startTime(), window.endTime());

			assembler.assemble(session, USER_ID, window, candidates);

			assertThat(candidates).isEqualTo(candidatesBefore);
			assertThat(window).isEqualTo(windowBefore);
		}

		@Test
		@DisplayName("AC-E8 restMinOf: null→null, BASIC→15, OFTEN→30")
		void mapsRestMin() {
			assertThat(PlanInputAssembler.restMinOf(null)).isNull();
			assertThat(PlanInputAssembler.restMinOf(RestLevel.BASIC)).isEqualTo(15);
			assertThat(PlanInputAssembler.restMinOf(RestLevel.OFTEN)).isEqualTo(30);
		}

		@ParameterizedTest(name = "[{index}] restLevel={0} → restMin={1}")
		@CsvSource(value = {"BASIC, 15", "OFTEN, 30", "NIL, NIL"}, nullValues = "NIL")
		@DisplayName("AC-E8 세션 restLevel(리플렉션 주입) 이 assemble 결과의 restMin 으로 간다")
		void assemblePassesRestMin(String level, Integer expected) {
			RestLevel restLevel = level == null ? null : RestLevel.valueOf(level);

			PlanInputDto input = assembleInput(session().restLevel(restLevel).build());

			assertThat(input.restMin()).isEqualTo(expected);
		}

		@Test
		@DisplayName("AC-E9 프로필이 ACTIVE 면 staminaLevel=ACTIVE, findById 는 userId 로 정확히 1회")
		void readsStaminaFromProfile() {
			UserProfile profile = UserProfile.create(AppUser.createGuest(USER_ID));
			profile.update(StaminaLevel.ACTIVE, null, null, null, null);
			given(profiles.findById(USER_ID)).willReturn(Optional.of(profile));

			PlanInputDto input = assembleInput(session().build());

			assertThat(input.staminaLevel()).isEqualTo(StaminaLevel.ACTIVE);
			verify(profiles, times(1)).findById(USER_ID);
		}

		@Test
		@DisplayName("AC-E9 프로필이 없으면(Optional.empty) staminaLevel=null")
		void staminaIsNullWithoutProfile() {
			given(profiles.findById(USER_ID)).willReturn(Optional.empty());

			assertThat(assembleInput(session().build()).staminaLevel()).isNull();
			verify(profiles, times(1)).findById(USER_ID);
		}

		@Test
		@DisplayName("AC-E9 프로필은 있으나 staminaLevel 값이 없으면 null")
		void staminaIsNullWhenProfileHasNoValue() {
			UserProfile profile = UserProfile.create(AppUser.createGuest(USER_ID));
			given(profiles.findById(USER_ID)).willReturn(Optional.of(profile));

			assertThat(assembleInput(session().build()).staminaLevel()).isNull();
		}

		@Test
		@DisplayName("AC-E11 tripwire 세션으로 assemble 이 통과한다(getUser/getTheme 미접근)")
		void assembleDoesNotTouchLazyAssociations() {
			SessionCondition guarded = tripwire(session().build());

			assertThatCode(() -> assembleResult(guarded)).doesNotThrowAnyException();
		}
	}

	@Nested
	@DisplayName("출발지 체인 (AC-D1~D6, D9, E10)")
	class OriginChain {

		@Test
		@DisplayName("AC-D1·E10 좌표+문자열 있음 → Geocode 호출 0회, origin=세션 좌표, originName=문자열")
		void usesSessionCoordinates() {
			AssembledPlanInput result = assembleResult(session().build());

			assertThat(result.input().origin()).isEqualTo(JEONJU);
			assertThat(result.originName()).isEqualTo(ORIGIN_NAME);
			verify(geocode, never()).geocode(any());
		}

		@Test
		@DisplayName("AC-D2·E10 좌표 없음+문자열 → geocode 1회(인자=문자열), empty 면 내장산 대표 좌표, 이름=문자열")
		void geocodeEmptyFallsBackToRegionAnchor() {
			AssembledPlanInput result = assembleResult(session().departure(null, null).build());

			assertThat(result.input().origin()).isEqualTo(NAEJANGSAN_ANCHOR);
			assertThat(result.originName()).isEqualTo(ORIGIN_NAME);
			verify(geocode, times(1)).geocode(ORIGIN_NAME);
		}

		@Test
		@DisplayName("AC-D2 DEOGYUSAN 세션이면 덕유산 대표 좌표")
		void geocodeEmptyFallsBackToDeogyusanAnchor() {
			SessionCondition session = session().region(ParkName.DEOGYUSAN).departure(null, null).build();

			AssembledPlanInput result = assembleResult(session);

			assertThat(result.input().origin()).isEqualTo(DEOGYUSAN_ANCHOR);
			assertThat(result.originName()).isEqualTo(ORIGIN_NAME);
		}

		@Test
		@DisplayName("AC-D2 geocode 인자는 strip 한 문자열이다")
		void geocodeReceivesStrippedText() {
			assembleResult(session().departure(null, null).departurePoint("  " + ORIGIN_NAME + "  ").build());

			verify(geocode, times(1)).geocode(ORIGIN_NAME);
		}

		@ParameterizedTest(name = "[{index}] departurePoint=\"{0}\"")
		@ValueSource(strings = {"", "   "})
		@DisplayName("AC-D3·E10 좌표도 문자열도 없음(null/공백) → Geocode 0회, 대표 좌표·대표 이름")
		void noCoordinatesNoTextUsesAnchorAndName(String blank) {
			SessionCondition session = session().departure(null, null).departurePoint(blank).build();

			AssembledPlanInput result = assembleResult(session);

			assertThat(result.input().origin()).isEqualTo(NAEJANGSAN_ANCHOR);
			assertThat(result.originName()).isEqualTo("내장산 국립공원");
			verify(geocode, never()).geocode(any());
		}

		@Test
		@DisplayName("AC-D3 문자열 null → 대표 좌표, DEOGYUSAN 이면 덕유산 국립공원")
		void nullTextUsesAnchorNameForDeogyusan() {
			SessionCondition session = session().region(ParkName.DEOGYUSAN).departure(null, null)
					.departurePoint(null).build();

			AssembledPlanInput result = assembleResult(session);

			assertThat(result.input().origin()).isEqualTo(DEOGYUSAN_ANCHOR);
			assertThat(result.originName()).isEqualTo("덕유산 국립공원");
			verify(geocode, never()).geocode(any());
		}

		@Test
		@DisplayName("AC-D4 Geocode 값 사용: origin=(35.6,126.9), originName=입력 문자열(matchedAddress 아님)")
		void usesGeocodeResult() {
			given(geocode.geocode(ORIGIN_NAME)).willReturn(Optional.of(new GeocodeResultDto(35.6, 126.9, "임의 주소")));

			AssembledPlanInput result = assembleResult(session().departure(null, null).build());

			assertThat(result.input().origin()).isEqualTo(new GeoPointDto(35.6, 126.9));
			assertThat(result.originName()).isEqualTo(ORIGIN_NAME);
			verify(geocode, times(1)).geocode(ORIGIN_NAME);
		}

		@Test
		@DisplayName("AC-D5 lat 만 있고 lng null + 문자열 있음 → 좌표 없음 취급(D2 경로: geocode 호출)")
		void latOnlyWithTextIsTreatedAsNoCoordinates() {
			AssembledPlanInput result = assembleResult(session().departure(35.8, null).build());

			assertThat(result.input().origin()).isEqualTo(NAEJANGSAN_ANCHOR);
			verify(geocode, times(1)).geocode(ORIGIN_NAME);
		}

		@Test
		@DisplayName("AC-D5 lng 만 있고 lat null + 문자열 없음 → 좌표 없음 취급(D3 경로: 대표 좌표)")
		void lngOnlyWithoutTextIsTreatedAsNoCoordinates() {
			AssembledPlanInput result = assembleResult(session().departure(null, 127.1).departurePoint(null).build());

			assertThat(result.input().origin()).isEqualTo(NAEJANGSAN_ANCHOR);
			assertThat(result.originName()).isEqualTo("내장산 국립공원");
			verify(geocode, never()).geocode(any());
		}

		@ParameterizedTest(name = "[{index}] departurePoint={0}")
		@ValueSource(strings = {"   "})
		@DisplayName("AC-D6·E10 좌표 있음+문자열 없음(null/공백) → Geocode 0회, 세션 좌표, originName=\"출발지\"")
		void coordinatesWithoutNameUsesNeutralName(String blank) {
			AssembledPlanInput result = assembleResult(session().departurePoint(blank).build());

			assertThat(result.input().origin()).isEqualTo(JEONJU);
			assertThat(result.originName()).isEqualTo("출발지");
			verify(geocode, never()).geocode(any());
		}

		@Test
		@DisplayName("AC-D6 좌표 있음+문자열 null → originName=\"출발지\"")
		void coordinatesWithNullNameUsesNeutralName() {
			AssembledPlanInput result = assembleResult(session().departurePoint(null).build());

			assertThat(result.input().origin()).isEqualTo(JEONJU);
			assertThat(result.originName()).isEqualTo("출발지");
			verify(geocode, never()).geocode(any());
		}

		@Test
		@DisplayName("AC-D9 GeocodeClient 가 RuntimeException 을 던지면 assemble 이 그대로 전파한다(포장·삼킴 없음)")
		void propagatesGeocodeFailure() {
			RuntimeException failure = new IllegalStateException("geocode down");
			given(geocode.geocode(anyString())).willThrow(failure);
			SessionCondition session = session().departure(null, null).build();
			ScheduleWindow window = window();
			List<PlaceCandidateDto> candidates = fakeCandidates(ParkName.NAEJANGSAN);

			assertThatThrownBy(() -> assembler.assemble(session, USER_ID, window, candidates)).isSameAs(failure);
		}
	}

	@Nested
	@DisplayName("권역 대표 좌표 상수 RegionAnchors (AC-D7)")
	class Anchors {

		@Test
		@DisplayName("AC-D7 표 값: 내장산 (35.4880,126.8860) '내장산 국립공원', 덕유산 (35.8640,127.7420) '덕유산 국립공원'")
		void matchesHandoffTable() {
			assertThat(RegionAnchors.pointOf(ParkName.NAEJANGSAN)).isEqualTo(NAEJANGSAN_ANCHOR);
			assertThat(RegionAnchors.nameOf(ParkName.NAEJANGSAN)).isEqualTo("내장산 국립공원");
			assertThat(RegionAnchors.pointOf(ParkName.DEOGYUSAN)).isEqualTo(DEOGYUSAN_ANCHOR);
			assertThat(RegionAnchors.nameOf(ParkName.DEOGYUSAN)).isEqualTo("덕유산 국립공원");
		}

		@ParameterizedTest
		@EnumSource(ParkName.class)
		@DisplayName("AC-D7 ParkName 전체를 덮는다(좌표·이름 모두 null 이 아니다)")
		void coversEveryRegion(ParkName region) {
			assertThat(RegionAnchors.pointOf(region)).isNotNull();
			assertThat(RegionAnchors.nameOf(region)).isNotBlank();
		}

		@ParameterizedTest
		@EnumSource(ParkName.class)
		@DisplayName("AC-D7 각 권역 대표 좌표는 Fake 샘플 6곳의 어느 좌표와도 같지 않다")
		void doesNotCollideWithFakeSamples(ParkName region) {
			List<GeoPointDto> samplePoints = java.util.Arrays.stream(ParkName.values())
					.flatMap(park -> fakeCandidates(park).stream())
					.map(PlaceCandidateDto::point)
					.toList();

			assertThat(samplePoints).hasSize(6).doesNotContain(RegionAnchors.pointOf(region));
		}
	}
}
