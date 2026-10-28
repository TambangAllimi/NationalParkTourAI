package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Step E 프롬프트(AC-RE-A2·A5·A6·A8·A9). Spring 없음. */
@DisplayName("ReasonPrompts 사실 프롬프트")
class ReasonPromptsTest {

	private static final List<TimelineSlotDto> NAEJANG_SLOTS = ReasonFixtures.NAEJANG.slots();
	private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
	private static final List<String> COORDINATE_FRAGMENTS = List.of("35.", "36.", "126.", "127.");

	private static List<String> lines(String prompt) {
		return List.of(prompt.split("\n", -1));
	}

	// ---- A2

	@Test
	@DisplayName("AC-RE-A2 NAEJANG 1번 + COURSE_101 프롬프트가 Handoff 2.5 예시와 같다")
	void firstSlotWithCourseMatchesHandoff() {
		assertThat(ReasonPrompts.userPrompt(NAEJANG_SLOTS, 0, ReasonFixtures.COURSE_101))
				.isEqualTo(ReasonFixtures.NAEJANG_PROMPT_1_WITH_COURSE);
	}

	@Test
	@DisplayName("AC-RE-A2 NAEJANG 3번(후보 없음, 근사치 이동) 프롬프트가 Handoff 2.5 예시와 같다")
	void thirdSlotMatchesHandoff() {
		assertThat(ReasonPrompts.userPrompt(NAEJANG_SLOTS, 2, null)).isEqualTo(ReasonFixtures.NAEJANG_PROMPT_3);
	}

	@Test
	@DisplayName("AC-RE-A2 NAEJANG 5번(마지막) 프롬프트가 Handoff 2.5 예시와 같다")
	void lastSlotMatchesHandoff() {
		assertThat(ReasonPrompts.userPrompt(NAEJANG_SLOTS, 4, null)).isEqualTo(ReasonFixtures.NAEJANG_PROMPT_5);
	}

	@Test
	@DisplayName("AC-RE-A2 NAEJANG 2번 프롬프트(파서 테스트 기준값)가 숫자 5·2·60·15 를 담는다")
	void secondSlotMatchesParserFixture() {
		assertThat(ReasonPrompts.userPrompt(NAEJANG_SLOTS, 1, null)).isEqualTo(ReasonFixtures.NAEJANG_PROMPT_2);
	}

	// ---- A5

	static Stream<Arguments> timeBands() {
		return Stream.of(
				arguments(ReasonFixtures.kst(2026, 11, 7, 10, 59), "오전"),
				arguments(ReasonFixtures.kst(2026, 11, 7, 11, 0), "점심"),
				arguments(ReasonFixtures.kst(2026, 11, 7, 13, 59), "점심"),
				arguments(ReasonFixtures.kst(2026, 11, 7, 14, 0), "오후"),
				arguments(ReasonFixtures.kst(2026, 11, 7, 16, 59), "오후"),
				arguments(ReasonFixtures.kst(2026, 11, 7, 17, 0), "저녁"),
				arguments(ReasonFixtures.kst(2026, 11, 7, 6, 0), "오전"),
				arguments(OffsetDateTime.parse("2026-11-07T02:00Z"), "점심"),
				arguments(OffsetDateTime.parse("2026-11-07T07:59Z"), "오후"),
				arguments(OffsetDateTime.parse("2026-11-07T08:00Z"), "저녁"),
				arguments(OffsetDateTime.parse("2026-11-07T01:59Z"), "오전"));
	}

	@ParameterizedTest(name = "AC-RE-A5 {0} → {1}")
	@MethodSource("timeBands")
	void timeBandUsesSeoulHour(OffsetDateTime arrival, String expected) {
		assertThat(ReasonPrompts.timeBand(arrival)).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-RE-A5 같은 순간을 +09:00 과 Z 로 주면 같은 시간대다(입력 오프셋 무관)")
	void timeBandIgnoresInputOffset() {
		OffsetDateTime kst = ReasonFixtures.kst(2026, 11, 7, 13, 59);
		OffsetDateTime utc = kst.withOffsetSameInstant(java.time.ZoneOffset.UTC);

		assertThat(ReasonPrompts.timeBand(utc)).isEqualTo(ReasonPrompts.timeBand(kst)).isEqualTo("점심");
	}

	@Test
	@DisplayName("AC-RE-A5 상수: ZONE Asia/Seoul, 경계 11·14·17시")
	void timeBandConstants() {
		assertThat(ReasonPrompts.ZONE).isEqualTo(ZoneId.of("Asia/Seoul"));
		assertThat(ReasonPrompts.LUNCH_START_HOUR).isEqualTo(11);
		assertThat(ReasonPrompts.AFTERNOON_START_HOUR).isEqualTo(14);
		assertThat(ReasonPrompts.EVENING_START_HOUR).isEqualTo(17);
	}

	// ---- A6

	@Test
	@DisplayName("AC-RE-A6(a) travelEstimated=true 면 '약 N분', false 면 '약' 없이 'N분'")
	void estimatedTravelHasApproxPrefix() {
		assertThat(lines(ReasonPrompts.userPrompt(NAEJANG_SLOTS, 2, null))).contains("다음 장소까지 이동: 약 8분");
		assertThat(lines(ReasonPrompts.userPrompt(NAEJANG_SLOTS, 0, null))).contains("다음 장소까지 이동: 12분")
				.doesNotContain("다음 장소까지 이동: 약 12분");
	}

	@Test
	@DisplayName("AC-RE-A6(b) 마지막이 아닌 슬롯의 travelToNextMin=null → 다음 장소 종류 줄은 있고 이동 줄은 없다")
	void missingTravelOmitsTravelLine() {
		List<TimelineSlotDto> slots = new ArrayList<>(NAEJANG_SLOTS);
		slots.set(1, ReasonFixtures.withStayAndTravel(slots.get(1), 60, null));

		String prompt = ReasonPrompts.userPrompt(slots, 1, null);

		assertThat(lines(prompt)).contains("다음 장소 종류: 체험");
		assertThat(prompt).doesNotContain("다음 장소까지 이동");
	}

	@Test
	@DisplayName("AC-RE-A6(c) 마지막 슬롯 → '다음 장소: 없음(마지막 방문지)', 다음 장소 종류·이동 줄 없음")
	void lastSlotHasNoNextLines() {
		String prompt = ReasonPrompts.userPrompt(NAEJANG_SLOTS, 4, null);

		assertThat(lines(prompt)).contains("다음 장소: 없음(마지막 방문지)");
		assertThat(prompt).doesNotContain("다음 장소 종류").doesNotContain("다음 장소까지 이동");
	}

	@Test
	@DisplayName("AC-RE-A6(d) stayMin=0 → 머무는 시간 줄 없음")
	void zeroStayOmitsStayLine() {
		List<TimelineSlotDto> slots = new ArrayList<>(NAEJANG_SLOTS);
		slots.set(1, ReasonFixtures.withStayAndTravel(slots.get(1), 0, 15));

		String prompt = ReasonPrompts.userPrompt(slots, 1, null);

		assertThat(prompt).doesNotContain("머무는 시간");
		assertThat(lines(prompt)).contains("다음 장소까지 이동: 15분");
	}

	@Test
	@DisplayName("AC-RE-A6(e) 첫 슬롯 → '이전 장소: 없음(첫 방문지)', 이전 장소 종류 줄 없음")
	void firstSlotHasNoPreviousKind() {
		String prompt = ReasonPrompts.userPrompt(NAEJANG_SLOTS, 0, null);

		assertThat(lines(prompt)).contains("이전 장소: 없음(첫 방문지)");
		assertThat(prompt).doesNotContain("이전 장소 종류");
	}

	// ---- A8

	static Stream<Arguments> allSlotPrompts() {
		List<Arguments> cases = new ArrayList<>();
		addCases(cases, "NAEJANG", ReasonFixtures.NAEJANG);
		addCases(cases, "DEOKYU", ReasonFixtures.DEOKYU);
		return cases.stream();
	}

	private static void addCases(List<Arguments> cases, String name, TimelineDto timeline) {
		for (int index = 0; index < timeline.slots().size(); index++) {
			PlaceCandidateDto candidate = name.equals("NAEJANG") && index == 0 ? ReasonFixtures.COURSE_101 : null;
			cases.add(arguments(name, timeline, index, candidate));
		}
	}

	/** 그 타임라인 모든 슬롯·헤더·후보의 금지 문자열. */
	private static List<String> forbiddenValues(TimelineDto timeline, PlaceCandidateDto candidate) {
		List<String> values = new ArrayList<>(COORDINATE_FRAGMENTS);
		for (TimelineSlotDto slot : timeline.slots()) {
			values.add(slot.placeName());
			values.add(slot.sourceUrl());
			values.add(slot.source().dbValue());
			values.add(slot.arrival().format(HH_MM));
			values.add(slot.departure().format(HH_MM));
		}
		values.add(timeline.departure().format(HH_MM));
		values.add(timeline.returnArrival().format(HH_MM));
		if (candidate != null) {
			values.add(candidate.name());
			values.add(candidate.sourceUrl());
			values.add(candidate.source().dbValue());
		}
		return values;
	}

	@ParameterizedTest(name = "AC-RE-A8 {0} 위치 {2}: 이름·URL·출처·좌표·시각이 user 프롬프트에 없다")
	@MethodSource("allSlotPrompts")
	void userPromptExcludesNamesSourcesCoordinatesTimes(String name, TimelineDto timeline, int index,
			PlaceCandidateDto candidate) {
		String prompt = ReasonPrompts.userPrompt(timeline.slots(), index, candidate);

		assertThat(prompt).startsWith("일정 순서: ");
		for (String forbidden : forbiddenValues(timeline, candidate)) {
			assertThat(prompt).as("forbidden '%s'", forbidden).doesNotContain(forbidden);
		}
	}

	@Test
	@DisplayName("AC-RE-A8 system 프롬프트에도 두 타임라인의 이름·URL·출처·좌표·시각이 없다")
	void systemPromptExcludesPlaceData() {
		List<String> forbidden = new ArrayList<>(forbiddenValues(ReasonFixtures.NAEJANG, ReasonFixtures.COURSE_101));
		forbidden.addAll(forbiddenValues(ReasonFixtures.DEOKYU, null));

		for (String value : forbidden) {
			assertThat(ReasonPrompts.SYSTEM_PROMPT).as("forbidden '%s'", value).doesNotContain(value);
		}
	}

	// ---- A9

	@Test
	@DisplayName("AC-RE-A9 SYSTEM_PROMPT 가 Handoff 2.5 원문(10줄, \\n, 끝 줄바꿈 없음)과 같고 {\"reason\": \"문장\"} 을 포함한다")
	void systemPromptMatchesHandoff() {
		assertThat(ReasonPrompts.SYSTEM_PROMPT).isEqualTo(ReasonFixtures.SYSTEM_PROMPT_TEXT)
				.contains("{\"reason\": \"문장\"}").doesNotEndWith("\n");
		assertThat(lines(ReasonPrompts.SYSTEM_PROMPT)).hasSize(10);
	}

	// ---- A13 (첫 탐방 슬롯이 "역사와 문화"로 매번 폐기되던 문제의 회귀 방지)

	@Test
	@DisplayName("AC-RE-A13 SYSTEM_PROMPT 는 금지 목록에 문화·풍경을 포함하고, 탐방은 일정 정보만으로 쓰라고 안내한다")
	void systemPromptGuidesTrailToScheduleFacts() {
		assertThat(ReasonPrompts.SYSTEM_PROMPT)
				.contains("역사, 문화,")
				.contains("경치, 풍경,")
				.contains("종류가 탐방이면 걷는 일정이므로 방문 시간대, 머무는 시간, 다음 일정과의 연결만으로 이유를 쓰세요.");
	}
}
