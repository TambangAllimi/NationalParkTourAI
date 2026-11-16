package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.service.JourneyEditedEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * 재계획 확정의 커밋 경계(AC-RP-S2, A7). ReasonGenerationRunner 를 mock 으로 바꾼 별도 컨텍스트라 실행기를 거치지 않고
 * 커밋 직후 요청 스레드에서 runEdited 가 불리는지를 동기적으로 확인한다(sleep 없음). 로그 INSERT 실패는 DB 트리거로
 * 주입하므로 실제 롤백을 본다.
 */
@DisplayName("재계획 확정의 커밋 경계 (통합: ReasonGenerationRunner mock, DB 트리거로 로그 실패 주입)")
class ReplanCommitBoundaryIntegrationTest extends ReplanIntegrationSupport {

	@MockitoBean
	private ReasonGenerationRunner runner;

	@AfterEach
	void dropFailureTriggers() {
		jdbc.execute("drop trigger if exists test_block_replan_log on journey_edit_log");
		jdbc.execute("drop function if exists test_block_replan_write()");
	}

	private void blockEditLogInserts() {
		jdbc.execute("""
				create or replace function test_block_replan_write() returns trigger as $$
				begin
				    raise exception 'blocked by test';
				end;
				$$ language plpgsql
				""");
		jdbc.execute("create trigger test_block_replan_log before insert on journey_edit_log for each row "
				+ "execute function test_block_replan_write()");
	}

	@Test
	@DisplayName("AC-RP-S2 커밋 직후 runEdited 가 정확히 1회 호출되고 targetItemIds == 새 itemId 전부, snapshot 이 응답과 같으며 호출 시점에 다른 커넥션으로 새 행이 보인다(커밋 후)")
	void handsOverExactlyOnceAfterCommit() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(poolWithFrozenPlaces());
		AtomicReference<Boolean> newRowVisible = new AtomicReference<>();
		doAnswer(invocation -> {
			JourneyEditedEvent event = invocation.getArgument(0);
			Long newItemId = event.targetItemIds().iterator().next();
			Integer rows = CompletableFuture.supplyAsync(() -> jdbc.queryForObject(
					"select count(*) from journey_item where item_id = ?", Integer.class, newItemId))
					.get(10, TimeUnit.SECONDS);
			newRowVisible.set(rows != null && rows == 1);
			return null;
		}).when(runner).runEdited(any(JourneyEditedEvent.class));

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.ADD_REST).at("11:10"));

		ArgumentCaptor<JourneyEditedEvent> captor = ArgumentCaptor.forClass(JourneyEditedEvent.class);
		verify(runner, times(1)).runEdited(captor.capture());
		JourneyEditedEvent event = captor.getValue();
		Set<Long> newIds = new HashSet<>(newItemIds(data.get("items")));
		assertThat(newIds).isNotEmpty();
		assertThat(event.journeyId()).isEqualTo(editCase.journey().journeyId());
		assertThat(event.userId()).isEqualTo(editCase.owner().userId());
		assertThat(event.sessionId()).isEqualTo(editCase.sessionId());
		assertThat(event.targetItemIds()).isEqualTo(newIds);
		assertThat(event.snapshot().reasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(event.snapshot().items()).hasSize(data.get("items").size());
		for (int index = 0; index < data.get("items").size(); index++) {
			assertThat(event.snapshot().items().get(index).seqNo()).isEqualTo(index + 1);
			if (!data.get("items").get(index).get("itemId").isNull()) {
				assertThat(event.snapshot().items().get(index).itemId())
						.isEqualTo(data.get("items").get(index).get("itemId").longValue());
			}
		}
		assertThat(event.revision()).isEqualTo(editLogs(editCase.id()).get(0).logId());
		verify(runner, times(1)).noteEditRevision(editCase.journey().journeyId(), event.revision());
		assertThat(newRowVisible.get()).as("호출 시점에 다른 커넥션으로 새 행이 보인다").isTrue();
		assertThat(reasonGeneration.count()).as("mock 러너라 포트는 호출되지 않는다").isZero();
	}

	@Test
	@DisplayName("AC-RP-S2 확정 전 reason_status 가 FAILED 이면 이유가 NULL 인 동결 항목도 재생성 대상에 더해지고, 이유가 있는 동결 항목은 대상이 아니다")
	void nullReasonFrozenItemsAreBackfilledWhenPreviousStatusWasNotDone() throws Exception {
		EditCase editCase = newReplanCase(EditFixtures.scenario().completed(1, 2).reasonStatus(ReasonStatus.FAILED));
		usePool(poolWithFrozenPlaces());
		jdbc.update("update journey_item set recommend_reason = null where item_id = ?", editCase.itemId(1));

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		ArgumentCaptor<JourneyEditedEvent> captor = ArgumentCaptor.forClass(JourneyEditedEvent.class);
		verify(runner, times(1)).runEdited(captor.capture());
		Set<Long> expected = new HashSet<>(newItemIds(data.get("items")));
		expected.add(editCase.itemId(1));
		assertThat(captor.getValue().targetItemIds()).isEqualTo(expected).doesNotContain(editCase.itemId(2));
	}

	@Test
	@DisplayName("AC-RP-S2 제안·검증 실패·충돌에서는 runEdited·noteEditRevision 이 0회다(커밋 전·롤백 시 이벤트 없음)")
	void proposalsAndRejectionsNeverHandOver() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(poolWithFrozenPlaces());

		proposed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));
		ApiJson.error(confirm(editCase, Req.of(ReplanReason.DELAY).at("10:00")), ErrorCode.INVALID_REQUEST);
		usePool(List.of());
		ApiJson.error(confirm(editCase, Req.of(ReplanReason.DELAY).at("11:10")), ErrorCode.INVALID_REQUEST);

		verify(runner, never()).runEdited(any(JourneyEditedEvent.class));
		verify(runner, never()).noteEditRevision(any(UUID.class), anyLong());
	}

	@Test
	@DisplayName("AC-RP-A7 journey_edit_log INSERT 가 실패하면 항목 교체·헤더·reason_status 전이가 모두 롤백되고 runEdited 는 0회다. 트리거를 걷으면 같은 요청이 200 이다")
	void editLogFailureRollsEverythingBack() throws Exception {
		EditCase editCase = newReplanCase(EditFixtures.scenario());
		usePool(richPool());
		String before = stateOf(editCase.id());
		blockEditLogInserts();

		MvcResult failed = confirm(editCase, Req.of(ReplanReason.DELAY).at("09:30"));

		ApiJson.errorWithDefaultMessage(failed, ErrorCode.INTERNAL_ERROR);
		assertThat(stateOf(editCase.id())).as("항목·헤더(departure_time 포함)·reason_status 모두 그대로").isEqualTo(before);
		assertThat(itemRows(editCase.id())).hasSize(5);
		assertThat(itemRows(editCase.id())).extracting(ItemRow::addedVia).containsOnly("initial");
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
		verify(runner, never()).runEdited(any(JourneyEditedEvent.class));
		verify(runner, never()).noteEditRevision(any(UUID.class), anyLong());

		dropFailureTriggers();
		JsonNode data = ApiJson.successData(confirm(editCase, Req.of(ReplanReason.DELAY).at("09:30")), 200);

		assertThat(data.get("items").size()).isGreaterThan(0);
		verify(runner, times(1)).runEdited(any(JourneyEditedEvent.class));
		assertThat(editLogs(editCase.id())).hasSize(1);
	}
}
