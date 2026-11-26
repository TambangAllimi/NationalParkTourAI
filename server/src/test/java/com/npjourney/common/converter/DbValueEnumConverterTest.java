package com.npjourney.common.converter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DbValueEnum;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.SlopeType;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.enums.Difficulty;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("DB 값 enum 변환기")
class DbValueEnumConverterTest {

	record ConverterCase(AbstractDbValueConverter<?> converter, Class<? extends Enum<?>> type) {
		@Override
		public String toString() {
			return type.getSimpleName();
		}
	}

	static Stream<ConverterCase> converters() {
		return Stream.of(
				new ConverterCase(new ParkNameConverter(), ParkName.class),
				new ConverterCase(new RegionNameConverter(), RegionName.class),
				new ConverterCase(new TransportTypeConverter(), TransportType.class),
				new ConverterCase(new WalkLevelConverter(), WalkLevel.class),
				new ConverterCase(new DifficultyConverter(), Difficulty.class),
				new ConverterCase(new PlaceCategoryConverter(), PlaceCategory.class),
				new ConverterCase(new JourneyStatusConverter(), JourneyStatus.class),
				new ConverterCase(new DataSourceConverter(), DataSource.class),
				new ConverterCase(new StaminaLevelConverter(), StaminaLevel.class),
				new ConverterCase(new DurationTypeConverter(), DurationType.class),
				new ConverterCase(new SlopeTypeConverter(), SlopeType.class),
				new ConverterCase(new PoiCategoryConverter(), PoiCategory.class),
				new ConverterCase(new PlaceTypeConverter(), PlaceType.class),
				new ConverterCase(new AddedViaConverter(), AddedVia.class),
				new ConverterCase(new EditTypeConverter(), EditType.class),
				new ConverterCase(new MatchStatusConverter(), MatchStatus.class),
				new ConverterCase(new RestLevelConverter(), RestLevel.class),
				new ConverterCase(new ReasonStatusConverter(), ReasonStatus.class));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("converters")
	@DisplayName("모든 상수가 DB 값으로 변환되고 다시 원래 상수로 돌아온다")
	@SuppressWarnings({"unchecked", "rawtypes"})
	void roundTrip(ConverterCase testCase) {
		AbstractDbValueConverter converter = testCase.converter();
		for (Enum<?> constant : testCase.type().getEnumConstants()) {
			String dbValue = converter.convertToDatabaseColumn(constant);
			assertThat(dbValue).isEqualTo(((DbValueEnum) constant).dbValue());
			assertThat(converter.convertToEntityAttribute(dbValue)).isEqualTo(constant);
		}
	}

	@Test
	@DisplayName("DB 에 저장되는 enum 18개가 모두 변환기 검증 대상에 포함된다")
	void allDbEnumsCovered() {
		assertThat(converters().map(ConverterCase::type)).hasSize(18).doesNotHaveDuplicates();
	}

	@Test
	@DisplayName("null 은 null 로 변환된다")
	void nullStaysNull() {
		ParkNameConverter converter = new ParkNameConverter();

		assertThat(converter.convertToDatabaseColumn(null)).isNull();
		assertThat(converter.convertToEntityAttribute(null)).isNull();
	}

	@Test
	@DisplayName("정의되지 않은 DB 값은 예외를 던진다")
	void unknownValueThrows() {
		ParkNameConverter converter = new ParkNameConverter();

		assertThatThrownBy(() -> converter.convertToEntityAttribute("설악산"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("한글 DB 값이 스키마의 CHECK 값과 일치한다")
	void dbValuesMatchSchema() {
		assertThat(ParkName.NAEJANGSAN.dbValue()).isEqualTo("내장산");
		assertThat(TransportType.PUBLIC_TRANSPORT.dbValue()).isEqualTo("대중교통");
		assertThat(DataSource.PLAN_B_TEAM.dbValue()).isEqualTo("PLAN_B_팀조사");
		assertThat(JourneyStatus.IN_PROGRESS.dbValue()).isEqualTo("진행중");
	}

	@Test
	@DisplayName("단체버스는 v6 에서 제거되어 이동수단에 없다")
	void groupBusRemoved() {
		List<String> values = Stream.of(TransportType.values()).map(TransportType::dbValue).toList();

		assertThat(values).containsExactlyInAnyOrder("자차", "대중교통");
	}

	@Test
	@DisplayName("보행 선호는 그 이하의 난이도만 허용한다")
	void walkLevelAllowedDifficulties() {
		assertThat(WalkLevel.EASY.allowedDifficulties()).containsExactly(Difficulty.EASY);
		assertThat(WalkLevel.NORMAL.allowedDifficulties()).containsExactly(Difficulty.EASY, Difficulty.NORMAL);
		assertThat(WalkLevel.HARD.allowedDifficulties()).hasSize(3);
	}

	@Test
	@DisplayName("Journey 상태는 한 단계씩 앞으로만 바뀐다")
	void journeyStatusTransition() {
		assertThat(JourneyStatus.PLANNING.canChangeTo(JourneyStatus.IN_PROGRESS)).isTrue();
		assertThat(JourneyStatus.PLANNING.canChangeTo(JourneyStatus.COMPLETED)).isFalse();
		assertThat(JourneyStatus.COMPLETED.canChangeTo(JourneyStatus.PLANNING)).isFalse();
	}

	@Test
	@DisplayName("공식 데이터가 가장 높은 우선순위를 가진다")
	void dataSourcePriority() {
		assertThat(DataSource.PLAN_A_OFFICIAL.priority()).isLessThan(DataSource.PLAN_B_PUBLIC.priority());
		assertThat(DataSource.PLAN_B_PUBLIC.priority()).isLessThan(DataSource.PLAN_B_TEAM.priority());
	}

	@Test
	@DisplayName("POI 카테고리는 일정 카테고리로 변환된다")
	void placeCategoryFromPoi() {
		for (PoiCategory poi : PoiCategory.values()) {
			assertThat(PlaceCategory.from(poi).dbValue()).isEqualTo(poi.dbValue());
		}
	}
}
