package com.npjourney.journey.service;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.SESSION_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.storedJourney;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@DisplayName("JourneyService.save (Spring 없음: Repository 3종 Mockito mock)")
class JourneyServiceTest {

	private JourneyRepository journeyRepository;
	private AppUserRepository appUserRepository;
	private SessionConditionRepository sessionConditionRepository;
	private ApplicationEventPublisher eventPublisher;
	private JourneyService service;

	private AppUser owner;
	private SessionCondition session;
	private Journey unsaved;
	private Journey saved;

	@BeforeEach
	void setUp() {
		journeyRepository = mock(JourneyRepository.class);
		appUserRepository = mock(AppUserRepository.class);
		sessionConditionRepository = mock(SessionConditionRepository.class);
		eventPublisher = mock(ApplicationEventPublisher.class);
		service = new JourneyService(journeyRepository, appUserRepository, sessionConditionRepository,
				mock(CurrentUserProvider.class), mock(EventLogRepository.class), eventPublisher);
	}

	/** save 동작 테스트용 입력·스텁. 구조 테스트(S4·S5)는 이 준비에 의존하지 않는다. */
	private void givenSavableJourney() {
		owner = AppUser.createGuest(USER_ID);
		session = SessionCondition.create(SESSION_ID, owner);
		unsaved = spy(Journey.create(null, null, ParkName.NAEJANGSAN, "저장 전 제목", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, LocalDate.of(2026, 10, 17)));
		saved = storedJourney();
		given(appUserRepository.getReferenceById(USER_ID)).willReturn(owner);
		given(sessionConditionRepository.getReferenceById(SESSION_ID)).willReturn(session);
		given(journeyRepository.saveAndFlush(any(Journey.class))).willReturn(saved);
	}

	@Test
	@DisplayName("AC-S1 호출 순서: getReferenceById(user) → getReferenceById(session) → assignOwner → saveAndFlush → publishEvent(JourneyCreatedEvent) 1회, 반환값은 저장된 엔티티의 DTO")
	void linksOwnerSavesAndConvertsReturnedEntity() {
		givenSavableJourney();
		JourneyResponseDto result = service.save(unsaved, USER_ID, SESSION_ID);

		InOrder order = inOrder(appUserRepository, sessionConditionRepository, unsaved, journeyRepository,
				eventPublisher);
		order.verify(appUserRepository).getReferenceById(USER_ID);
		order.verify(sessionConditionRepository).getReferenceById(SESSION_ID);
		order.verify(unsaved).assignOwner(owner, session);
		order.verify(journeyRepository).saveAndFlush(unsaved);
		ArgumentCaptor<JourneyCreatedEvent> published = ArgumentCaptor.forClass(JourneyCreatedEvent.class);
		order.verify(eventPublisher).publishEvent(published.capture());
		// DTO 는 입력이 아니라 saveAndFlush 가 돌려준 엔티티에서 만든다.
		assertThat(result.journeyId()).isEqualTo(saved.getJourneyId());
		assertThat(result.title()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(result.items()).hasSize(3);
		assertThat(result.createdAt()).isEqualTo(saved.getCreatedAt());
		// AC-JR-A9: 이벤트는 정확히 1회, 응답 스냅샷과 같은 값을 담는다(Step E 입력).
		verifyNoMoreInteractions(eventPublisher);
		JourneyCreatedEvent event = published.getValue();
		assertThat(event.journeyId()).isEqualTo(saved.getJourneyId());
		assertThat(event.userId()).isEqualTo(USER_ID);
		assertThat(event.sessionId()).isEqualTo(SESSION_ID);
		assertThat(event.snapshot()).isEqualTo(result);
	}

	@Test
	@DisplayName("AC-S2 어떤 Repository 에도 findById 를 호출하지 않는다(SELECT 없이 참조만 만든다)")
	void neverCallsFindById() {
		givenSavableJourney();
		service.save(unsaved, USER_ID, SESSION_ID);

		verify(appUserRepository, never()).findById(any());
		verify(sessionConditionRepository, never()).findById(any());
		verify(journeyRepository, never()).findById(any());
	}

	@Test
	@DisplayName("AC-S3 saveAndFlush 가 DataIntegrityViolationException 을 던지면 그대로 전파하고 더 이상 저장하지 않는다")
	void propagatesPersistenceFailure() {
		givenSavableJourney();
		DataIntegrityViolationException failure = new DataIntegrityViolationException("fk violation");
		given(journeyRepository.saveAndFlush(any(Journey.class))).willThrow(failure);

		assertThatThrownBy(() -> service.save(unsaved, USER_ID, SESSION_ID)).isSameAs(failure);

		verify(journeyRepository).saveAndFlush(unsaved);
		verifyNoMoreInteractions(journeyRepository);
		// AC-JR-A9: 저장이 실패하면 이벤트를 발행하지 않는다.
		verifyNoInteractions(eventPublisher);
	}

	@Test
	@DisplayName("AC-S4 클래스는 @Transactional(readOnly=true), save 는 쓰기 @Transactional(readOnly=false)")
	void declaresTransactionBoundaries() {
		Transactional onClass = JourneyService.class.getAnnotation(Transactional.class);
		Method save = saveMethod();
		Transactional onSave = save.getAnnotation(Transactional.class);

		assertThat(onClass).isNotNull();
		assertThat(onClass.readOnly()).isTrue();
		assertThat(onSave).isNotNull();
		assertThat(onSave.readOnly()).isFalse();
	}

	@Test
	@DisplayName("AC-S4 save 의 반환 타입은 응답 DTO 이고 엔티티가 아니다")
	void saveReturnsDtoNotEntity() {
		assertThat(saveMethod().getReturnType()).isEqualTo(JourneyResponseDto.class);
	}

	private static Method saveMethod() {
		return Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("save"))
				.findFirst().orElseThrow();
	}

	@Test
	@DisplayName("AC-S5 JourneyService 소스는 com.npjourney.pipeline 을 import 하지 않는다")
	void doesNotImportPipeline() throws IOException {
		Path source = Path.of("src/main/java/com/npjourney/journey/service/JourneyService.java");

		assertThat(Files.readAllLines(source).stream().map(String::strip)
				.filter(line -> line.startsWith("import ") && line.contains("com.npjourney.pipeline")).toList())
				.isEmpty();
	}
}
