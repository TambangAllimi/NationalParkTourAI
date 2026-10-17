package com.npjourney.user.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.TransportType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 프로필 승격 규칙(AC-MG-P1~P8, 단위). 순수 함수이므로 Spring 도 mock 도 없다. 같은 입력은 항상 같은 결과이고
 * 입력 순서·입력 목록의 가변성은 결과에 영향을 주지 않는다.
 */
@DisplayName("ProfilePromotionPolicy.decide (순수 함수, Spring 없음)")
class ProfilePromotionPolicyTest {

	private static final TransportType CAR = TransportType.PRIVATE_CAR;
	private static final TransportType BUS = TransportType.PUBLIC_TRANSPORT;
	private static final String PHOTO = "사진 위주";
	private static final int SHUFFLE_SEEDS = 30;

	private static SessionSignal style(String travelStyle) {
		return new SessionSignal(travelStyle, null);
	}

	private static SessionSignal transport(TransportType type) {
		return new SessionSignal(null, type);
	}

	/** 같은 신호를 times 번 반복한 목록(서로 다른 Journey 로 센다). */
	private static List<SessionSignal> repeat(SessionSignal signal, int times) {
		return IntStream.range(0, times).mapToObj(index -> signal).toList();
	}

	@SafeVarargs
	private static List<SessionSignal> concat(List<SessionSignal>... parts) {
		List<SessionSignal> all = new ArrayList<>();
		for (List<SessionSignal> part : parts) {
			all.addAll(part);
		}
		return all;
	}

	private static List<SessionSignal> shuffled(List<SessionSignal> input, long seed) {
		List<SessionSignal> copy = new ArrayList<>(input);
		Collections.shuffle(copy, new Random(seed));
		return copy;
	}

	// ---- P1 기준 미만 ----

	@Test
	@DisplayName("AC-MG-P1 같은 태그가 2개 Journey 에만 있고 같은 이동수단도 2회뿐이면 아무것도 승격하지 않는다")
	void belowThresholdPromotesNothing() {
		List<SessionSignal> twoJourneys = repeat(new SessionSignal(PHOTO, CAR), 2);

		ProfilePromotion result = ProfilePromotionPolicy.decide(twoJourneys);

		assertThat(result.travelStyleTags()).isEmpty();
		assertThat(result.mobilityPref()).isNull();
		assertThat(result.isEmpty()).isTrue();
	}

	// ---- P2 기준 도달 ----

	@Test
	@DisplayName("AC-MG-P2 기준 횟수 상수는 3 이다")
	void thresholdConstantIsThree() {
		assertThat(ProfilePromotionPolicy.PROMOTION_MIN_COUNT).isEqualTo(3);
	}

	@Test
	@DisplayName("AC-MG-P2 같은 태그가 3개 Journey 에 있고 같은 이동수단이 3회면 둘 다 승격한다")
	void reachingTheThresholdPromotesBoth() {
		List<SessionSignal> threeJourneys = repeat(new SessionSignal(PHOTO, CAR), 3);

		ProfilePromotion result = ProfilePromotionPolicy.decide(threeJourneys);

		assertThat(result.travelStyleTags()).containsExactly(PHOTO);
		assertThat(result.mobilityPref()).isEqualTo(CAR);
		assertThat(result.isEmpty()).isFalse();
	}

	@ParameterizedTest(name = "[{index}] Journey {0}개 → 승격 {1}")
	@CsvSource({"1,false", "2,false", "3,true", "4,true"})
	@DisplayName("AC-MG-P2 경계: 정확히 3 에서 승격하고 2 에서는 승격하지 않는다(태그·이동수단 모두)")
	void boundaryAtThree(int journeys, boolean promoted) {
		ProfilePromotion tags = ProfilePromotionPolicy.decide(repeat(style(PHOTO), journeys));
		ProfilePromotion transports = ProfilePromotionPolicy.decide(repeat(transport(BUS), journeys));

		assertThat(!tags.travelStyleTags().isEmpty()).as("태그 승격").isEqualTo(promoted);
		assertThat(transports.mobilityPref() != null).as("이동수단 승격").isEqualTo(promoted);
	}

	// ---- P3 Journey 당 1회 ----

	@Test
	@DisplayName("AC-MG-P3 한 Journey 안에서 같은 태그가 여러 번 있어도 1회로 센다: \"사진,사진,사진\" 1개 + \"사진\" 1개는 2회라 승격하지 않는다")
	void repeatedTagInOneJourneyCountsOnce() {
		List<SessionSignal> input = List.of(style("사진,사진,사진"), style("사진"));

		ProfilePromotion result = ProfilePromotionPolicy.decide(input);

		assertThat(result.travelStyleTags()).isEmpty();
	}

	@Test
	@DisplayName("AC-MG-P3 \"사진,사진,사진\" 이 있는 Journey 가 3개 필요하다: 2개면 미승격, 3개면 [사진]")
	void threeJourneysAreNeededEvenWithRepeatedTags() {
		SessionSignal repeated = style("사진,사진,사진");

		assertThat(ProfilePromotionPolicy.decide(repeat(repeated, 2)).travelStyleTags()).isEmpty();
		assertThat(ProfilePromotionPolicy.decide(repeat(repeated, 3)).travelStyleTags()).containsExactly("사진");
	}

	@Test
	@DisplayName("AC-MG-P3 한 Journey 안의 서로 다른 태그는 각각 센다: \"야경,사진\" 3개 → [사진, 야경]")
	void differentTagsInOneJourneyAreCountedEach() {
		ProfilePromotion result = ProfilePromotionPolicy.decide(repeat(style("야경,사진"), 3));

		assertThat(result.travelStyleTags()).containsExactly("사진", "야경");
	}

	// ---- P4 정규화 ----

	@Test
	@DisplayName("AC-MG-P4 조각을 strip 한다: \" 사진 위주 , 야경 \" 3개 → [사진 위주, 야경] (공백 안쪽은 보존)")
	void tagsAreStripped() {
		ProfilePromotion result = ProfilePromotionPolicy.decide(repeat(style(" 사진 위주 , 야경 "), 3));

		assertThat(result.travelStyleTags()).containsExactly("사진 위주", "야경");
	}

	@Test
	@DisplayName("AC-MG-P4 같은 태그라도 앞뒤 공백 표기가 달라도 같은 태그로 센다")
	void differentlyPaddedTagsAreTheSameTag() {
		List<SessionSignal> input = List.of(style("사진"), style(" 사진 "), style("야경,\t사진\n"));

		assertThat(ProfilePromotionPolicy.decide(input).travelStyleTags()).containsExactly("사진");
	}

	@ParameterizedTest(name = "[{index}] \"{0}\"")
	@ValueSource(strings = {",,", "   ", "", " , , ", ",", "\t"})
	@DisplayName("AC-MG-P4 빈 조각(콤마뿐·공백뿐·빈 문자열)은 태그로 세지 않는다")
	void blankPiecesAreIgnored(String blank) {
		ProfilePromotion result = ProfilePromotionPolicy.decide(repeat(style(blank), 5));

		assertThat(result.travelStyleTags()).isEmpty();
		assertThat(result.isEmpty()).isTrue();
	}

	@Test
	@DisplayName("AC-MG-P4 travelStyle 이 null 인 신호는 무시한다(null 5개 + \"사진\" 3개 → [사진])")
	void nullTravelStyleIsIgnored() {
		List<SessionSignal> input = concat(repeat(style(null), 5), repeat(style("사진"), 3));

		assertThat(ProfilePromotionPolicy.decide(input).travelStyleTags()).containsExactly("사진");
	}

	@Test
	@DisplayName("AC-MG-P4 대소문자를 구분한다: Photo 2회 + photo 1회는 각각 기준 미만이다")
	void tagsAreCaseSensitive() {
		List<SessionSignal> input = List.of(style("Photo"), style("Photo"), style("photo"));

		assertThat(ProfilePromotionPolicy.decide(input).travelStyleTags()).isEmpty();
	}

	// ---- P5 이동수단 null 제외 ----

	@Test
	@DisplayName("AC-MG-P5 transport=null 신호는 어느 쪽 횟수에도 들어가지 않는다: 자차 3 + null 5 → 자차")
	void nullTransportIsNotCounted() {
		List<SessionSignal> input = concat(repeat(transport(CAR), 3), repeat(transport(null), 5));

		assertThat(ProfilePromotionPolicy.decide(input).mobilityPref()).isEqualTo(CAR);
	}

	@Test
	@DisplayName("AC-MG-P5 null 이 아무리 많아도 실제 값이 2회뿐이면 승격하지 않는다")
	void manyNullsDoNotReachTheThreshold() {
		List<SessionSignal> input = concat(repeat(transport(CAR), 2), repeat(transport(null), 10));

		assertThat(ProfilePromotionPolicy.decide(input).mobilityPref()).isNull();
	}

	// ---- P6 동률 ----

	@ParameterizedTest(name = "[{index}] 자차 {0} : 대중교통 {1}")
	@CsvSource({"3,3", "4,4", "5,5"})
	@DisplayName("AC-MG-P6 동률(3:3, 4:4)이면 이동수단을 승격하지 않는다")
	void tieDoesNotPromoteTransport(int car, int bus) {
		List<SessionSignal> input = concat(repeat(transport(CAR), car), repeat(transport(BUS), bus));

		assertThat(ProfilePromotionPolicy.decide(input).mobilityPref()).isNull();
	}

	@ParameterizedTest(name = "[{index}] 자차 {0} : 대중교통 {1} → {2}")
	@CsvSource({"4,3,PRIVATE_CAR", "3,4,PUBLIC_TRANSPORT", "5,3,PRIVATE_CAR", "3,5,PUBLIC_TRANSPORT"})
	@DisplayName("AC-MG-P6 최댓값이 하나뿐이면 그 쪽을 승격한다(4:3, 5:3)")
	void uniqueMaximumWins(int car, int bus, TransportType expected) {
		List<SessionSignal> input = concat(repeat(transport(CAR), car), repeat(transport(BUS), bus));

		assertThat(ProfilePromotionPolicy.decide(input).mobilityPref()).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-MG-P6 동률 결과는 입력 순서를 바꿔도 같다(null, 여러 시드)")
	void tieIsStableAcrossOrders() {
		List<SessionSignal> input = concat(repeat(transport(CAR), 3), repeat(transport(BUS), 3));

		for (long seed = 0; seed < SHUFFLE_SEEDS; seed++) {
			assertThat(ProfilePromotionPolicy.decide(shuffled(input, seed)).mobilityPref()).as("seed %d", seed)
					.isNull();
		}
	}

	@Test
	@DisplayName("AC-MG-P6 한쪽이 많아도 최댓값이 기준 미만이면 승격하지 않는다(2:1)")
	void maximumBelowThresholdDoesNotPromote() {
		List<SessionSignal> input = concat(repeat(transport(CAR), 2), repeat(transport(BUS), 1));

		assertThat(ProfilePromotionPolicy.decide(input).mobilityPref()).isNull();
	}

	// ---- P7 결정론·정렬 ----

	@Test
	@DisplayName("AC-MG-P7 여러 후보 태그는 횟수 내림차순, 같으면 문자열 오름차순이다: d5 b4 a3 c3 → [d, b, a, c]")
	void tagsAreOrderedByCountDescendingThenText() {
		List<SessionSignal> input = concat(repeat(style("d,b,a,c"), 3), repeat(style("d,b"), 1), repeat(style("d"), 1));

		ProfilePromotion result = ProfilePromotionPolicy.decide(input);

		assertThat(result.travelStyleTags()).containsExactly("d", "b", "a", "c");
	}

	@Test
	@DisplayName("AC-MG-P7 같은 횟수의 한글 태그는 String.compareTo 순서(가나다)로 정렬한다")
	void equalCountsAreOrderedByStringCompareTo() {
		List<SessionSignal> input = repeat(style("힐링,가족,사진 위주,Photo"), 3);

		ProfilePromotion result = ProfilePromotionPolicy.decide(input);

		List<String> expected = Arrays.asList("힐링", "가족", "사진 위주", "Photo");
		expected.sort(String::compareTo);
		assertThat(result.travelStyleTags()).containsExactlyElementsOf(expected);
	}

	@Test
	@DisplayName("AC-MG-P7 같은 입력을 여러 번 넣으면 equals 한 결과가 나온다")
	void sameInputGivesEqualResults() {
		List<SessionSignal> input = concat(repeat(new SessionSignal("사진 위주,야경", CAR), 3),
				repeat(new SessionSignal("야경", BUS), 2));

		ProfilePromotion first = ProfilePromotionPolicy.decide(input);
		ProfilePromotion second = ProfilePromotionPolicy.decide(input);
		ProfilePromotion third = ProfilePromotionPolicy.decide(new ArrayList<>(input));

		assertThat(second).isEqualTo(first);
		assertThat(third).isEqualTo(first);
		assertThat(first.travelStyleTags()).containsExactly("야경", "사진 위주");
	}

	@Test
	@DisplayName("AC-MG-P7 입력 목록을 무작위로 섞어도(여러 시드) 결과는 equals 하다")
	void shuffledInputGivesEqualResults() {
		List<SessionSignal> input = concat(repeat(new SessionSignal("사진 위주,야경", CAR), 3),
				repeat(new SessionSignal("야경,힐링", BUS), 2), repeat(new SessionSignal("힐링", CAR), 1),
				repeat(new SessionSignal(null, null), 2));
		ProfilePromotion expected = ProfilePromotionPolicy.decide(input);

		for (long seed = 0; seed < SHUFFLE_SEEDS; seed++) {
			assertThat(ProfilePromotionPolicy.decide(shuffled(input, seed))).as("seed %d", seed).isEqualTo(expected);
		}
		assertThat(expected.travelStyleTags()).containsExactly("야경", "사진 위주", "힐링");
		assertThat(expected.mobilityPref()).isEqualTo(CAR);
	}

	// ---- P8 안전 ----

	@Test
	@DisplayName("AC-MG-P8 null 목록은 예외 없이 none() 이다")
	void nullListIsNone() {
		assertThatCode(() -> ProfilePromotionPolicy.decide(null)).doesNotThrowAnyException();
		assertThat(ProfilePromotionPolicy.decide(null)).isEqualTo(ProfilePromotion.none());
	}

	@Test
	@DisplayName("AC-MG-P8 빈 목록은 none() 이다")
	void emptyListIsNone() {
		assertThat(ProfilePromotionPolicy.decide(List.of())).isEqualTo(ProfilePromotion.none());
		assertThat(ProfilePromotionPolicy.decide(List.of()).isEmpty()).isTrue();
	}

	@Test
	@DisplayName("AC-MG-P8 null 원소는 무시한다: null 이 섞여 있어도 나머지 3개로 승격한다")
	void nullElementsAreIgnored() {
		List<SessionSignal> input = new ArrayList<>(repeat(new SessionSignal(PHOTO, CAR), 3));
		input.add(null);
		input.add(0, null);

		ProfilePromotion result = ProfilePromotionPolicy.decide(input);

		assertThat(result.travelStyleTags()).containsExactly(PHOTO);
		assertThat(result.mobilityPref()).isEqualTo(CAR);
	}

	@Test
	@DisplayName("AC-MG-P8 null 원소뿐인 목록은 none() 이다")
	void onlyNullElementsIsNone() {
		assertThat(ProfilePromotionPolicy.decide(Arrays.asList(null, null, null))).isEqualTo(ProfilePromotion.none());
	}

	@Test
	@DisplayName("AC-MG-P8 입력 리스트를 수정하지 않는다(복사본 비교, 수정 불가 목록도 받는다)")
	void inputIsNotModified() {
		List<SessionSignal> original = concat(repeat(new SessionSignal(" 사진 위주 ,야경", CAR), 3),
				repeat(new SessionSignal(null, null), 1));
		List<SessionSignal> copy = new ArrayList<>(original);

		ProfilePromotionPolicy.decide(original);
		assertThat(original).isEqualTo(copy);

		List<SessionSignal> unmodifiable = Collections.unmodifiableList(new ArrayList<>(original));
		assertThatCode(() -> ProfilePromotionPolicy.decide(unmodifiable)).doesNotThrowAnyException();
		assertThat(unmodifiable).isEqualTo(copy);
	}

	@Test
	@DisplayName("AC-MG-P8 결과의 travelStyleTags 는 불변이다(add 는 UnsupportedOperationException)")
	void resultTagsAreImmutable() {
		ProfilePromotion result = ProfilePromotionPolicy.decide(repeat(style(PHOTO), 3));

		assertThat(result.travelStyleTags()).isNotEmpty();
		assertThatThrownBy(() -> result.travelStyleTags().add("추가")).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> result.travelStyleTags().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-MG-P8 none() 은 빈 불변 목록과 null 이동수단이며 isEmpty() 이다")
	void noneIsEmptyAndImmutable() {
		ProfilePromotion none = ProfilePromotion.none();

		assertThat(none.travelStyleTags()).isEmpty();
		assertThat(none.mobilityPref()).isNull();
		assertThat(none.isEmpty()).isTrue();
		assertThatThrownBy(() -> none.travelStyleTags().add("x")).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-MG-P8 한쪽만 승격돼도 isEmpty() 는 false 다(태그만 / 이동수단만)")
	void isEmptyIsFalseWhenEitherSideIsPromoted() {
		ProfilePromotion tagsOnly = ProfilePromotionPolicy.decide(repeat(style(PHOTO), 3));
		ProfilePromotion transportOnly = ProfilePromotionPolicy.decide(repeat(transport(CAR), 3));

		assertThat(tagsOnly.isEmpty()).isFalse();
		assertThat(tagsOnly.mobilityPref()).isNull();
		assertThat(transportOnly.isEmpty()).isFalse();
		assertThat(transportOnly.travelStyleTags()).isEmpty();
	}
}
