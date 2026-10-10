package com.npjourney.session.support;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.session.entity.SessionCondition;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;

/**
 * Step A 8필드를 한 필드씩 다루기 위한 파라미터 테스트용 케이스. 병합 정책 단위 테스트와 SessionCondition 도메인 메서드 단위 테스트가
 * 같은 8필드 목록을 쓰도록 한 곳에 둔다.
 *
 * @param field 레코드 컴포넌트 이름(= 엔티티 필드 이름)
 * @param only 해당 필드만 값이 있고 나머지는 null 인 ExtractedConditionDto 를 만든다
 * @param first 값 A (enum 또는 String)
 * @param second A 와 다른 값 B
 * @param getter 엔티티의 공개 getter
 */
public record ConditionFieldCase(String field, Function<Object, ExtractedConditionDto> only, Object first,
		Object second, Function<SessionCondition, Object> getter) {

	/** 선언 순서(region, companion, durationType, transport, maxWalkLevel, foodPref, travelStyle, restLevel). */
	public static final List<ConditionFieldCase> ALL = List.of(
			new ConditionFieldCase("region",
					v -> new ExtractedConditionDto((ParkName) v, null, null, null, null, null, null, null),
					ParkName.NAEJANGSAN, ParkName.DEOGYUSAN, SessionCondition::getRegion),
			new ConditionFieldCase("companion",
					v -> new ExtractedConditionDto(null, (String) v, null, null, null, null, null, null),
					"부모님", "친구", SessionCondition::getCompanion),
			new ConditionFieldCase("durationType",
					v -> new ExtractedConditionDto(null, null, (DurationType) v, null, null, null, null, null),
					DurationType.DAY_TRIP, DurationType.ONE_NIGHT, SessionCondition::getDurationType),
			new ConditionFieldCase("transport",
					v -> new ExtractedConditionDto(null, null, null, (TransportType) v, null, null, null, null),
					TransportType.PRIVATE_CAR, TransportType.PUBLIC_TRANSPORT, SessionCondition::getTransport),
			new ConditionFieldCase("maxWalkLevel",
					v -> new ExtractedConditionDto(null, null, null, null, (WalkLevel) v, null, null, null),
					WalkLevel.NORMAL, WalkLevel.HARD, SessionCondition::getMaxWalkLevel),
			new ConditionFieldCase("foodPref",
					v -> new ExtractedConditionDto(null, null, null, null, null, (String) v, null, null),
					"한식", "중식", SessionCondition::getFoodPref),
			new ConditionFieldCase("travelStyle",
					v -> new ExtractedConditionDto(null, null, null, null, null, null, (String) v, null),
					"사진 위주", "야경", SessionCondition::getTravelStyle),
			new ConditionFieldCase("restLevel",
					v -> new ExtractedConditionDto(null, null, null, null, null, null, null, (RestLevel) v),
					RestLevel.BASIC, RestLevel.OFTEN, SessionCondition::getRestLevel));

	public boolean isStringField() {
		return first instanceof String;
	}

	public ExtractedConditionDto onlyFirst() {
		return only.apply(first);
	}

	public ExtractedConditionDto onlySecond() {
		return only.apply(second);
	}

	/** 충돌 payload 에 들어가는 문자열 표현(enum 은 name()). */
	public static String display(Object value) {
		return value instanceof Enum<?> e ? e.name() : (String) value;
	}

	/** {@code @MethodSource} 용: 8필드 전부. */
	public static Stream<Arguments> all() {
		return ALL.stream().map(c -> Arguments.of(c.field(), c));
	}

	/** {@code @MethodSource} 용: 문자열 필드 3개(companion, foodPref, travelStyle). */
	public static Stream<Arguments> stringFields() {
		return ALL.stream().filter(ConditionFieldCase::isStringField).map(c -> Arguments.of(c.field(), c));
	}

	/** {@code @MethodSource} 용: enum 필드 5개(region, durationType, transport, maxWalkLevel, restLevel). */
	public static Stream<Arguments> enumFields() {
		return ALL.stream().filter(c -> !c.isStringField()).map(c -> Arguments.of(c.field(), c));
	}

	/** 8필드가 모두 값 A 인 ExtractedConditionDto. */
	public static ExtractedConditionDto allFirst() {
		return new ExtractedConditionDto(ParkName.NAEJANGSAN, "부모님", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, "한식", "사진 위주", RestLevel.BASIC);
	}

	/** 8필드가 모두 값 B 인 ExtractedConditionDto(allFirst 와 모든 필드가 다르다). */
	public static ExtractedConditionDto allSecond() {
		return new ExtractedConditionDto(ParkName.DEOGYUSAN, "친구", DurationType.ONE_NIGHT,
				TransportType.PUBLIC_TRANSPORT, WalkLevel.HARD, "중식", "야경", RestLevel.OFTEN);
	}
}
