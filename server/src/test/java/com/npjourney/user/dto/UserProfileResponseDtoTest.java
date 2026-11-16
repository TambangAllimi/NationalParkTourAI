package com.npjourney.user.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@DisplayName("UserProfileResponseDto.from / empty 단위 테스트 (AC-I10)")
class UserProfileResponseDtoTest {

	private static final OffsetDateTime UPDATED_AT = OffsetDateTime.parse("2026-10-09T10:30:00+09:00");

	@Test
	@DisplayName("AC-I10 from 은 엔티티의 userId 와 5필드, updatedAt 을 그대로 옮긴다")
	void mapsEntity() {
		UserProfile profile = UserProfile.create(AppUser.createGuest("user-a"));
		profile.update(StaminaLevel.LIGHT, "힐링,사진", "한식", TransportType.PRIVATE_CAR, "역사,문화,사진");
		ReflectionTestUtils.setField(profile, "userId", "user-a");
		ReflectionTestUtils.setField(profile, "updatedAt", UPDATED_AT);

		UserProfileResponseDto dto = UserProfileResponseDto.from(profile);

		assertThat(dto).isEqualTo(new UserProfileResponseDto("user-a", StaminaLevel.LIGHT, "힐링,사진", "한식",
				TransportType.PRIVATE_CAR, "역사,문화,사진", UPDATED_AT));
	}

	@Test
	@DisplayName("AC-I8 일부 필드만 값이 있으면 나머지는 null 로 옮긴다")
	void mapsPartialProfile() {
		UserProfile profile = UserProfile.create(AppUser.createGuest("user-a"));
		profile.update(StaminaLevel.ACTIVE, null, null, null, null);
		ReflectionTestUtils.setField(profile, "userId", "user-a");
		ReflectionTestUtils.setField(profile, "updatedAt", UPDATED_AT);

		UserProfileResponseDto dto = UserProfileResponseDto.from(profile);

		assertThat(dto.staminaLevel()).isEqualTo(StaminaLevel.ACTIVE);
		assertThat(dto.travelStyle()).isNull();
		assertThat(dto.foodPref()).isNull();
		assertThat(dto.mobilityPref()).isNull();
		assertThat(dto.interests()).isNull();
		assertThat(dto.userId()).isEqualTo("user-a");
	}

	@Test
	@DisplayName("AC-I2·I10 empty 는 userId 를 포함한 7필드가 모두 null 이다")
	void emptyIsAllNull() {
		UserProfileResponseDto empty = UserProfileResponseDto.empty();

		assertThat(empty).isEqualTo(new UserProfileResponseDto(null, null, null, null, null, null, null));
		assertThat(empty).hasAllNullFieldsOrProperties();
	}

	@Test
	@DisplayName("empty 는 호출마다 값이 같다(불변 record)")
	void emptyIsStable() {
		assertThat(UserProfileResponseDto.empty()).isEqualTo(UserProfileResponseDto.empty());
	}
}
