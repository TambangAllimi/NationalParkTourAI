package com.npjourney.user.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * UserProfile.applyPromotion 도메인 메서드(AC-MG-P10~P12, 단위). 태그는 추가만 하고 이동수단은 빈 칸일 때만 채운다.
 * 기존 값은 고치거나 지우거나 재정렬하지 않는다. 엔티티를 DB 없이 {@link UserProfile#create} 로 만든다.
 */
@DisplayName("UserProfile.applyPromotion (도메인 메서드 단위, DB 없음)")
class UserProfilePromotionTest {

	private static final String PHOTO = "사진 위주";
	private static final String NIGHT = "야경";

	private static UserProfile profile(String travelStyle, TransportType mobilityPref) {
		UserProfile profile = UserProfile.create(AppUser.createGuest("user-promotion"));
		profile.update(StaminaLevel.LIGHT, travelStyle, "한식", mobilityPref, "역사,문화");
		return profile;
	}

	// ---- P10 태그 추가·중복 없음 ----

	@ParameterizedTest(name = "[{index}] 기존 \"{0}\"")
	@NullAndEmptySource
	@ValueSource(strings = {"   ", "\t"})
	@DisplayName("AC-MG-P10 기존 travelStyle 이 null/빈/공백이면 태그를 콤마(공백 없음)로 이은 문자열로 시작하고 true")
	void startsFromBlankStyle(String existing) {
		UserProfile profile = profile(existing, null);

		boolean changed = profile.applyPromotion(List.of(PHOTO, NIGHT), null);

		assertThat(changed).isTrue();
		assertThat(profile.getTravelStyle()).isEqualTo("사진 위주,야경");
	}

	@Test
	@DisplayName("AC-MG-P10 기존 \"힐링\" + [사진 위주, 야경] → \"힐링,사진 위주,야경\"")
	void appendsMissingTagsAfterExistingOnes() {
		UserProfile profile = profile("힐링", null);

		boolean changed = profile.applyPromotion(List.of(PHOTO, NIGHT), null);

		assertThat(changed).isTrue();
		assertThat(profile.getTravelStyle()).isEqualTo("힐링,사진 위주,야경");
	}

	@Test
	@DisplayName("AC-MG-P10 이미 있는 태그는 추가하지 않는다: 공백이 낀 기존 \" 사진 위주 , 야경 \" 도 있는 것으로 보고 문자열이 변하지 않으며 false")
	void existingTagsWithPaddingAreNotDuplicated() {
		UserProfile profile = profile(" 사진 위주 , 야경 ", null);

		boolean changed = profile.applyPromotion(List.of(PHOTO, NIGHT), null);

		assertThat(changed).isFalse();
		assertThat(profile.getTravelStyle()).isEqualTo(" 사진 위주 , 야경 ");
	}

	@Test
	@DisplayName("AC-MG-P10 일부만 있으면 없는 태그만 뒤에 붙이고 기존 문자열은 표기·순서 그대로 보존한다")
	void onlyMissingTagsAreAppendedAndExistingTextIsPreserved() {
		UserProfile profile = profile(" 야경 ,힐링", null);

		boolean changed = profile.applyPromotion(List.of(PHOTO, NIGHT), null);

		assertThat(changed).isTrue();
		assertThat(profile.getTravelStyle()).isEqualTo(" 야경 ,힐링,사진 위주");
	}

	@Test
	@DisplayName("AC-MG-P10 비교는 대소문자를 구분하는 정확 일치다: 기존 Photo + 승격 photo → Photo,photo")
	void tagComparisonIsCaseSensitive() {
		UserProfile profile = profile("Photo", null);

		boolean changed = profile.applyPromotion(List.of("photo"), null);

		assertThat(changed).isTrue();
		assertThat(profile.getTravelStyle()).isEqualTo("Photo,photo");
	}

	@Test
	@DisplayName("AC-MG-P10 같은 호출을 반복해도 멱등이다: 두 번째는 false 이고 문자열이 그대로다")
	void applyingTwiceIsIdempotent() {
		UserProfile profile = profile("힐링", null);

		profile.applyPromotion(List.of(PHOTO), TransportType.PRIVATE_CAR);
		String afterFirst = profile.getTravelStyle();
		boolean secondChanged = profile.applyPromotion(List.of(PHOTO), TransportType.PRIVATE_CAR);

		assertThat(secondChanged).isFalse();
		assertThat(profile.getTravelStyle()).isEqualTo(afterFirst).isEqualTo("힐링,사진 위주");
	}

	@Test
	@DisplayName("AC-MG-P10 tags 가 null 이거나 비어 있으면 빈 목록으로 보고 travelStyle 은 그대로이며 false")
	void nullOrEmptyTagsLeaveStyleUntouched() {
		UserProfile withNull = profile("힐링", null);
		UserProfile withEmpty = profile(null, null);

		assertThat(withNull.applyPromotion(null, null)).isFalse();
		assertThat(withEmpty.applyPromotion(List.of(), null)).isFalse();

		assertThat(withNull.getTravelStyle()).isEqualTo("힐링");
		assertThat(withEmpty.getTravelStyle()).isNull();
	}

	// ---- P11 이동수단은 빈 칸일 때만 ----

	@Test
	@DisplayName("AC-MG-P11 mobilityPref 가 null 이면 채우고 true")
	void fillsEmptyMobilityPref() {
		UserProfile profile = profile("힐링", null);

		boolean changed = profile.applyPromotion(List.of(), TransportType.PRIVATE_CAR);

		assertThat(changed).isTrue();
		assertThat(profile.getMobilityPref()).isEqualTo(TransportType.PRIVATE_CAR);
		assertThat(profile.getTravelStyle()).isEqualTo("힐링");
	}

	@Test
	@DisplayName("AC-MG-P11 이미 다른 값이 있으면 덮어쓰지 않는다: 대중교통 + 자차 승격 → 대중교통 그대로, false")
	void doesNotOverwriteADifferentValue() {
		UserProfile profile = profile("힐링", TransportType.PUBLIC_TRANSPORT);

		boolean changed = profile.applyPromotion(List.of(), TransportType.PRIVATE_CAR);

		assertThat(changed).isFalse();
		assertThat(profile.getMobilityPref()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
	}

	@Test
	@DisplayName("AC-MG-P11 이미 같은 값이 있어도 불변이고 false")
	void sameValueIsUnchanged() {
		UserProfile profile = profile("힐링", TransportType.PRIVATE_CAR);

		boolean changed = profile.applyPromotion(List.of(), TransportType.PRIVATE_CAR);

		assertThat(changed).isFalse();
		assertThat(profile.getMobilityPref()).isEqualTo(TransportType.PRIVATE_CAR);
	}

	@Test
	@DisplayName("AC-MG-P11 인자 mobilityPref 가 null 이면 기존 값(null 포함)을 건드리지 않는다")
	void nullArgumentLeavesMobilityUntouched() {
		UserProfile empty = profile("힐링", null);
		UserProfile filled = profile("힐링", TransportType.PUBLIC_TRANSPORT);

		assertThat(empty.applyPromotion(List.of(), null)).isFalse();
		assertThat(filled.applyPromotion(List.of(), null)).isFalse();

		assertThat(empty.getMobilityPref()).isNull();
		assertThat(filled.getMobilityPref()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
	}

	// ---- P12 범위·반환값 ----

	@Test
	@DisplayName("AC-MG-P12 staminaLevel·foodPref·interests·userId 는 바뀌지 않는다")
	void otherFieldsAreUntouched() {
		UserProfile profile = profile("힐링", null);
		AppUser user = profile.getUser();
		String userIdBefore = profile.getUserId();

		profile.applyPromotion(List.of(PHOTO), TransportType.PRIVATE_CAR);

		assertThat(profile.getStaminaLevel()).isEqualTo(StaminaLevel.LIGHT);
		assertThat(profile.getFoodPref()).isEqualTo("한식");
		assertThat(profile.getInterests()).isEqualTo("역사,문화");
		assertThat(profile.getUser()).isSameAs(user);
		assertThat(profile.getUserId()).isEqualTo(userIdBefore);
	}

	@Test
	@DisplayName("AC-MG-P12 반환값은 하나라도 바뀌었을 때만 true 다: 태그만 / 이동수단만 / 둘 다 / 아무것도")
	void returnsTrueOnlyWhenSomethingChanged() {
		assertThat(profile("힐링", TransportType.PRIVATE_CAR).applyPromotion(List.of(PHOTO), TransportType.PRIVATE_CAR))
				.as("태그만 바뀜").isTrue();
		assertThat(profile(PHOTO, null).applyPromotion(List.of(PHOTO), TransportType.PRIVATE_CAR))
				.as("이동수단만 바뀜").isTrue();
		assertThat(profile(null, null).applyPromotion(List.of(PHOTO), TransportType.PRIVATE_CAR))
				.as("둘 다 바뀜").isTrue();
		assertThat(profile(PHOTO, TransportType.PRIVATE_CAR).applyPromotion(List.of(PHOTO), TransportType.PRIVATE_CAR))
				.as("아무것도 안 바뀜").isFalse();
	}

	@Test
	@DisplayName("AC-MG-P12 기존 update(5필드)는 승격 전후에도 그대로 동작한다(전체 교체)")
	void updateStillReplacesEverything() {
		UserProfile profile = profile("힐링", null);
		profile.applyPromotion(List.of(PHOTO), TransportType.PRIVATE_CAR);

		profile.update(StaminaLevel.ACTIVE, null, null, null, null);

		assertThat(profile.getStaminaLevel()).isEqualTo(StaminaLevel.ACTIVE);
		assertThat(profile.getTravelStyle()).isNull();
		assertThat(profile.getFoodPref()).isNull();
		assertThat(profile.getMobilityPref()).isNull();
		assertThat(profile.getInterests()).isNull();
	}

	@Test
	@DisplayName("AC-MG-P12 UserProfile 에 set 으로 시작하는 public 메서드가 없다(도메인 메서드로만 상태를 바꾼다)")
	void hasNoPublicSetters() {
		List<String> setters = Arrays.stream(UserProfile.class.getDeclaredMethods())
				.filter(method -> Modifier.isPublic(method.getModifiers())).map(Method::getName)
				.filter(name -> name.startsWith("set")).toList();

		assertThat(setters).isEmpty();
	}
}
