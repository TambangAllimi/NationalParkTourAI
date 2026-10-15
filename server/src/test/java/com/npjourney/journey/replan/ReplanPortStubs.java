package com.npjourney.journey.replan;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.session.entity.SessionCondition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 재계획 단위 테스트의 포트 스텁(후보 검색·이동시간). Spring 컨텍스트 없이 쓰고, 호출 인자와 호출 시점의 트랜잭션 여부를
 * 기록한다. 2차 통합 테스트(Testcontainers)가 같은 스텁을 @Primary 빈으로 감싸 재사용한다.
 */
public final class ReplanPortStubs {

	private ReplanPortStubs() {
	}

	/** 포트 호출 순서를 한 곳에 모으는 기록(여러 스텁이 같은 인스턴스에 쓴다). */
	public static final class Sequence {

		private final List<String> entries = new CopyOnWriteArrayList<>();

		public void add(String entry) {
			entries.add(entry);
		}

		public List<String> entries() {
			return List.copyOf(entries);
		}
	}

	/** 지정한 후보 목록을 그대로 돌려주는 CandidateSearch. 비어 있으면 THEME_FALLBACK(후보 0건)이다. */
	public static final class StubCandidateSearch implements CandidateSearch {

		/** 호출 기록. */
		public record Call(SessionCondition session, boolean transactionActive) {
		}

		private final List<Call> calls = new CopyOnWriteArrayList<>();
		private volatile List<PlaceCandidateDto> candidates = List.of();
		private volatile RuntimeException failure;
		private volatile Sequence sequence;

		public StubCandidateSearch respondWith(List<PlaceCandidateDto> newCandidates) {
			this.candidates = List.copyOf(newCandidates);
			return this;
		}

		public StubCandidateSearch failWith(RuntimeException exception) {
			this.failure = exception;
			return this;
		}

		public StubCandidateSearch recordInto(Sequence newSequence) {
			this.sequence = newSequence;
			return this;
		}

		public int callCount() {
			return calls.size();
		}

		public List<Call> calls() {
			return List.copyOf(calls);
		}

		@Override
		public CandidateSetDto search(SessionCondition condition) {
			calls.add(new Call(condition, TransactionSynchronizationManager.isActualTransactionActive()));
			Sequence current = sequence;
			if (current != null) {
				current.add("search");
			}
			RuntimeException currentFailure = failure;
			if (currentFailure != null) {
				throw currentFailure;
			}
			List<PlaceCandidateDto> current0 = candidates;
			return new CandidateSetDto(current0,
					current0.isEmpty() ? RelaxationStage.THEME_FALLBACK : RelaxationStage.ALL_CONDITIONS, List.of());
		}
	}

	/**
	 * 모든 구간이 기본 분(기본 10, 추정 아님)인 이동시간 스텁. 구간 값 덮어쓰기·누락·예외를 지정할 수 있고, 교통수단이
	 * PUBLIC_TRANSPORT 면 모든 구간에 {@code publicTransportExtraMin} 분이 더해진다(PREFER_TRANSIT 효과 확인용).
	 * 행렬은 origin→후보, 후보→origin, 후보i→후보j(좌표가 다를 때) 구간을 모두 담는다(포트 계약).
	 */
	public static final class StubTravelTimeService implements TravelTimeService {

		/** 호출 기록. */
		public record Call(GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport,
				boolean transactionActive) {
		}

		private static final int METERS_PER_MINUTE = 1000;

		private final List<Call> calls = new CopyOnWriteArrayList<>();
		private final Map<Leg, RouteResultDto> overrides = new HashMap<>();
		private final Set<Leg> omitted = new HashSet<>();
		private volatile int defaultMin = 10;
		private volatile int publicTransportExtraMin;
		private volatile RuntimeException failure;
		private volatile Sequence sequence;

		public StubTravelTimeService defaultLegMin(int minutes) {
			this.defaultMin = minutes;
			return this;
		}

		public StubTravelTimeService publicTransportExtraMin(int minutes) {
			this.publicTransportExtraMin = minutes;
			return this;
		}

		public StubTravelTimeService withLeg(GeoPointDto from, GeoPointDto to, int minutes, boolean estimated) {
			overrides.put(new Leg(from, to), route(minutes, estimated));
			return this;
		}

		public StubTravelTimeService omitLeg(GeoPointDto from, GeoPointDto to) {
			omitted.add(new Leg(from, to));
			return this;
		}

		public StubTravelTimeService failWith(RuntimeException exception) {
			this.failure = exception;
			return this;
		}

		public StubTravelTimeService recordInto(Sequence newSequence) {
			this.sequence = newSequence;
			return this;
		}

		public int callCount() {
			return calls.size();
		}

		public List<Call> calls() {
			return List.copyOf(calls);
		}

		/** 테스트가 기대값을 계산할 때 쓰는 구간 값(교통수단 가산 포함). */
		public RouteResultDto legOf(GeoPointDto from, GeoPointDto to, TransportType transport) {
			RouteResultDto base = overrides.getOrDefault(new Leg(from, to), route(defaultMin, false));
			int extra = transport == TransportType.PUBLIC_TRANSPORT ? publicTransportExtraMin : 0;
			return route(base.durationMin() + extra, base.estimated());
		}

		@Override
		public TravelTimeMatrix buildMatrix(GeoPointDto origin, List<PlaceCandidateDto> candidates,
				TransportType transport) {
			calls.add(new Call(origin, List.copyOf(candidates), transport,
					TransactionSynchronizationManager.isActualTransactionActive()));
			Sequence current = sequence;
			if (current != null) {
				current.add("travel");
			}
			RuntimeException currentFailure = failure;
			if (currentFailure != null) {
				throw currentFailure;
			}
			if (candidates.isEmpty()) {
				return TravelTimeMatrix.empty();
			}
			Map<Leg, RouteResultDto> legs = new LinkedHashMap<>();
			List<PlaceCandidateDto> all = new ArrayList<>(candidates);
			for (PlaceCandidateDto from : all) {
				put(legs, origin, from.point(), transport);
				put(legs, from.point(), origin, transport);
				for (PlaceCandidateDto to : all) {
					put(legs, from.point(), to.point(), transport);
				}
			}
			return new TravelTimeMatrix(legs);
		}

		private void put(Map<Leg, RouteResultDto> legs, GeoPointDto from, GeoPointDto to, TransportType transport) {
			if (from.equals(to) || omitted.contains(new Leg(from, to))) {
				return;
			}
			legs.put(new Leg(from, to), legOf(from, to, transport));
		}

		private static RouteResultDto route(int minutes, boolean estimated) {
			return new RouteResultDto(minutes, minutes * METERS_PER_MINUTE, estimated);
		}
	}
}
