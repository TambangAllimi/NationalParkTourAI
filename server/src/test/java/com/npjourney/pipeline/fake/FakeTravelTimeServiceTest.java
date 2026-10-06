package com.npjourney.pipeline.fake;

import static com.npjourney.pipeline.contract.PortContractAssertions.assertMatrixComplete;
import static com.npjourney.pipeline.support.DtoFixtures.ORIGIN;
import static com.npjourney.pipeline.support.DtoFixtures.candidate;
import static com.npjourney.pipeline.support.DtoFixtures.candidateAt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("FakeTravelTimeService")
class FakeTravelTimeServiceTest {

	private static final double LAT_DEGREE_METERS_LOWER = 11_100;
	private static final double LAT_DEGREE_METERS_UPPER = 11_140;

	private final FakeTravelTimeService service = new FakeTravelTimeService();

	private static List<PlaceCandidateDto> candidates(int count) {
		return IntStream.rangeClosed(1, count).mapToObj(id -> candidate(id)).toList();
	}

	/** origin 에서 위도만 offsetDegrees 만큼 북쪽으로 떨어진 후보 1개. */
	private static PlaceCandidateDto northOf(GeoPointDto from, double offsetDegrees) {
		return candidateAt(1L, new GeoPointDto(from.lat() + offsetDegrees, from.lng()));
	}

	private RouteResultDto routeToNorth(double offsetDegrees, TransportType transport) {
		PlaceCandidateDto target = northOf(ORIGIN, offsetDegrees);
		TravelTimeMatrix matrix = service.buildMatrix(ORIGIN, List.of(target), transport);
		return matrix.get(ORIGIN, target.point()).orElseThrow();
	}

	@ParameterizedTest(name = "AC-E14: 후보 {0}개면 구간 수는 n(n-1)+2n 이다")
	@ValueSource(ints = {1, 2, 3, 5})
	void legCountIsPairsPlusRoundTrips(int n) {
		TravelTimeMatrix matrix = service.buildMatrix(ORIGIN, candidates(n), TransportType.PRIVATE_CAR);

		assertThat(matrix.size()).isEqualTo(n * (n - 1) + 2 * n);
	}

	@ParameterizedTest(name = "AC-E14: 후보 {0}개의 모든 구간은 estimated=true 다")
	@ValueSource(ints = {1, 3})
	void allLegsAreEstimated(int n) {
		TravelTimeMatrix matrix = service.buildMatrix(ORIGIN, candidates(n), TransportType.PRIVATE_CAR);

		assertThat(matrix.legs().values()).isNotEmpty().allMatch(RouteResultDto::estimated);
	}

	@ParameterizedTest(name = "AC-E14: 후보 {0}개의 행렬은 완전성 계약(assertMatrixComplete)을 지킨다")
	@ValueSource(ints = {1, 3, 5})
	void matrixSatisfiesCompletenessContract(int n) {
		List<PlaceCandidateDto> candidates = candidates(n);

		TravelTimeMatrix matrix = service.buildMatrix(ORIGIN, candidates, TransportType.PUBLIC_TRANSPORT);

		assertMatrixComplete(ORIGIN, candidates, matrix);
	}

	@Test
	@DisplayName("AC-E15: 후보가 빈 목록이면 size 는 0 이다")
	void emptyCandidatesReturnEmptyMatrix() {
		TravelTimeMatrix matrix = service.buildMatrix(ORIGIN, List.of(), TransportType.PRIVATE_CAR);

		assertThat(matrix.size()).isZero();
	}

	@Test
	@DisplayName("AC-E15: origin 과 같은 좌표의 후보는 origin→후보 거리·시간이 0 이다")
	void candidateAtOriginHasZeroDistanceAndDuration() {
		PlaceCandidateDto atOrigin = candidateAt(1L, ORIGIN);

		TravelTimeMatrix matrix = service.buildMatrix(ORIGIN, List.of(atOrigin), TransportType.PRIVATE_CAR);

		RouteResultDto route = matrix.get(ORIGIN, atOrigin.point()).orElseThrow();
		assertThat(route.distanceM()).isZero();
		assertThat(route.durationMin()).isZero();
	}

	@Test
	@DisplayName("AC-E16: 더 먼 후보의 distanceM 이 더 크다 (거리 단조 증가)")
	void fartherCandidateHasLargerDistance() {
		RouteResultDto near = routeToNorth(0.01, TransportType.PRIVATE_CAR);
		RouteResultDto middle = routeToNorth(0.05, TransportType.PRIVATE_CAR);
		RouteResultDto far = routeToNorth(0.1, TransportType.PRIVATE_CAR);

		assertThat(near.distanceM()).isLessThan(middle.distanceM());
		assertThat(middle.distanceM()).isLessThan(far.distanceM());
	}

	@Test
	@DisplayName("AC-E16: 거리가 멀수록 durationMin 은 같거나 크다 (시간 단조 증가)")
	void fartherCandidateHasNonDecreasingDuration() {
		RouteResultDto near = routeToNorth(0.01, TransportType.PRIVATE_CAR);
		RouteResultDto middle = routeToNorth(0.05, TransportType.PRIVATE_CAR);
		RouteResultDto far = routeToNorth(0.1, TransportType.PRIVATE_CAR);

		assertThat(near.durationMin()).isLessThanOrEqualTo(middle.durationMin());
		assertThat(middle.durationMin()).isLessThanOrEqualTo(far.durationMin());
	}

	@ParameterizedTest(name = "AC-E17: 위도 차 {0}° 구간에서 자차 시간은 대중교통 이하다")
	@ValueSource(doubles = {0.0, 0.001, 0.01, 0.045, 0.1})
	void carIsNeverSlowerThanPublicTransport(double offsetDegrees) {
		RouteResultDto car = routeToNorth(offsetDegrees, TransportType.PRIVATE_CAR);
		RouteResultDto transit = routeToNorth(offsetDegrees, TransportType.PUBLIC_TRANSPORT);

		assertThat(car.durationMin()).isLessThanOrEqualTo(transit.durationMin());
	}

	@ParameterizedTest(name = "AC-E17: 위도 차 {0}° (5km 이상) 구간에서 자차 시간은 대중교통보다 작다")
	@ValueSource(doubles = {0.045, 0.1, 0.5})
	void carIsStrictlyFasterOnLongLegs(double offsetDegrees) {
		RouteResultDto car = routeToNorth(offsetDegrees, TransportType.PRIVATE_CAR);
		RouteResultDto transit = routeToNorth(offsetDegrees, TransportType.PUBLIC_TRANSPORT);

		assertThat(car.durationMin()).isLessThan(transit.durationMin());
	}

	@Test
	@DisplayName("AC-E18: (35.0,127.0)→(35.1,127.0) 거리는 11100~11140m 이다")
	void referenceLegDistanceIsAboutElevenKilometers() {
		RouteResultDto route = routeToNorth(0.1, TransportType.PRIVATE_CAR);

		assertThat((double) route.distanceM()).isBetween(LAT_DEGREE_METERS_LOWER, LAT_DEGREE_METERS_UPPER);
	}

	@Test
	@DisplayName("AC-E18: 기준 구간의 자차 소요시간은 17분이다")
	void referenceLegCarDurationIsSeventeenMinutes() {
		assertThat(routeToNorth(0.1, TransportType.PRIVATE_CAR).durationMin()).isEqualTo(17);
	}

	@Test
	@DisplayName("AC-E18: 기준 구간의 대중교통 소요시간은 34분이다")
	void referenceLegPublicTransportDurationIsThirtyFourMinutes() {
		assertThat(routeToNorth(0.1, TransportType.PUBLIC_TRANSPORT).durationMin()).isEqualTo(34);
	}

	@Test
	@DisplayName("AC-E19: 같은 입력으로 두 번 호출하면 equals 다")
	void sameInputTwiceIsEqual() {
		List<PlaceCandidateDto> candidates = candidates(3);

		TravelTimeMatrix first = service.buildMatrix(ORIGIN, candidates, TransportType.PRIVATE_CAR);
		TravelTimeMatrix second = service.buildMatrix(ORIGIN, candidates, TransportType.PRIVATE_CAR);

		assertThat(first).isEqualTo(second);
	}

	static Stream<Arguments> nullArgumentCases() {
		FakeTravelTimeService service = new FakeTravelTimeService();
		return Stream.of(
				Arguments.of("origin", (Executable) () ->
						service.buildMatrix(null, List.of(), TransportType.PRIVATE_CAR)),
				Arguments.of("candidates", (Executable) () ->
						service.buildMatrix(ORIGIN, null, TransportType.PRIVATE_CAR)),
				Arguments.of("transport", (Executable) () ->
						service.buildMatrix(ORIGIN, List.of(), null)));
	}

	@ParameterizedTest(name = "AC-E20: {0} 인자가 null 이면 NullPointerException")
	@MethodSource("nullArgumentCases")
	void nullArgumentIsRejected(String argument, Executable call) {
		assertThatThrownBy(call::execute).isInstanceOf(NullPointerException.class);
	}
}
