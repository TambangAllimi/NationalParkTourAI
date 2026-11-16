package com.npjourney.journey.integration;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import com.npjourney.pipeline.port.TravelTimeService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 구간별 분·estimated·누락·예외를 지정하는 이동시간 스텁(Handoff 6.0 (b)). Spring 없는 단위 테스트용이다.
 * 기본 구간 값은 {@link EditFixtures#leg} 이고 withLeg/omitLeg/failWith 로 바꾼다.
 * 호출 인자와 그 시점의 트랜잭션 여부를 기록한다. (통합 테스트는 컨텍스트에 이미 있는
 * JourneyPortStubs.ScriptableTravelTimeService 에 {@link EditFixtures#fullMatrix()} 를 넘겨 쓴다.)
 */
public final class ScriptableTravelTimeService implements TravelTimeService {

	/** 호출 기록. */
	public record Call(GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport,
			boolean transactionActive) {
	}

	private final Map<Leg, RouteResultDto> overrides = new HashMap<>();
	private final Set<Leg> omitted = new HashSet<>();
	private final List<Call> calls = new CopyOnWriteArrayList<>();
	private volatile RuntimeException failure;

	public static ScriptableTravelTimeService scenario() {
		return new ScriptableTravelTimeService();
	}

	/** 구간 하나의 값을 바꾼다. */
	public ScriptableTravelTimeService withLeg(GeoPointDto from, GeoPointDto to, int minutes, boolean estimated) {
		overrides.put(new Leg(from, to), new RouteResultDto(minutes, minutes * 1000, estimated));
		return this;
	}

	/** 구간 하나를 행렬에서 뺀다(스케줄러의 구간 누락 처리 확인용). */
	public ScriptableTravelTimeService omitLeg(GeoPointDto from, GeoPointDto to) {
		omitted.add(new Leg(from, to));
		return this;
	}

	public void failWith(RuntimeException exception) {
		this.failure = exception;
	}

	public List<Call> calls() {
		return List.copyOf(calls);
	}

	public int callCount() {
		return calls.size();
	}

	@Override
	public TravelTimeMatrix buildMatrix(GeoPointDto origin, List<PlaceCandidateDto> candidates,
			TransportType transport) {
		calls.add(new Call(origin, List.copyOf(candidates), transport,
				TransactionSynchronizationManager.isActualTransactionActive()));
		RuntimeException current = failure;
		if (current != null) {
			throw current;
		}
		if (candidates.isEmpty()) {
			return TravelTimeMatrix.empty();
		}
		Map<Leg, RouteResultDto> legs = new LinkedHashMap<>();
		for (PlaceCandidateDto from : candidates) {
			put(legs, origin, from.point());
			put(legs, from.point(), origin);
			for (PlaceCandidateDto to : candidates) {
				if (!from.point().equals(to.point())) {
					put(legs, from.point(), to.point());
				}
			}
		}
		return new TravelTimeMatrix(legs);
	}

	private void put(Map<Leg, RouteResultDto> legs, GeoPointDto from, GeoPointDto to) {
		Leg leg = new Leg(from, to);
		if (omitted.contains(leg)) {
			return;
		}
		legs.put(leg, overrides.getOrDefault(leg, EditFixtures.leg(from, to)));
	}
}
