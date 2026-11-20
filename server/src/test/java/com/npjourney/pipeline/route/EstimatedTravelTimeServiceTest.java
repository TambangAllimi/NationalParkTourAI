package com.npjourney.pipeline.route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** EstimatedTravelTimeService 행렬 구성(AC-PT-M1~M3). 순수 단위 테스트(Spring 없음). */
@DisplayName("EstimatedTravelTimeService 행렬")
class EstimatedTravelTimeServiceTest {

	private static final GeoPointDto ORIGIN = new GeoPointDto(35.8468, 127.1294);

	private final EstimatedTravelTimeService service = new EstimatedTravelTimeService((from, to) -> java.util.Optional.empty());

	private static PlaceCandidateDto candidate(long id, double lat, double lng) {
		return new PlaceCandidateDto(PlaceType.LOCAL_POI, id, "후보" + id, PlaceCategory.SIGHTSEEING,
				new GeoPointDto(lat, lng), DataSource.PLAN_B_PUBLIC, null, null, null, null, null, 0.0);
	}

	private static List<PlaceCandidateDto> candidates(int n) {
		List<PlaceCandidateDto> list = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			list.add(candidate(i + 1, 35.86 + i * 0.01, 127.74 + i * 0.01));
		}
		return list;
	}

	@ParameterizedTest(name = "n={0}")
	@ValueSource(ints = {1, 2, 4})
	@DisplayName("AC-PT-M1 후보 n개 → 구간 수 2n + n(n−1), 전부 estimated=true")
	void legCountAndAllEstimated(int n) {
		List<PlaceCandidateDto> input = candidates(n);

		TravelTimeMatrix matrix = service.buildMatrix(ORIGIN, input, TransportType.PRIVATE_CAR);

		assertThat(matrix.size()).isEqualTo(2 * n + n * (n - 1));
		assertThat(matrix.legs().values()).allMatch(RouteResultDto::estimated);
	}

	@ParameterizedTest
	@EnumSource(TransportType.class)
	@DisplayName("AC-PT-M1 origin↔각 후보, 후보i→후보j(i≠j) 구간이 빠짐없고 값은 추정 공식과 같다")
	void containsEveryLegWithEstimatorValue(TransportType transport) {
		List<PlaceCandidateDto> input = candidates(3);

		TravelTimeMatrix matrix = service.buildMatrix(ORIGIN, input, transport);

		for (PlaceCandidateDto from : input) {
			assertThat(matrix.get(ORIGIN, from.point()))
					.contains(TravelTimeEstimator.estimate(ORIGIN, from.point(), transport));
			assertThat(matrix.get(from.point(), ORIGIN))
					.contains(TravelTimeEstimator.estimate(from.point(), ORIGIN, transport));
			for (PlaceCandidateDto to : input) {
				if (from != to) {
					assertThat(matrix.get(from.point(), to.point()))
							.contains(TravelTimeEstimator.estimate(from.point(), to.point(), transport));
				}
			}
		}
	}

	@Test
	@DisplayName("AC-PT-M2 후보 빈 목록 → TravelTimeMatrix.empty()")
	void emptyCandidatesGiveEmptyMatrix() {
		assertThat(service.buildMatrix(ORIGIN, List.of(), TransportType.PRIVATE_CAR))
				.isEqualTo(TravelTimeMatrix.empty());
	}

	@Test
	@DisplayName("AC-PT-M2 origin null → NPE")
	void nullOrigin() {
		assertThatThrownBy(() -> service.buildMatrix(null, candidates(1), TransportType.PRIVATE_CAR))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-PT-M2 candidates null → NPE")
	void nullCandidates() {
		assertThatThrownBy(() -> service.buildMatrix(ORIGIN, null, TransportType.PRIVATE_CAR))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-PT-M2 transport null → NPE")
	void nullTransport() {
		assertThatThrownBy(() -> service.buildMatrix(ORIGIN, candidates(1), null))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-PT-M3 입력 목록을 바꾸지 않는다(가변 목록 내용 유지, 불변 목록도 예외 없음)")
	void doesNotMutateInput() {
		List<PlaceCandidateDto> mutable = candidates(3);
		List<PlaceCandidateDto> snapshot = List.copyOf(mutable);

		service.buildMatrix(ORIGIN, mutable, TransportType.PUBLIC_TRANSPORT);
		TravelTimeMatrix fromImmutable = service.buildMatrix(ORIGIN, snapshot, TransportType.PUBLIC_TRANSPORT);

		assertThat(mutable).containsExactlyElementsOf(snapshot);
		assertThat(fromImmutable.size()).isEqualTo(12);
	}
}
