package com.npjourney.journey.integration;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.GeocodeResultDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.fake.FakeCandidateSearch;
import com.npjourney.pipeline.fake.FakeTravelTimeService;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.GeocodeClient;
import com.npjourney.pipeline.port.ReasonGeneration;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.user.repository.AppUserRepository;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import javax.sql.DataSource;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * JRN-01 통합 테스트가 공유하는 스크립트 가능한 포트 스텁(Handoff 6.0). 기본 동작은 Fake 와 같고, 테스트가 응답을 바꾸거나
 * 호출 기록(인자·호출 시점의 트랜잭션 여부·Hikari 사용 중 커넥션 수)을 읽는다. 상태는 {@code reset()} 으로 초기화한다.
 * 이 설정을 가진 컨텍스트 하나를 journey.integration 의 모든 테스트가 공유한다(컨테이너 1개).
 */
@TestConfiguration(proxyBeanMethods = false)
public class JourneyPortStubs {

	private static final int NOT_MEASURABLE = -1;

	/** 포트가 한 번 호출됐을 때의 기록. */
	public record PortCall<A>(A argument, boolean transactionActive, int activeConnections) {
	}

	/** 호출 기록 목록. */
	public static final class CallLog<A> {

		private final List<PortCall<A>> calls = new CopyOnWriteArrayList<>();
		private final ConnectionProbe probe;

		CallLog(ConnectionProbe probe) {
			this.probe = probe;
		}

		void record(A argument) {
			calls.add(new PortCall<>(argument, TransactionSynchronizationManager.isActualTransactionActive(),
					probe.activeConnections()));
		}

		public List<PortCall<A>> calls() {
			return List.copyOf(calls);
		}

		public int count() {
			return calls.size();
		}

		void clear() {
			calls.clear();
		}
	}

	/** Hikari 풀의 사용 중 커넥션 수(Hikari 가 아니면 -1). */
	public static final class ConnectionProbe {

		private final ObjectProvider<DataSource> dataSource;

		ConnectionProbe(ObjectProvider<DataSource> dataSource) {
			this.dataSource = dataSource;
		}

		int activeConnections() {
			DataSource source = dataSource.getIfAvailable();
			try {
				if (source != null && source.isWrapperFor(HikariDataSource.class)) {
					HikariPoolMXBean pool = source.unwrap(HikariDataSource.class).getHikariPoolMXBean();
					return pool == null ? NOT_MEASURABLE : pool.getActiveConnections();
				}
			}
			catch (SQLException e) {
				return NOT_MEASURABLE;
			}
			return NOT_MEASURABLE;
		}
	}

	// ---- 포트 스텁 ----

	/** ③ 후보 검색: 받은 세션의 조건을 기록하고, 스크립트가 없으면 Fake 와 같이 동작한다. */
	public static final class ScriptableCandidateSearch implements CandidateSearch {

		/** 호출 시점의 세션 조건(엔티티는 호출 뒤 쓰지 않도록 값만 복사). */
		public record Seen(ParkName region, WalkLevel maxWalkLevel, String companion) {
		}

		private final CandidateSearch delegate = new FakeCandidateSearch();
		private final CallLog<Seen> log;
		private volatile Function<SessionCondition, CandidateSetDto> script;

		ScriptableCandidateSearch(ConnectionProbe probe) {
			this.log = new CallLog<>(probe);
		}

		@Override
		public CandidateSetDto search(SessionCondition condition) {
			log.record(new Seen(condition.getRegion(), condition.getMaxWalkLevel(), condition.getCompanion()));
			Function<SessionCondition, CandidateSetDto> current = script;
			return current == null ? delegate.search(condition) : current.apply(condition);
		}

		/** Fake 가 돌려주는 후보(스크립트 안에서 필터링 기준으로 쓴다). */
		public List<PlaceCandidateDto> fakeCandidatesFor(SessionCondition condition) {
			return delegate.search(condition).candidates();
		}

		public void respondWith(Function<SessionCondition, CandidateSetDto> newScript) {
			this.script = newScript;
		}

		public CallLog<Seen> log() {
			return log;
		}

		public void reset() {
			script = null;
			log.clear();
		}
	}

	/** ④ 이동시간: 기본은 FakeTravelTimeService 위임, 빈 행렬/예외로 바꿀 수 있다. */
	public static final class ScriptableTravelTimeService implements TravelTimeService {

		/** 호출 인자 요약. */
		public record Request(GeoPointDto origin, int candidateCount, TransportType transport) {
		}

		private final TravelTimeService delegate = new FakeTravelTimeService();
		private final CallLog<Request> log;
		private volatile TravelTimeMatrix fixedMatrix;
		private volatile RuntimeException failure;

		ScriptableTravelTimeService(ConnectionProbe probe) {
			this.log = new CallLog<>(probe);
		}

		@Override
		public TravelTimeMatrix buildMatrix(GeoPointDto origin, List<PlaceCandidateDto> candidates,
				TransportType transport) {
			log.record(new Request(origin, candidates.size(), transport));
			RuntimeException currentFailure = failure;
			if (currentFailure != null) {
				throw currentFailure;
			}
			TravelTimeMatrix currentMatrix = fixedMatrix;
			return currentMatrix == null ? delegate.buildMatrix(origin, candidates, transport) : currentMatrix;
		}

		public void respondWith(TravelTimeMatrix matrix) {
			this.fixedMatrix = matrix;
		}

		public void failWith(RuntimeException exception) {
			this.failure = exception;
		}

		public CallLog<Request> log() {
			return log;
		}

		public void reset() {
			fixedMatrix = null;
			failure = null;
			log.clear();
		}
	}

	/** ④ 지오코딩: 기본은 항상 empty(Fake 와 같다). 호출 인자(주소 문자열)와 횟수를 기록한다. */
	public static final class ScriptableGeocodeClient implements GeocodeClient {

		private final CallLog<String> log;
		private volatile Optional<GeocodeResultDto> result = Optional.empty();

		ScriptableGeocodeClient(ConnectionProbe probe) {
			this.log = new CallLog<>(probe);
		}

		@Override
		public Optional<GeocodeResultDto> geocode(String address) {
			log.record(address);
			return result;
		}

		public void respondWith(GeocodeResultDto newResult) {
			this.result = Optional.ofNullable(newResult);
		}

		public CallLog<String> log() {
			return log;
		}

		public void reset() {
			result = Optional.empty();
			log.clear();
		}
	}

	/** ③ Step E: 이 슬라이스는 호출하지 않아야 하므로 호출 횟수만 센다. */
	public static final class CountingReasonGeneration implements ReasonGeneration {

		private final AtomicInteger calls = new AtomicInteger();

		@Override
		public List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates) {
			calls.incrementAndGet();
			return List.of();
		}

		public int count() {
			return calls.get();
		}

		public void reset() {
			calls.set(0);
		}
	}

	// ---- Repository 호출 기록 (AC-T2: MockitoSpyBean 대체) ----

	/** Repository 호출의 메서드 이름과 그 시점의 트랜잭션 여부. */
	public static final class RepositoryCalls {

		/** repository 는 인터페이스 단순 이름(예: JourneyRepository). */
		public record RepoCall(String repository, String method, boolean transactionActive) {
		}

		private static final List<RepoCall> CALLS = new CopyOnWriteArrayList<>();

		private RepositoryCalls() {
		}

		static void record(String repository, String method) {
			CALLS.add(new RepoCall(repository, method, TransactionSynchronizationManager.isActualTransactionActive()));
		}

		public static List<RepoCall> of(String repository, String method) {
			return CALLS.stream()
					.filter(call -> call.repository().equals(repository) && call.method().equals(method))
					.toList();
		}

		public static void clear() {
			CALLS.clear();
		}
	}

	// ---- 빈 등록 ----

	@Bean
	ConnectionProbe connectionProbe(ObjectProvider<DataSource> dataSource) {
		return new ConnectionProbe(dataSource);
	}

	@Bean
	@Primary
	ScriptableCandidateSearch scriptableCandidateSearch(ConnectionProbe probe) {
		return new ScriptableCandidateSearch(probe);
	}

	@Bean
	@Primary
	ScriptableTravelTimeService scriptableTravelTimeService(ConnectionProbe probe) {
		return new ScriptableTravelTimeService(probe);
	}

	@Bean
	@Primary
	ScriptableGeocodeClient scriptableGeocodeClient(ConnectionProbe probe) {
		return new ScriptableGeocodeClient(probe);
	}

	@Bean
	@Primary
	CountingReasonGeneration countingReasonGeneration() {
		return new CountingReasonGeneration();
	}

	/**
	 * JourneyRepository·AppUserRepository·SessionConditionRepository 를 얇은 프록시로 감싸 메서드 호출 시점의
	 * 트랜잭션 여부를 기록한다. Spring Data 리포지토리 프록시에 대한 MockitoSpyBean 이 불안정할 수 있어 쓰는 대체안이다.
	 */
	@Bean
	static BeanPostProcessor repositoryCallRecorder() {
		return new BeanPostProcessor() {
			@Override
			public Object postProcessAfterInitialization(Object bean, String beanName) {
				for (Class<?> type : List.of(JourneyRepository.class, AppUserRepository.class,
						SessionConditionRepository.class)) {
					if (type.isInstance(bean)) {
						return recording(bean, type);
					}
				}
				return bean;
			}
		};
	}

	private static Object recording(Object target, Class<?> type) {
		ProxyFactory factory = new ProxyFactory();
		factory.setTarget(target);
		factory.setInterfaces(type);
		factory.addAdvice((MethodInterceptor) invocation -> {
			RepositoryCalls.record(type.getSimpleName(), invocation.getMethod().getName());
			return invocation.proceed();
		});
		return factory.getProxy();
	}
}
