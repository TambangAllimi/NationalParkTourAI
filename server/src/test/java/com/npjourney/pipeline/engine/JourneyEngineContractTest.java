package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Input;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static com.npjourney.pipeline.engine.EngineFixtures.without;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JourneyEngine 계약 위반·범위 밖 입력 (AC-X1~X5, AC-L1~L2)")
class JourneyEngineContractTest {

	private static final GeoPointDto OTHER_RETURN_POINT = new GeoPointDto(36.0, 128.0);

	private static PlanInputDto b0InputWith(
			GeoPointDto returnPoint, Integer restMin, TransportType transport, WalkLevel walkLevel,
			StaminaLevel staminaLevel, String companion, List<TimelineSlotDto> lockedItems) {
		return new PlanInputDto(b0Candidates(), O, START, END, returnPoint, restMin,
				transport, walkLevel, staminaLevel, companion, lockedItems);
	}

	// ---- AC-X1 ----

	@Test
	@DisplayName("AC-X1: 후보가 있는데 빈 행렬이면 IllegalStateException(BusinessException 아님)")
	void emptyMatrixWithCandidatesFails() {
		assertThatThrownBy(() -> engine().plan(b0Input(END), TravelTimeMatrix.empty()))
				.isInstanceOf(IllegalStateException.class)
				.isNotInstanceOf(BusinessException.class);
	}

	// ---- AC-X2 ----

	@Test
	@DisplayName("AC-X2: 출발 구간(O→T1) 누락 → IllegalStateException, 메시지에 '출발지' 포함·출발지 좌표 미포함")
	void missingOriginLegFailsWithoutCoordinates() {
		TravelTimeMatrix matrix = without(b0Matrix(), O, t1().point());

		assertThatThrownBy(() -> engine().plan(b0Input(END), matrix))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("출발지")
				.hasMessageNotContaining("35.0")
				.hasMessageNotContaining("127.0");
	}

	// ---- AC-X3 ----

	@Test
	@DisplayName("AC-X3: 귀가 구간(S1→O) 누락 → IllegalStateException, 메시지에 '귀가지' 포함")
	void missingReturnLegFails() {
		TravelTimeMatrix matrix = without(b0Matrix(), s1().point(), O);

		assertThatThrownBy(() -> engine().plan(b0Input(END), matrix))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("귀가지");
	}

	// ---- AC-X4 ----

	@Test
	@DisplayName("AC-X4: returnPoint ≠ origin 이고 행렬이 origin 기준이면 IllegalStateException")
	void returnPointDifferentFromOriginFails() {
		PlanInputDto input = b0InputWith(OTHER_RETURN_POINT, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL,
				null, null, null);

		assertThatThrownBy(() -> engine().plan(input, b0Matrix()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("귀가지");
	}

	// ---- AC-X5 ----

	@Test
	@DisplayName("AC-X5: input 이 null 이면 NullPointerException")
	void nullInputIsRejected() {
		assertThatThrownBy(() -> engine().plan(null, b0Matrix())).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-X5: matrix 가 null 이면 NullPointerException")
	void nullMatrixIsRejected() {
		assertThatThrownBy(() -> engine().plan(b0Input(END), null)).isInstanceOf(NullPointerException.class);
	}

	// ---- AC-L1 ----

	@Test
	@DisplayName("AC-L1: lockedItems 에 슬롯 1개가 있어도 lockedItems=[] 일 때와 equals")
	void lockedItemsAreIgnored() {
		TimelineSlotDto locked = new TimelineSlotDto(1, PlaceType.LOCAL_POI, 999L, "고정", PlaceCategory.FOOD,
				new GeoPointDto(35.5, 127.5), START, START.plusHours(1), 60, null, false, null, null);
		PlanInputDto withLocked = b0InputWith(null, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL,
				null, null, List.of(locked));
		PlanInputDto withoutLocked = b0InputWith(null, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL,
				null, null, List.of());

		TimelineDto expected = engine().plan(withoutLocked, b0Matrix());

		assertThat(expected.slots()).hasSize(3);
		assertThat(engine().plan(withLocked, b0Matrix())).isEqualTo(expected);
	}

	// ---- AC-L2 ----

	@Test
	@DisplayName("AC-L2: staminaLevel·restMin·companion·walkLevel·transport 를 바꿔도 결과 equals")
	void outOfScopeFieldsAreIgnored() {
		PlanInputDto baseline = b0InputWith(null, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL,
				null, null, null);
		PlanInputDto changed = b0InputWith(null, 30, TransportType.PUBLIC_TRANSPORT, WalkLevel.HARD,
				StaminaLevel.LIGHT, "가족", null);

		TimelineDto expected = engine().plan(baseline, b0Matrix());

		assertThat(expected.slots()).hasSize(3);
		assertThat(engine().plan(changed, b0Matrix())).isEqualTo(expected);
	}
}
