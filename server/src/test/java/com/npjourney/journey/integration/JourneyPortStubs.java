package com.npjourney.journey.integration;

import com.npjourney.common.config.AsyncConfig;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import javax.sql.DataSource;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * JRN-01·Step E 통합 테스트가 공유하는 스크립트 가능한 포트 스텁(Handoff 6.0). 기본 동작은 Fake 와 같고, 테스트가 응답을 바꾸거나
 * 호출 기록(인자·호출 시점의 트랜잭션 여부·Hikari 사용 중 커넥션 수)을 읽는다. 상태는 {@code reset()} 으로 초기화한다.
 * 이 설정을 가진 컨텍스트 하나를 journey.integration 의 모든 테스트가 공유한다(컨테이너 1개).
 */
@TestConfiguration(proxyBeanMethods = false)
public class JourneyPortStubs {

	static final int NOT_MEASURABLE = -1;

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
			DataSource source = dataSource == null ? null : dataSource.getIfAvailable();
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

	/**
	 * Step E 실행기(stepEExecutor)가 비었는지 확인한다. 게이트를 다시 닫기 전에 남은 작업을 모두 끝내려고
	 * {@link ScriptableReasonGeneration#reset()} 이 쓴다.
	 */
	public static final class StepEExecutorProbe {

		private static final int STABLE_POLLS = 2;

		private final BeanFactory beanFactory;

		StepEExecutorProbe(BeanFactory beanFactory) {
			this.beanFactory = beanFactory;
		}

		/** 실행 중 + 대기 작업 수가 연속으로 0 일 때까지 기다린다(작업을 큐에서 꺼낸 직후의 틈을 건너뛰려고 연속 확인). */
		void awaitIdle() {
			ThreadPoolTaskExecutor executor = beanFactory.getBean(AsyncConfig.STEP_E_EXECUTOR,
					ThreadPoolTaskExecutor.class);
			for (int stable = 0; stable < STABLE_POLLS; stable++) {
				Eventually.await("Step E 실행기가 비는 것(실행 중 + 대기 작업 수)",
						() -> executor.getActiveCount() + executor.getThreadPoolExecutor().getQueue().size(),
						busy -> busy == 0);
				try {
					Thread.sleep(Eventually.POLL_INTERVAL.toMillis());
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					throw new AssertionError("Step E 실행기 대기 중 인터럽트되었다.", e);
				}
			}
		}
	}

	/**
	 * ③ Step E 스텁. 기본은 <b>게이트 닫힘</b>: {@code generate} 진입을 기록하고 {@link #release()} 까지 기다린다.
	 * 그래서 Step E 가 비동기로 호출은 되지만 결과(DONE/FAILED)가 오지 않아 기존 통합 테스트의
	 * {@code reason_status=PENDING} 단언이 결정적으로 유지된다.
	 *
	 * <ul>
	 *   <li>{@link #release()}: 지금 기다리는 호출과 <b>이후의 모든 호출</b>을 즉시 통과시킨다.</li>
	 *   <li>{@link #reset()}: 기다리는 호출을 풀고(기본 응답으로 끝난다), 남은 Step E 작업이 모두 끝날 때까지
	 *       실행기를 비운 뒤 게이트를 다시 닫고 기록·동작을 지운다. 이전 테스트의 대기 작업(풀 2·큐 50)이
	 *       다음 테스트의 Step E 를 굶기지 않는다.</li>
	 *   <li>기본 응답은 슬롯마다 {@code "이유-{seqNo}"} 이다. {@link #respondWith}, {@link #failWith}, {@link #hang()} 으로 바꾼다.</li>
	 *   <li>{@link #hang()}: 게이트와 무관하게 인터럽트(또는 reset)가 올 때까지 기다리고 인터럽트를 기록한다.</li>
	 * </ul>
	 */
	public static final class ScriptableReasonGeneration implements ReasonGeneration {

		/** generate 진입 시점의 기록. */
		public record ReasonCall(TimelineDto timeline, List<PlaceCandidateDto> candidates, boolean transactionActive,
				String threadName, boolean virtualThread, long enteredAtNanos) {
		}

		private sealed interface Behavior permits Respond, Fail, Hang {
		}

		private record Respond(Function<TimelineDto, List<ReasonResultDto>> function) implements Behavior {
		}

		private record Fail(RuntimeException exception) implements Behavior {
		}

		private record Hang() implements Behavior {
		}

		private static final Behavior DEFAULT_BEHAVIOR = new Respond(ScriptableReasonGeneration::defaultReasons);

		private final ConnectionProbe probe;
		private final Runnable quiesce;
		private final ReentrantLock lock = new ReentrantLock();
		private final Condition changed = lock.newCondition();
		// 아래 상태는 모두 lock 으로 보호한다.
		private final List<ReasonCall> calls = new ArrayList<>();
		private boolean open;
		private long epoch;
		private int interrupts;
		private Behavior behavior = DEFAULT_BEHAVIOR;

		ScriptableReasonGeneration(ConnectionProbe probe, Runnable quiesce) {
			this.probe = probe;
			this.quiesce = quiesce;
		}

		/** 지원 클래스 단위 테스트용: 실행기 없이 게이트 동작만 쓴다. */
		static ScriptableReasonGeneration standalone() {
			return new ScriptableReasonGeneration(new ConnectionProbe(null), () -> {
			});
		}

		/** 슬롯마다 {@code 이유-{seqNo}}. */
		public static List<ReasonResultDto> defaultReasons(TimelineDto timeline) {
			return timeline.slots().stream().map(slot -> new ReasonResultDto(slot.seqNo(), "이유-" + slot.seqNo()))
					.toList();
		}

		@Override
		public List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates) {
			Thread thread = Thread.currentThread();
			ReasonCall call = new ReasonCall(timeline, candidates == null ? null : List.copyOf(candidates),
					TransactionSynchronizationManager.isActualTransactionActive(), thread.getName(), thread.isVirtual(),
					System.nanoTime());
			Behavior current;
			lock.lock();
			try {
				long myEpoch = epoch;
				calls.add(call);
				changed.signalAll();
				try {
					while (epoch == myEpoch && (!open || behavior instanceof Hang)) {
						changed.await();
					}
				}
				catch (InterruptedException e) {
					interrupts++;
					changed.signalAll();
					thread.interrupt();
					throw new IllegalStateException("ScriptableReasonGeneration: 호출이 취소되었다(인터럽트).", e);
				}
				if (epoch != myEpoch) {
					return defaultReasons(timeline);
				}
				current = behavior;
			}
			finally {
				lock.unlock();
			}
			return switch (current) {
				case Respond respond -> respond.function().apply(timeline);
				case Fail fail -> throw fail.exception();
				case Hang hang -> throw new IllegalStateException("hang 호출은 게이트를 통과하지 않는다.");
			};
		}

		/** 지금 기다리는 호출과 이후의 모든 호출을 즉시 통과시킨다. */
		public void release() {
			update(() -> open = true);
		}

		public void respondWith(Function<TimelineDto, List<ReasonResultDto>> function) {
			update(() -> behavior = new Respond(function));
		}

		public void failWith(RuntimeException exception) {
			update(() -> behavior = new Fail(exception));
		}

		/** 게이트와 무관하게 인터럽트가 올 때까지 기다린다(호출자 타임아웃의 취소 확인용). */
		public void hang() {
			update(() -> behavior = new Hang());
		}

		/** 기다리는 호출 풀기 → Step E 실행기 비우기 → 게이트 재무장 → 기록·동작 삭제. */
		public void reset() {
			update(() -> {
				epoch++;
				open = true;
				behavior = DEFAULT_BEHAVIOR;
			});
			quiesce.run();
			update(() -> {
				open = false;
				calls.clear();
				interrupts = 0;
				behavior = DEFAULT_BEHAVIOR;
			});
		}

		/** generate 에 n 회 이상 진입할 때까지 기다린다(기본 한도 10초). 지금까지의 호출 기록을 돌려준다. */
		public List<ReasonCall> awaitCalls(int n) {
			long deadline = System.nanoTime() + Eventually.DEFAULT_LIMIT.toNanos();
			lock.lock();
			try {
				while (calls.size() < n) {
					long remaining = deadline - System.nanoTime();
					if (remaining <= 0) {
						throw new AssertionError("ReasonGeneration.generate 진입 %d회를 기다렸지만 %d회만 진입했다."
								.formatted(n, calls.size()));
					}
					changed.awaitNanos(remaining);
				}
				return List.copyOf(calls);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new AssertionError("generate 진입 대기 중 인터럽트되었다.", e);
			}
			finally {
				lock.unlock();
			}
		}

		/** generate 에 진입한 횟수(결과를 돌려줬는지와 무관). */
		public int count() {
			lock.lock();
			try {
				return calls.size();
			}
			finally {
				lock.unlock();
			}
		}

		public List<ReasonCall> calls() {
			lock.lock();
			try {
				return List.copyOf(calls);
			}
			finally {
				lock.unlock();
			}
		}

		/**
		 * 지금 Hikari 풀에서 사용 중인 커넥션 수(측정 불가면 -1). 호출이 게이트에서 기다리는 동안(= 포트 호출이 진행 중인
		 * 동안) 읽으면, Step E 흐름이 커넥션을 쥐고 있는지 확인할 수 있다. 진입 시점의 한 번 측정은 요청 스레드가 아직
		 * 커넥션을 반납하기 전의 짧은 틈과 겹칠 수 있어 쓰지 않는다.
		 */
		public int activeConnectionsNow() {
			return probe.activeConnections();
		}

		/** 인터럽트로 취소된 호출 수. */
		public int interruptCount() {
			lock.lock();
			try {
				return interrupts;
			}
			finally {
				lock.unlock();
			}
		}

		private void update(Runnable change) {
			lock.lock();
			try {
				change.run();
				changed.signalAll();
			}
			finally {
				lock.unlock();
			}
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
	StepEExecutorProbe stepEExecutorProbe(BeanFactory beanFactory) {
		return new StepEExecutorProbe(beanFactory);
	}

	@Bean
	@Primary
	ScriptableReasonGeneration scriptableReasonGeneration(ConnectionProbe probe, StepEExecutorProbe executorProbe) {
		return new ScriptableReasonGeneration(probe, executorProbe::awaitIdle);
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
