package com.npjourney.record.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.dto.EventLogRequestDto;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.user.entity.AppUser;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
@DisplayName("EventLogService 단위 테스트 (AC-EV-D1~D3)")
class EventLogServiceTest {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();
	private static final String USER_ID = "user-1";
	private static final String SESSION_ID = "session-1";

	@Mock
	private EventLogRepository eventLogRepository;
	@Mock
	private JourneyRepository journeyRepository;
	@Mock
	private SessionConditionService sessionConditionService;
	@Mock
	private CurrentUserProvider currentUserProvider;

	@InjectMocks
	private EventLogService eventLogService;

	@Test
	@DisplayName("AC-EV-D1 정상이면 save 를 1회 부르고, 저장 인자의 userId 는 토큰 사용자, payload 는 payload.toString() 이다")
	void savesOneEventWithTokenUserAndSerializedPayload() {
		UUID journeyId = UUID.randomUUID();
		JsonNode payload = MAPPER.readTree("{\"poiId\":1234,\"category\":\"FOOD\"}");
		Journey journey = mock(Journey.class);
		given(currentUserProvider.require()).willReturn(new CurrentUser(USER_ID, false));
		given(sessionConditionService.getOwnedSession(SESSION_ID)).willReturn(mock(SessionCondition.class));
		given(journeyRepository.findById(journeyId)).willReturn(Optional.of(journey));
		given(journey.getUser()).willReturn(AppUser.createGuest(USER_ID));

		eventLogService.record(new EventLogRequestDto("local_poi_viewed", SESSION_ID, journeyId, payload));

		ArgumentCaptor<EventLog> saved = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository).save(saved.capture());
		assertThat(saved.getValue().getUserId()).isEqualTo(USER_ID);
		assertThat(saved.getValue().getSessionId()).isEqualTo(SESSION_ID);
		assertThat(saved.getValue().getJourneyId()).isEqualTo(journeyId);
		assertThat(saved.getValue().getEventType()).isEqualTo("local_poi_viewed");
		assertThat(saved.getValue().getPayload()).isEqualTo(payload.toString());
		verify(currentUserProvider).assertOwner(USER_ID);
	}

	@Test
	@DisplayName("AC-EV-D2 payload 가 객체가 아니면 INVALID_REQUEST 이고 세션·Journey 조회와 save 를 부르지 않는다")
	void invalidPayloadStopsBeforeLookups() {
		given(currentUserProvider.require()).willReturn(new CurrentUser(USER_ID, false));
		EventLogRequestDto request = new EventLogRequestDto("story_rated", SESSION_ID, UUID.randomUUID(),
				MAPPER.readTree("[1,2]"));

		assertThatThrownBy(() -> eventLogService.record(request)).isInstanceOf(BusinessException.class)
				.satisfies(e -> assertThat(((BusinessException) e).errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST))
				.hasMessage("payload: JSON 객체여야 합니다.");

		verify(sessionConditionService, never()).getOwnedSession(anyString());
		verify(journeyRepository, never()).findById(any());
		verify(eventLogRepository, never()).save(any());
	}

	@Test
	@DisplayName("AC-EV-D2 payload 가 4KB 를 넘으면 INVALID_REQUEST 이고 세션·Journey 조회와 save 를 부르지 않는다")
	void oversizedPayloadStopsBeforeLookups() {
		given(currentUserProvider.require()).willReturn(new CurrentUser(USER_ID, false));
		String filler = "a".repeat(EventLogService.MAX_PAYLOAD_BYTES);
		EventLogRequestDto request = new EventLogRequestDto("story_rated", SESSION_ID, UUID.randomUUID(),
				MAPPER.readTree("{\"memo\":\"" + filler + "\"}"));

		assertThatThrownBy(() -> eventLogService.record(request)).isInstanceOf(BusinessException.class)
				.hasMessage("payload: 4KB 이하여야 합니다.");

		verify(sessionConditionService, never()).getOwnedSession(anyString());
		verify(journeyRepository, never()).findById(any());
		verify(eventLogRepository, never()).save(any());
	}

	@Test
	@DisplayName("AC-EV-D3 sessionId·journeyId 가 null 이면 getOwnedSession·findById 를 부르지 않고 save 만 1회 부른다")
	void nullTargetsSkipOwnershipLookups() {
		given(currentUserProvider.require()).willReturn(new CurrentUser(USER_ID, true));

		eventLogService.record(new EventLogRequestDto("journey_saved", null, null, null));

		verify(sessionConditionService, never()).getOwnedSession(anyString());
		verify(journeyRepository, never()).findById(any());
		ArgumentCaptor<EventLog> saved = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository).save(saved.capture());
		assertThat(saved.getValue().getPayload()).isNull();
		assertThat(saved.getValue().getSessionId()).isNull();
		assertThat(saved.getValue().getJourneyId()).isNull();
	}
}
