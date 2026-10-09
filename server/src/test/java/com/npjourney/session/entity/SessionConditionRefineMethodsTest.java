package com.npjourney.session.entity;

import static com.npjourney.session.support.SessionFixtures.fullRequest;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.session.policy.QuickAnswer;
import com.npjourney.session.support.ConditionFieldCase;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.user.entity.AppUser;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

@DisplayName("SessionCondition 보완 입력 도메인 메서드 (순수 단위, Spring 없음)")
class SessionConditionRefineMethodsTest {

	private static final String SESSION_ID = "session-refine-1";

	private final AppUser owner = AppUser.createGuest("owner-user-id");
	private final ThemeCard theme = ThemeCard.create("단풍 테마", ParkName.NAEJANGSAN, null, null, null, 0);

	private SessionCondition newSession() {
		return SessionCondition.create(SESSION_ID, owner);
	}

	/** 폼 값이 모두 채워진 세션. travelStyle·restLevel·refineText 는 비어 있다. */
	private SessionCondition formSession() {
		SessionCondition session = newSession();
		session.applyForm(fullRequest(1L), theme);
		return session;
	}

	/** 준비 단계 전용: 보완 값은 공개 setter 가 없어 필드에 직접 넣는다. 검증은 공개 getter 로만 한다. */
	private static void arrange(SessionCondition session, String field, Object value) {
		ReflectionTestUtils.setField(session, field, value);
	}

	/** 엔티티의 모든 매핑 값을 getter 로 읽은 목록(변화 여부 비교용). */
	private static List<Object> valuesOf(SessionCondition s) {
		return Arrays.asList(s.getSessionId(), s.getUser(), s.getTheme(), s.getRegion(), s.getPurpose(),
				s.getCompanion(), s.getFoodPref(), s.getDate(), s.getDurationType(), s.getDeparturePoint(),
				s.getDeparture(), s.getAvailableTimeStart(), s.getAvailableTimeEnd(), s.getTransport(),
				s.getMaxWalkLevel(), s.getTravelStyle(), s.getRestLevel(), s.getRefineText());
	}

	// ---- applyQuickAnswers

	@Nested
	@DisplayName("applyQuickAnswers")
	class ApplyQuickAnswers {

		@Test
		@DisplayName("AC-B3 travelStyle 이 null 이면 PHOTO_FOCUS 가 \"사진 위주\" 로 시작한다")
		void startsTravelStyleWithTag() {
			SessionCondition session = newSession();

			session.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS));

			assertThat(session.getTravelStyle()).isEqualTo("사진 위주");
		}

		@Test
		@DisplayName("AC-B3 [PHOTO_FOCUS, QUIET_SCENERY] 는 요청 순서대로 쉼표(공백 없음)로 이어진다")
		void appendsTagsInRequestOrder() {
			SessionCondition session = newSession();

			session.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.QUIET_SCENERY));

			assertThat(session.getTravelStyle()).isEqualTo("사진 위주,경치는 한적");
		}

		@Test
		@DisplayName("AC-B3 요청 순서를 바꾸면 결과 순서도 바뀐다")
		void orderFollowsRequest() {
			SessionCondition session = newSession();

			session.applyQuickAnswers(List.of(QuickAnswer.QUIET_SCENERY, QuickAnswer.PHOTO_FOCUS));

			assertThat(session.getTravelStyle()).isEqualTo("경치는 한적,사진 위주");
		}

		@Test
		@DisplayName("AC-B4 기존 \"사진 위주\" + [PHOTO_FOCUS] 는 그대로다")
		void doesNotDuplicateExistingTag() {
			SessionCondition session = newSession();
			arrange(session, "travelStyle", "사진 위주");

			session.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS));

			assertThat(session.getTravelStyle()).isEqualTo("사진 위주");
		}

		@Test
		@DisplayName("AC-B4 [PHOTO_FOCUS, PHOTO_FOCUS] 는 한 번만 들어간다(멱등)")
		void sameChipTwiceIsIdempotent() {
			SessionCondition fromNull = newSession();
			SessionCondition withExisting = newSession();
			arrange(withExisting, "travelStyle", "사진 위주");

			fromNull.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.PHOTO_FOCUS));
			withExisting.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.PHOTO_FOCUS));

			assertThat(fromNull.getTravelStyle()).isEqualTo("사진 위주");
			assertThat(withExisting.getTravelStyle()).isEqualTo("사진 위주");
		}

		@Test
		@DisplayName("AC-B4 기존 \"경치는 한적\" + [PHOTO_FOCUS] 는 \"경치는 한적,사진 위주\" (기존 태그 뒤)")
		void appendsAfterExistingTag() {
			SessionCondition session = newSession();
			arrange(session, "travelStyle", "경치는 한적");

			session.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS));

			assertThat(session.getTravelStyle()).isEqualTo("경치는 한적,사진 위주");
		}

		@Test
		@DisplayName("AC-B4 공백이 낀 기존 태그(\" 사진 위주 , 야경 \")는 이미 태그가 있는 것으로 보고 문자열이 변하지 않는다")
		void tagComparisonStripsExistingTags() {
			SessionCondition session = newSession();
			arrange(session, "travelStyle", " 사진 위주 , 야경 ");

			session.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS));

			assertThat(session.getTravelStyle()).isEqualTo(" 사진 위주 , 야경 ");
		}

		@Test
		@DisplayName("AC-B4 태그 비교는 정확 일치다: \"사진 위주 사진\" 은 \"사진 위주\" 태그가 아니므로 덧붙는다")
		void partialTextIsNotAMatch() {
			SessionCondition session = newSession();
			arrange(session, "travelStyle", "사진 위주 사진");

			session.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS));

			assertThat(session.getTravelStyle()).isEqualTo("사진 위주 사진,사진 위주");
		}

		@ParameterizedTest(name = "[{index}] 기존 \"{0}\"")
		@ValueSource(strings = {"", "  ", "\t"})
		@DisplayName("AC-B4 기존 travelStyle 이 빈 문자열·공백이면 태그 하나로 시작한다(앞에 쉼표가 붙지 않는다)")
		void blankTravelStyleStartsWithTag(String blank) {
			SessionCondition session = newSession();
			arrange(session, "travelStyle", blank);

			session.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS));

			assertThat(session.getTravelStyle()).isEqualTo("사진 위주");
		}

		@Test
		@DisplayName("AC-B5 [REST_OFTEN] 은 restLevel=OFTEN 으로 설정한다")
		void setsRestLevel() {
			SessionCondition session = newSession();

			session.applyQuickAnswers(List.of(QuickAnswer.REST_OFTEN));

			assertThat(session.getRestLevel()).isEqualTo(RestLevel.OFTEN);
		}

		@Test
		@DisplayName("AC-B5 기존 restLevel=BASIC 이어도 OFTEN 으로 덮어쓴다")
		void overwritesRestLevel() {
			SessionCondition session = newSession();
			arrange(session, "restLevel", RestLevel.BASIC);

			session.applyQuickAnswers(List.of(QuickAnswer.REST_OFTEN));

			assertThat(session.getRestLevel()).isEqualTo(RestLevel.OFTEN);
		}

		@ParameterizedTest(name = "[{index}] 기존 \"{0}\"")
		@NullAndEmptySource
		@ValueSource(strings = {"  ", "\t"})
		@DisplayName("AC-B6 foodPref 가 null·빈 문자열·공백이면 LUNCH_KOREAN 이 \"한식\" 을 채운다")
		void fillsEmptyFoodPref(String blank) {
			SessionCondition session = newSession();
			arrange(session, "foodPref", blank);

			session.applyQuickAnswers(List.of(QuickAnswer.LUNCH_KOREAN));

			assertThat(session.getFoodPref()).isEqualTo("한식");
		}

		@Test
		@DisplayName("AC-B6 foodPref=\"중식\" 이 있으면 LUNCH_KOREAN 은 무시된다(폼 값 비덮어쓰기)")
		void doesNotOverwriteFoodPref() {
			SessionCondition session = newSession();
			arrange(session, "foodPref", "중식");

			session.applyQuickAnswers(List.of(QuickAnswer.LUNCH_KOREAN));

			assertThat(session.getFoodPref()).isEqualTo("중식");
		}

		@Test
		@DisplayName("AC-B7 [SKIP_TODAY] 와 [] 는 어떤 필드도 바꾸지 않는다")
		void skipAndEmptyChangeNothing() {
			SessionCondition session = formSession();
			arrange(session, "travelStyle", "야경");
			arrange(session, "restLevel", RestLevel.BASIC);
			arrange(session, "refineText", "이전 입력");
			List<Object> before = valuesOf(session);

			session.applyQuickAnswers(List.of(QuickAnswer.SKIP_TODAY));
			assertThat(valuesOf(session)).isEqualTo(before);
			assertThat(session.getRefineText()).isEqualTo("이전 입력");

			session.applyQuickAnswers(List.of());
			assertThat(valuesOf(session)).isEqualTo(before);
		}

		@Test
		@DisplayName("AC-B8 모든 칩을 적용해도 travelStyle·restLevel·foodPref 밖의 필드(폼, departure, theme, date, refineText)는 그대로다")
		void touchesOnlyThreeFields() {
			SessionCondition session = formSession();
			arrange(session, "refineText", "이전 입력");
			arrange(session, "foodPref", null);
			List<Object> before = valuesOf(session);

			session.applyQuickAnswers(List.of(QuickAnswer.values()));

			List<Object> after = valuesOf(session);
			// 인덱스: 6=foodPref, 15=travelStyle, 16=restLevel (valuesOf 순서)
			for (int i = 0; i < before.size(); i++) {
				if (i == 6 || i == 15 || i == 16) {
					continue;
				}
				assertThat(after.get(i)).as("index %d", i).isEqualTo(before.get(i));
			}
			assertThat(session.getFoodPref()).isEqualTo("한식");
			assertThat(session.getTravelStyle()).isEqualTo("사진 위주,경치는 한적");
			assertThat(session.getRestLevel()).isEqualTo(RestLevel.OFTEN);
			assertThat(session.getRefineText()).isEqualTo("이전 입력");
		}

		@Test
		@DisplayName("AC-B3·B4 같은 목록을 두 번 적용해도 결과가 같다(멱등)")
		void applyingTwiceIsIdempotent() {
			SessionCondition session = newSession();
			List<QuickAnswer> chips = List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.REST_OFTEN, QuickAnswer.LUNCH_KOREAN);

			session.applyQuickAnswers(chips);
			List<Object> once = valuesOf(session);
			session.applyQuickAnswers(chips);

			assertThat(valuesOf(session)).isEqualTo(once);
		}
	}

	// ---- applyExtracted

	@Nested
	@DisplayName("applyExtracted")
	class ApplyExtracted {

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("com.npjourney.session.support.ConditionFieldCase#all")
		@DisplayName("AC-B9 8필드 각각: 엔티티 값이 비어 있고 applied 가 non-null 이면 채우고 나머지 필드는 건드리지 않는다")
		void fillsEmptyField(String name, ConditionFieldCase field) {
			SessionCondition session = newSession();

			session.applyExtracted(field.onlyFirst());

			assertThat(field.getter().apply(session)).isEqualTo(field.first());
			assertThat(session.toExtractedCondition()).isEqualTo(field.onlyFirst());
		}

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("com.npjourney.session.support.ConditionFieldCase#all")
		@DisplayName("AC-B9 8필드 각각: 엔티티에 값이 있으면 applied 가 달라도 바뀌지 않는다(이중 방어)")
		void keepsExistingValue(String name, ConditionFieldCase field) {
			SessionCondition session = newSession();
			arrange(session, field.field(), field.first());

			session.applyExtracted(field.onlySecond());

			assertThat(field.getter().apply(session)).isEqualTo(field.first());
		}

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("com.npjourney.session.support.ConditionFieldCase#all")
		@DisplayName("AC-B9 8필드 각각: applied 필드가 null 이면 엔티티 값(null 포함)을 건드리지 않는다")
		void nullAppliedFieldIsUntouched(String name, ConditionFieldCase field) {
			SessionCondition withValue = newSession();
			arrange(withValue, field.field(), field.first());
			SessionCondition withoutValue = newSession();

			withValue.applyExtracted(ExtractedConditionDto.empty());
			withoutValue.applyExtracted(ExtractedConditionDto.empty());

			assertThat(field.getter().apply(withValue)).isEqualTo(field.first());
			assertThat(field.getter().apply(withoutValue)).isNull();
		}

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("com.npjourney.session.support.ConditionFieldCase#stringFields")
		@DisplayName("AC-B9 문자열 3필드: 엔티티 값이 공백만이면 비어 있는 것으로 보아 채운다")
		void blankStringIsFilled(String name, ConditionFieldCase field) {
			SessionCondition session = newSession();
			arrange(session, field.field(), "   ");

			session.applyExtracted(field.onlyFirst());

			assertThat(field.getter().apply(session)).isEqualTo(field.first());
		}

		@Test
		@DisplayName("AC-B9 8필드가 모두 채워진 엔티티는 어떤 applied 로도 바뀌지 않는다")
		void fullyFilledEntityIsImmutableToApplied() {
			SessionCondition session = newSession();
			session.applyExtracted(ConditionFieldCase.allFirst());
			List<Object> before = valuesOf(session);

			session.applyExtracted(ConditionFieldCase.allSecond());

			assertThat(valuesOf(session)).isEqualTo(before);
			assertThat(session.toExtractedCondition()).isEqualTo(ConditionFieldCase.allFirst());
		}

		@Test
		@DisplayName("AC-B9 8필드 밖(purpose, date, departure, 시각, theme, refineText)은 바뀌지 않는다")
		void doesNotTouchFieldsOutsideTheEight() {
			SessionCondition session = formSession();
			arrange(session, "refineText", "이전 입력");
			arrange(session, "region", null);
			arrange(session, "companion", null);
			arrange(session, "durationType", null);
			arrange(session, "transport", null);
			arrange(session, "maxWalkLevel", null);
			arrange(session, "foodPref", null);
			List<Object> before = valuesOf(session);

			session.applyExtracted(ConditionFieldCase.allSecond());

			List<Object> after = valuesOf(session);
			// 인덱스: 0 sessionId 1 user 2 theme 4 purpose 7 date 9 departurePoint 10 departure 11/12 시각 17 refineText
			for (int index : new int[] {0, 1, 2, 4, 7, 9, 10, 11, 12, 17}) {
				assertThat(after.get(index)).as("index %d", index).isEqualTo(before.get(index));
			}
			assertThat(session.toExtractedCondition()).isEqualTo(ConditionFieldCase.allSecond());
		}
	}

	// ---- applyRefineText

	@Nested
	@DisplayName("applyRefineText")
	class ApplyRefineText {

		@Test
		@DisplayName("AC-B10 값이 있으면 strip 하지 않은 원문 그대로 저장한다")
		void storesRawText() {
			SessionCondition session = newSession();

			session.applyRefineText("  가나다 ");

			assertThat(session.getRefineText()).isEqualTo("  가나다 ");
		}

		@ParameterizedTest(name = "[{index}] \"{0}\"")
		@NullAndEmptySource
		@ValueSource(strings = {"   ", "\n\t"})
		@DisplayName("AC-B10 null·빈 문자열·공백이면 기존 값을 유지한다")
		void blankKeepsExistingText(String blank) {
			SessionCondition session = newSession();
			arrange(session, "refineText", "이전 입력");

			session.applyRefineText(blank);

			assertThat(session.getRefineText()).isEqualTo("이전 입력");
		}

		@Test
		@DisplayName("AC-B10 연속 두 번 호출하면 마지막 값이다(누적하지 않는다)")
		void lastValueWins() {
			SessionCondition session = newSession();

			session.applyRefineText("A");
			session.applyRefineText("B");

			assertThat(session.getRefineText()).isEqualTo("B");
		}

		@Test
		@DisplayName("AC-B10 refineText 외 필드는 바뀌지 않는다")
		void touchesOnlyRefineText() {
			SessionCondition session = formSession();
			List<Object> before = valuesOf(session);

			session.applyRefineText("메모");

			List<Object> after = valuesOf(session);
			assertThat(after.subList(0, 17)).isEqualTo(before.subList(0, 17));
		}
	}

	// ---- toExtractedCondition

	@Nested
	@DisplayName("toExtractedCondition")
	class ToExtractedCondition {

		@Test
		@DisplayName("AC-B11 create 만 한 새 엔티티는 ExtractedConditionDto.empty() 와 equals")
		void newEntityIsEmpty() {
			assertThat(newSession().toExtractedCondition()).isEqualTo(ExtractedConditionDto.empty());
		}

		@Test
		@DisplayName("AC-B11 applyForm 뒤에는 폼 6필드 값이 들어 있고 travelStyle·restLevel 은 null")
		void exposesFormValues() {
			ExtractedConditionDto condition = formSession().toExtractedCondition();

			assertThat(condition).isEqualTo(new ExtractedConditionDto(ParkName.NAEJANGSAN, "부모님",
					DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, WalkLevel.NORMAL, "한식", null, null));
		}

		@Test
		@DisplayName("AC-B11 applyQuickAnswers 뒤에는 칩 반영 값이 들어 있다")
		void exposesQuickAnswerValues() {
			SessionCondition session = formSession();

			session.applyQuickAnswers(List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.REST_OFTEN));

			assertThat(session.toExtractedCondition()).isEqualTo(new ExtractedConditionDto(ParkName.NAEJANGSAN, "부모님",
					DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, WalkLevel.NORMAL, "한식", "사진 위주",
					RestLevel.OFTEN));
		}

		@Test
		@DisplayName("AC-B11 8필드가 모두 엔티티 getter 값과 같다")
		void matchesGettersForAllEightFields() {
			SessionCondition session = newSession();
			for (ConditionFieldCase field : ConditionFieldCase.ALL) {
				arrange(session, field.field(), field.second());
			}

			assertThat(session.toExtractedCondition()).isEqualTo(ConditionFieldCase.allSecond());
		}

		@Test
		@DisplayName("AC-B11 엔티티에 공백 문자열이 있어도 가공 없이 그대로 내보낸다")
		void doesNotNormalizeValues() {
			SessionCondition session = newSession();
			arrange(session, "companion", "  ");

			assertThat(session.toExtractedCondition().companion()).isEqualTo("  ");
		}
	}

	// ---- 구조·회귀

	@Nested
	@DisplayName("구조·회귀")
	class Structure {

		@Test
		@DisplayName("AC-B12 set 으로 시작하는 public 메서드가 없다 (session AC-G5 유지)")
		void hasNoPublicSetter() {
			List<String> setters = Arrays.stream(SessionCondition.class.getDeclaredMethods())
					.filter(m -> Modifier.isPublic(m.getModifiers())).map(Method::getName)
					.filter(name -> name.startsWith("set")).toList();

			assertThat(setters).isEmpty();
		}

		@Test
		@DisplayName("AC-B12 getter 를 뺀 public 메서드는 applyForm + 새 메서드 네 개뿐이다")
		void publicMethodsAreTheDomainMethods() {
			Set<String> names = Arrays.stream(SessionCondition.class.getDeclaredMethods())
					.filter(m -> Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers()))
					.map(Method::getName).filter(name -> !name.startsWith("get"))
					.collect(Collectors.toCollection(TreeSet::new));

			assertThat(names).containsExactly("applyExtracted", "applyForm", "applyQuickAnswers", "applyRefineText",
					"toExtractedCondition");
		}

		@Test
		@DisplayName("AC-B12 applyForm 은 여전히 travelStyle·restLevel·refineText 를 건드리지 않는다 (session AC-G3 유지)")
		void applyFormStillPreservesRefinedValues() {
			SessionCondition session = newSession();
			arrange(session, "travelStyle", "사진 위주");
			arrange(session, "restLevel", RestLevel.OFTEN);
			arrange(session, "refineText", "메모");

			session.applyForm(fullRequest(1L), theme);

			assertThat(session.getTravelStyle()).isEqualTo("사진 위주");
			assertThat(session.getRestLevel()).isEqualTo(RestLevel.OFTEN);
			assertThat(session.getRefineText()).isEqualTo("메모");
		}
	}
}
