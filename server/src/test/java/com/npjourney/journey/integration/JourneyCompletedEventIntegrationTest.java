package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * 종료 이벤트 journey_completed(AC-MG-E1~E4·E6·E7, 통합). 롤백(E5)은 {@link JourneyCompletedRollbackIntegrationTest},
 * 동시 종료(E10)는 {@link JourneyStartConcurrencyIntegrationTest}, payload 문자열(E8)·호출 순서(E9)는 단위 테스트가 본다.
 * payload 는 jsonb 라 DB 에서 읽은 키 순서는 보장되지 않으므로 키 집합·값·타입만 확인한다.
 */
@DisplayName("종료 이벤트 journey_completed (통합: 실제 Security·PostgreSQL, 직접 삽입 픽스처)")
class JourneyCompletedEventIntegrationTest extends ManageIntegrationSupport {

	private static final List<String> PAYLOAD_KEYS = List.of("completedItemCount", "journeyId", "totalItemCount");

	private MvcResult complete(Caller caller, UUID journeyId) throws Exception {
		return patchStatusTo(caller.token(), journeyId.toString(), "COMPLETED");
	}

	private EventRow onlyEventOf(UUID journeyId) {
		List<EventRow> events = completedEvents(journeyId);
		assertThat(events).as("journey %s 의 journey_completed 행", journeyId).hasSize(1);
		return events.get(0);
	}

	private static void assertCounts(JsonNode payload, int completed, int total) {
		assertThat(payload.get("completedItemCount").isNumber()).as("completedItemCount 는 JSON 숫자").isTrue();
		assertThat(payload.get("totalItemCount").isNumber()).as("totalItemCount 는 JSON 숫자").isTrue();
		assertThat(payload.get("completedItemCount").intValue()).as("completedItemCount").isEqualTo(completed);
		assertThat(payload.get("totalItemCount").intValue()).as("totalItemCount").isEqualTo(total);
	}

	// ---- E1 ----

	@Test
	@DisplayName("AC-MG-E1 진행중 → 종료 200 이면 event_log 에 journey_completed 행이 정확히 1개: user_id=토큰 sub, session_id=Journey 의 세션, payload 키 3개, journeyId 는 문자열·두 개수는 숫자")
	void completingWritesExactlyOneEvent() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID id = insertJourney(owner.userId(), sessionId, LABEL_IN_PROGRESS, 5, 3);

		ApiJson.successData(complete(owner, id), 200);

		EventRow event = onlyEventOf(id);
		assertThat(event.eventType()).isEqualTo(JOURNEY_COMPLETED);
		assertThat(event.userId()).isEqualTo(JwtTestSupport.decode(owner.token()).getSubject()).isEqualTo(owner.userId());
		assertThat(event.sessionId()).isEqualTo(sessionId);
		assertThat(event.journeyId()).isEqualTo(id);
		assertThat(ApiJson.keys(event.payload())).containsExactlyElementsOf(PAYLOAD_KEYS);
		assertThat(event.payload().get("journeyId").isString()).isTrue();
		assertThat(event.payload().get("journeyId").stringValue()).isEqualTo(id.toString());
		assertCounts(event.payload(), 3, 5);
		assertThat(statusLabelOf(id)).isEqualTo(LABEL_COMPLETED);
	}

	// ---- E2 ----

	@Test
	@DisplayName("AC-MG-E2 완료 항목 수 그대로 기록한다: 5개 중 3개 → 3/5, 완료 0개 → 0/3, 전부 완료 → 4/4")
	void countsFollowCompletedItems() throws Exception {
		Caller owner = newGuest();
		UUID threeOfFive = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS, 5, 3);
		UUID none = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS, 3, 0);
		UUID all = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS, 4, 4);

		ApiJson.successData(complete(owner, threeOfFive), 200);
		ApiJson.successData(complete(owner, none), 200);
		ApiJson.successData(complete(owner, all), 200);

		assertCounts(onlyEventOf(threeOfFive).payload(), 3, 5);
		assertCounts(onlyEventOf(none).payload(), 0, 3);
		assertCounts(onlyEventOf(all).payload(), 4, 4);
	}

	@Test
	@DisplayName("AC-MG-E2 항목이 없는 Journey(header only)는 0/0 으로 기록된다")
	void journeyWithoutItemsIsZeroOverZero() throws Exception {
		Caller owner = newGuest();
		UUID empty = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS, 0, 0);

		ApiJson.successData(complete(owner, empty), 200);

		assertCounts(onlyEventOf(empty).payload(), 0, 0);
	}

	@Test
	@DisplayName("AC-MG-E2 시작 후 완료했다가 해제한 항목은 세지 않는다: 4개 중 2개 완료, 1개 해제 → 1/4")
	void uncompletedItemsAreNotCounted() throws Exception {
		Caller owner = newGuest();
		UUID id = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS, 4, 0);
		List<ItemRow> items = itemRows(id.toString());
		ApiJson.successData(completeItem(owner.token(), id.toString(), items.get(0).itemId()), 200);
		ApiJson.successData(completeItem(owner.token(), id.toString(), items.get(1).itemId()), 200);
		ApiJson.successData(uncompleteItem(owner.token(), id.toString(), items.get(1).itemId()), 200);

		ApiJson.successData(complete(owner, id), 200);

		assertCounts(onlyEventOf(id).payload(), 1, 4);
	}

	// ---- E3 ----

	@Test
	@DisplayName("AC-MG-E3 시작 전이·메모·항목 완료 토글은 journey_completed 행을 만들지 않는다(0행)")
	void nonCompletingOperationsWriteNoCompletedEvent() throws Exception {
		Caller owner = newGuest();
		UUID id = insertJourney(owner.userId(), null, LABEL_PLANNING, 3, 0);
		int before = eventRowsOfUser(owner.userId());

		ApiJson.successData(patchStatusTo(owner.token(), id.toString(), "IN_PROGRESS"), 200);
		ApiJson.successData(putMemoText(owner.token(), id.toString(), "메모"), 200);
		long itemId = itemRows(id.toString()).get(0).itemId();
		ApiJson.successData(completeItem(owner.token(), id.toString(), itemId), 200);
		ApiJson.successData(uncompleteItem(owner.token(), id.toString(), itemId), 200);

		assertThat(completedEventCount(id)).isZero();
		assertThat(eventRowsOfUser(owner.userId())).as("이 사용자의 다른 이벤트 행도 늘지 않는다").isEqualTo(before);
	}

	// ---- E4 ----

	@Test
	@DisplayName("AC-MG-E4 이미 종료된 Journey 를 다시 종료하면 409 기본 메시지이고 journey_completed 행은 늘지 않는다(1행 그대로)")
	void completingAgainConflictsWithoutAnotherEvent() throws Exception {
		Caller owner = newGuest();
		UUID id = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);
		ApiJson.successData(complete(owner, id), 200);
		assertThat(completedEventCount(id)).as("첫 종료 뒤").isEqualTo(1);

		MvcResult again = complete(owner, id);

		ApiJson.errorWithDefaultMessage(again, ErrorCode.INVALID_STATUS_TRANSITION);
		assertThat(completedEventCount(id)).as("재종료 뒤").isEqualTo(1);
		assertThat(statusLabelOf(id)).isEqualTo(LABEL_COMPLETED);
	}

	@Test
	@DisplayName("AC-MG-E4 건너뛰기(계획중 → 종료) 409 는 journey_completed 행을 만들지 않는다(0행)")
	void skippingStartConflictsWithoutEvent() throws Exception {
		Caller owner = newGuest();
		UUID id = insertJourney(owner.userId(), null, LABEL_PLANNING);

		MvcResult skipped = complete(owner, id);

		ApiJson.errorWithDefaultMessage(skipped, ErrorCode.INVALID_STATUS_TRANSITION);
		assertThat(completedEventCount(id)).isZero();
		assertThat(statusLabelOf(id)).isEqualTo(LABEL_PLANNING);
	}

	// ---- E6 ----

	@Test
	@DisplayName("AC-MG-E6 session_id 가 NULL 인 Journey 를 종료하면 행의 session_id 는 NULL 이고 payload 형식은 같다")
	void journeyWithoutSessionWritesNullSessionColumn() throws Exception {
		Caller owner = newGuest();
		UUID id = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS, 3, 1);

		ApiJson.successData(complete(owner, id), 200);

		EventRow event = onlyEventOf(id);
		assertThat(event.sessionId()).isNull();
		assertThat(event.userId()).isEqualTo(owner.userId());
		assertThat(ApiJson.keys(event.payload())).containsExactlyElementsOf(PAYLOAD_KEYS);
		assertCounts(event.payload(), 1, 3);
	}

	// ---- T1 (전이 부분) ----

	@Test
	@DisplayName("AC-MG-T1 시작·종료 전이 뒤 GET /journeys/{id} 의 createdAt·updatedAt·timing·항목 시각이 모두 +09:00 이다(승격 후 확인은 프로필 승격 테스트가 한다)")
	void timestampsStayInKoreanOffsetAfterTransitions() throws Exception {
		Caller owner = newGuest();
		UUID id = insertJourney(owner.userId(), null, LABEL_PLANNING, 3, 0);

		ApiJson.successData(patchStatusTo(owner.token(), id.toString(), "IN_PROGRESS"), 200);
		assertAllTimestampsAreKst(ApiJson.successData(getJourney(owner.token(), id.toString()), 200));
		ApiJson.successData(complete(owner, id), 200);
		JsonNode detail = ApiJson.successData(getJourney(owner.token(), id.toString()), 200);

		assertAllTimestampsAreKst(detail);
		assertThat(detail.get("updatedAt").stringValue()).endsWith("+09:00");
		assertThat(detail.get("items").get(0).get("arrivalTime").stringValue()).endsWith("+09:00");
	}

	// ---- E7 ----

	@Test
	@DisplayName("AC-MG-E7 남의 Journey 종료 시도 403 은 journey_completed 행을 만들지 않고, 정상 종료한 payload 에는 사용자 id·세션 id·장소명이 없다")
	void strangerCannotCompleteAndPayloadHasNoIdentifiers() throws Exception {
		Caller owner = newGuest();
		Caller stranger = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID id = insertJourney(owner.userId(), sessionId, LABEL_IN_PROGRESS, 3, 2);

		ApiJson.error(complete(stranger, id), ErrorCode.FORBIDDEN);
		assertThat(completedEventCount(id)).as("403 뒤").isZero();
		assertThat(statusLabelOf(id)).isEqualTo(LABEL_IN_PROGRESS);

		ApiJson.successData(complete(owner, id), 200);

		String payloadText = onlyEventOf(id).payload().toString();
		assertThat(payloadText).doesNotContain(owner.userId()).doesNotContain(sessionId).doesNotContain("장소-");
	}
}
