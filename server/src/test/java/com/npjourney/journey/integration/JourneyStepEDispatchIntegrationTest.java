package com.npjourney.journey.integration;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.NO_CANDIDATE_CODE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Step E 인계 지점(AC-JR-A9). ReasonGenerationRunner 를 mock 으로 바꾼 별도 컨텍스트라 실행기를 거치지 않고, 커밋 직후
 * 요청 스레드에서 {@code runner.run} 이 불리는지를 동기적으로 확인한다(sleep 없음).
 */
@DisplayName("Step E 인계 지점 (통합: ReasonGenerationRunner mock, 커밋 전 미실행·롤백·제약 위반)")
class JourneyStepEDispatchIntegrationTest extends JourneyIntegrationSupport {

	@MockitoBean
	private ReasonGenerationRunner runner;
	@Autowired
	private JourneyService journeyService;
	@Autowired
	private PlatformTransactionManager transactionManager;

	/** 저장 전 Journey(소유자·세션은 save 가 연결한다). regionOrNull 이 null 이면 NOT NULL 제약을 위반한다. */
	private static Journey unsavedJourney(ParkName regionOrNull) {
		Journey journey = Journey.create(null, null, regionOrNull, "인계 테스트 일정", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, LocalDate.of(2026, 10, 17));
		journey.recordDeparture(ORIGIN_NAME, new GeoPoint(35.847, 127.13),
				OffsetDateTime.parse("2026-10-17T08:00:00+09:00"), 60, true, 60, true);
		JourneyItem item = JourneyItem.create(1, new PlaceRef(PlaceType.PARK_COURSE, 900001L),
				"내장산 단풍길 탐방로(샘플)", new GeoPoint(35.489, 126.889), PlaceCategory.TRAIL,
				new SourceInfo(DataSource.PLAN_A_OFFICIAL, null), AddedVia.INITIAL);
		item.schedule(OffsetDateTime.parse("2026-10-17T09:00:00+09:00"),
				OffsetDateTime.parse("2026-10-17T10:30:00+09:00"), 90, null, false);
		journey.addItem(item);
		journey.markReasonStatus(ReasonStatus.PENDING);
		return journey;
	}

	@Test
	@DisplayName("AC-JR-A9(a) 정상 JRN-01: runner.run 이 정확히 1회, journeyId·userId·sessionId·snapshot(PENDING)이 맞고 호출 시점에 다른 커넥션으로 journey 행이 보인다(커밋 후)")
	void handsOverExactlyOnceAfterCommit() throws Exception {
		AtomicReference<Boolean> rowVisibleToOtherConnection = new AtomicReference<>();
		doAnswer(invocation -> {
			JourneyCreatedEvent event = invocation.getArgument(0);
			Integer rows = CompletableFuture.supplyAsync(() -> jdbc.queryForObject(
					"select count(*) from journey where journey_id = cast(? as uuid)", Integer.class,
					event.journeyId().toString())).get(10, TimeUnit.SECONDS);
			rowVisibleToOtherConnection.set(rows != null && rows == 1);
			return null;
		}).when(runner).run(any(JourneyCreatedEvent.class));

		NewJourney created = createFullJourney();

		ArgumentCaptor<JourneyCreatedEvent> captor = ArgumentCaptor.forClass(JourneyCreatedEvent.class);
		verify(runner, times(1)).run(captor.capture());
		JourneyCreatedEvent event = captor.getValue();
		assertThat(event.journeyId().toString()).isEqualTo(created.journeyId());
		assertThat(event.userId()).isEqualTo(JwtTestSupport.decode(created.owner().token()).getSubject());
		assertThat(event.sessionId()).isEqualTo(created.sessionId());
		assertThat(event.snapshot().journeyId()).isEqualTo(event.journeyId());
		assertThat(event.snapshot().reasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(event.snapshot().items()).hasSize(3);
		assertThat(rowVisibleToOtherConnection.get()).as("호출 시점에 다른 커넥션으로 journey 행이 보인다").isTrue();
		assertThat(reasonGeneration.count()).as("mock 러너라 포트는 호출되지 않는다").isZero();
	}

	@Test
	@DisplayName("AC-JR-A9(b) 커밋 전에는 실행되지 않는다: 트랜잭션 안에서 save 직후 runner 상호작용 0, 커밋 후 정확히 1회")
	void doesNotHandOverBeforeCommit() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		transaction.executeWithoutResult(status -> {
			journeyService.save(unsavedJourney(ParkName.NAEJANGSAN), owner.userId(), sessionId);
			verifyNoInteractions(runner);
		});

		verify(runner, times(1)).run(any(JourneyCreatedEvent.class));
		assertThat(journeyRowsOfSession(sessionId)).hasSize(1);
	}

	@Test
	@DisplayName("AC-JR-A9(b) 롤백이면 runner.run 은 0회이고 journey 행도 0이다")
	void doesNotHandOverWhenTransactionRollsBack() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		transaction.executeWithoutResult(status -> {
			journeyService.save(unsavedJourney(ParkName.NAEJANGSAN), owner.userId(), sessionId);
			status.setRollbackOnly();
		});

		verify(runner, never()).run(any(JourneyCreatedEvent.class));
		assertThat(journeyRowsOfSession(sessionId)).isEmpty();
	}

	@Test
	@DisplayName("AC-JR-A9(c) 제약 위반(region NULL)으로 save 가 예외를 던지면 예외가 전파되고 runner.run 은 0회, journey 행도 0이다")
	void doesNotHandOverWhenSaveViolatesConstraint() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());

		assertThatThrownBy(() -> journeyService.save(unsavedJourney(null), owner.userId(), sessionId))
				.isInstanceOf(DataAccessException.class);

		verify(runner, never()).run(any(JourneyCreatedEvent.class));
		assertThat(journeyRowsOfSession(sessionId)).isEmpty();
	}

	@Test
	@DisplayName("AC-JR-A9(보조) 실패한 JRN-01(후보 없음 400)에서는 runner.run 이 불리지 않는다")
	void failedCreationDoesNotHandOver() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.blank().withDeparturePoint("전주시 덕진구"));

		MvcResult result = createJourney(owner, sessionId);

		ApiJson.error(result, NO_CANDIDATE_CODE);
		verifyNoInteractions(runner);
	}
}
