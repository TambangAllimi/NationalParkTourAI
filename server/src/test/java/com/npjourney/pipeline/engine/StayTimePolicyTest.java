package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.pointOf;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("StayTimePolicy.stayMinOf (AC-P1~P4)")
class StayTimePolicyTest {

	private final StayTimePolicy policy = new StayTimePolicy(StayTimeProperties.defaults());

	private static PlaceCandidateDto candidate(
			PlaceType placeType, PlaceCategory category, Integer stayMin, Integer durationMin) {
		return new PlaceCandidateDto(placeType, 1L, "장소", category, pointOf(1L),
				null, null, stayMin, null, durationMin, null, 0.5);
	}

	// ---- AC-P1 ----

	@Test
	@DisplayName("AC-P1: 코스에 stayMin=45, durationMin=90 이면 stayMin 45 가 우선")
	void stayMinWinsOverDurationMin() {
		assertThat(policy.stayMinOf(candidate(PlaceType.PARK_COURSE, PlaceCategory.TRAIL, 45, 90))).isEqualTo(45);
	}

	@Test
	@DisplayName("AC-P1: FOOD 에 stayMin=50 이면 50")
	void stayMinWinsOverCategoryDefault() {
		assertThat(policy.stayMinOf(candidate(PlaceType.LOCAL_POI, PlaceCategory.FOOD, 50, null))).isEqualTo(50);
	}

	// ---- AC-P2 ----

	@Test
	@DisplayName("AC-P2: stayMin=null, durationMin=90 이면 90")
	void durationMinUsedWhenStayMinMissing() {
		assertThat(policy.stayMinOf(candidate(PlaceType.PARK_COURSE, PlaceCategory.TRAIL, null, 90))).isEqualTo(90);
	}

	// ---- AC-P3 ----

	@ParameterizedTest(name = "AC-P3: {0} 에 stayMin·durationMin 이 모두 null 이면 기본값 {1}")
	@CsvSource({"TRAIL, 120", "FOOD, 60", "SIGHTSEEING, 60", "EXPERIENCE, 90", "COMMERCIAL, 40", "LODGING, 0"})
	void categoryDefaultUsedWhenBothMissing(PlaceCategory category, int expected) {
		assertThat(policy.stayMinOf(candidate(PlaceType.LOCAL_POI, category, null, null))).isEqualTo(expected);
	}

	// ---- AC-P4 ----

	@Test
	@DisplayName("AC-P4: stayMin=-5, durationMin=70 이면 음수를 무시하고 70")
	void negativeStayMinIsIgnored() {
		assertThat(policy.stayMinOf(candidate(PlaceType.PARK_COURSE, PlaceCategory.TRAIL, -5, 70))).isEqualTo(70);
	}

	@Test
	@DisplayName("AC-P4: stayMin=-5, durationMin=-1 이면 카테고리 기본값(TRAIL 120)")
	void bothNegativeFallBackToDefault() {
		assertThat(policy.stayMinOf(candidate(PlaceType.PARK_COURSE, PlaceCategory.TRAIL, -5, -1))).isEqualTo(120);
	}

	@Test
	@DisplayName("AC-P4: stayMin=0 은 유효한 값이라 0 (durationMin 이 있어도)")
	void zeroStayMinIsValid() {
		assertThat(policy.stayMinOf(candidate(PlaceType.PARK_COURSE, PlaceCategory.TRAIL, 0, 90))).isZero();
	}

	@Test
	@DisplayName("AC-P4: stayMin=null, durationMin=0 도 유효한 값이라 0")
	void zeroDurationMinIsValid() {
		assertThat(policy.stayMinOf(candidate(PlaceType.PARK_COURSE, PlaceCategory.TRAIL, null, 0))).isZero();
	}
}
