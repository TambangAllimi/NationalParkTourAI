package com.npjourney.pipeline.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("TravelTimeMatrix: 좌표 키 불변 행렬")
class TravelTimeMatrixTest {

	private static final GeoPointDto A = new GeoPointDto(1.0, 2.0);
	private static final GeoPointDto B = new GeoPointDto(3.0, 4.0);
	private static final GeoPointDto C = new GeoPointDto(5.0, 6.0);
	private static final RouteResultDto FIRST = new RouteResultDto(10, 5000, false);
	private static final RouteResultDto SECOND = new RouteResultDto(20, 9000, true);

	// ---- AC-A3: 불변성 (생성자 경유, 뼈대 단계에서도 만들 수 있다) ----

	@Test
	@DisplayName("AC-A3: 행렬을 만든 뒤 원본 Map 을 바꿔도 행렬은 변하지 않는다")
	void matrixIsDefensivelyCopiedFromSourceMap() {
		Map<Leg, RouteResultDto> source = new HashMap<>();
		source.put(new Leg(A, B), FIRST);
		TravelTimeMatrix matrix = new TravelTimeMatrix(source);

		source.put(new Leg(B, A), SECOND);
		source.remove(new Leg(A, B));

		assertThat(matrix.legs()).containsOnlyKeys(new Leg(A, B));
	}

	@Test
	@DisplayName("AC-A3: legs() 로 얻은 맵을 수정하면 UnsupportedOperationException")
	void legsMapIsUnmodifiable() {
		TravelTimeMatrix matrix = new TravelTimeMatrix(new HashMap<>(Map.of(new Leg(A, B), FIRST)));

		assertThatThrownBy(() -> matrix.legs().put(new Leg(B, A), SECOND))
				.isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> matrix.legs().remove(new Leg(A, B)))
				.isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> matrix.legs().clear())
				.isInstanceOf(UnsupportedOperationException.class);
	}

	// ---- AC-B1: 생성자·Leg 의 필수값 ----

	static Stream<Arguments> nullConstructionCases() {
		Map<Leg, RouteResultDto> nullKey = new HashMap<>();
		nullKey.put(null, FIRST);
		Map<Leg, RouteResultDto> nullValue = new HashMap<>();
		nullValue.put(new Leg(A, B), null);
		return Stream.of(
				Arguments.of("legs 맵", (Executable) () -> new TravelTimeMatrix(null)),
				Arguments.of("맵의 null 키", (Executable) () -> new TravelTimeMatrix(nullKey)),
				Arguments.of("맵의 null 값", (Executable) () -> new TravelTimeMatrix(nullValue)),
				Arguments.of("Leg.from", (Executable) () -> new Leg(null, B)),
				Arguments.of("Leg.to", (Executable) () -> new Leg(A, null)));
	}

	@ParameterizedTest(name = "AC-B1/D7: {0} 이 null 이면 NullPointerException")
	@MethodSource("nullConstructionCases")
	void nullConstructionIsRejected(String target, Executable construct) {
		assertThatThrownBy(construct::execute).isInstanceOf(NullPointerException.class);
	}

	// ---- AC-D: 동작 ----

	@Test
	@DisplayName("AC-D1: empty() 의 size 는 0 이다")
	void emptyMatrixHasNoLegs() {
		assertThat(TravelTimeMatrix.empty().size()).isZero();
	}

	@Test
	@DisplayName("AC-D2: with 로 넣은 구간을 get 으로 조회할 수 있다")
	void getReturnsLegAddedByWith() {
		TravelTimeMatrix matrix = TravelTimeMatrix.empty().with(A, B, FIRST);

		assertThat(matrix.get(A, B)).contains(FIRST);
	}

	@Test
	@DisplayName("AC-D2: with 후 size 는 1 이다")
	void sizeIsOneAfterFirstWith() {
		TravelTimeMatrix matrix = TravelTimeMatrix.empty().with(A, B, FIRST);

		assertThat(matrix.size()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-D3: with 는 새 인스턴스를 돌려준다")
	void withReturnsNewInstance() {
		TravelTimeMatrix original = TravelTimeMatrix.empty();

		TravelTimeMatrix updated = original.with(A, B, FIRST);

		assertThat(updated).isNotSameAs(original);
	}

	@Test
	@DisplayName("AC-D3: with 는 원본을 바꾸지 않는다 (size 불변)")
	void withDoesNotChangeOriginalSize() {
		TravelTimeMatrix original = TravelTimeMatrix.empty();

		original.with(A, B, FIRST);

		assertThat(original.size()).isZero();
	}

	@Test
	@DisplayName("AC-D3: with 는 원본을 바꾸지 않는다 (원본 get 은 empty)")
	void withDoesNotChangeOriginalLookup() {
		TravelTimeMatrix original = TravelTimeMatrix.empty();

		original.with(A, B, FIRST);

		assertThat(original.get(A, B)).isEmpty();
	}

	@Test
	@DisplayName("AC-D4: 존재하지 않는 구간 get 은 Optional.empty")
	void getMissingLegIsEmpty() {
		TravelTimeMatrix matrix = TravelTimeMatrix.empty().with(A, B, FIRST);

		assertThat(matrix.get(A, C)).isEmpty();
	}

	@Test
	@DisplayName("AC-D4: 방향이 반대(b→a)면 empty 다 (대칭 가정 없음)")
	void reverseDirectionIsNotAssumed() {
		TravelTimeMatrix matrix = TravelTimeMatrix.empty().with(A, B, FIRST);

		assertThat(matrix.get(B, A)).isEmpty();
	}

	@Test
	@DisplayName("AC-D5: 같은 구간에 with 두 번이면 마지막 값이 조회된다")
	void secondWithOverwritesFirstValue() {
		TravelTimeMatrix matrix = TravelTimeMatrix.empty().with(A, B, FIRST).with(A, B, SECOND);

		assertThat(matrix.get(A, B)).contains(SECOND);
	}

	@Test
	@DisplayName("AC-D5: 같은 구간에 with 두 번이어도 size 는 그대로다")
	void secondWithKeepsSize() {
		TravelTimeMatrix matrix = TravelTimeMatrix.empty().with(A, B, FIRST).with(A, B, SECOND);

		assertThat(matrix.size()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-D6: 같은 좌표 값의 다른 인스턴스로도 같은 노드로 조회된다")
	void equalCoordinatesAreTheSameNode() {
		TravelTimeMatrix matrix = TravelTimeMatrix.empty()
				.with(new GeoPointDto(1.0, 2.0), new GeoPointDto(3.0, 4.0), FIRST);

		assertThat(matrix.get(new GeoPointDto(1.0, 2.0), new GeoPointDto(3.0, 4.0))).contains(FIRST);
	}

	static Stream<Arguments> nullArgumentCases() {
		return Stream.of(
				Arguments.of("with.from", (Executable) () -> TravelTimeMatrix.empty().with(null, B, FIRST)),
				Arguments.of("with.to", (Executable) () -> TravelTimeMatrix.empty().with(A, null, FIRST)),
				Arguments.of("with.result", (Executable) () -> TravelTimeMatrix.empty().with(A, B, null)),
				Arguments.of("get.from", (Executable) () -> TravelTimeMatrix.empty().get(null, B)),
				Arguments.of("get.to", (Executable) () -> TravelTimeMatrix.empty().get(A, null)));
	}

	@ParameterizedTest(name = "AC-D7: {0} 인자가 null 이면 NullPointerException")
	@MethodSource("nullArgumentCases")
	void nullArgumentIsRejected(String argument, Executable call) {
		assertThatThrownBy(call::execute).isInstanceOf(NullPointerException.class);
	}
}
