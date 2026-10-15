package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.pipeline.port.RatingWeightProvider;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * 편집 적용의 커밋 경계(AC-ED-A4, S8, R10). ReasonGenerationRunner 를 mock 으로 바꾼 별도 컨텍스트라 실행기를 거치지 않고,
 * 커밋 직후 요청 스레드에서 runEdited 가 불리는지를 동기적으로 확인한다(sleep 없음). 로그 INSERT 실패는 DB 트리거로
 * 주입하므로 실제 롤백을 본다.
 */
@DisplayName("편집 적용의 커밋 경계 (통합: ReasonGenerationRunner mock, DB 트리거로 로그 실패 주입)")
class JourneyEditCommitBoundaryIntegrationTest extends JourneyEditIntegrationSupport {

	@MockitoBean
	private ReasonGenerationRunner runner;
	@MockitoSpyBean
	private RatingWeightProvider ratingWeightProvider;

	@AfterEach
	void dropFailureTriggers() {
		jdbc.execute("drop trigger if exists test_block_edit_log on journey_edit_log");
		jdbc.execute("drop trigger if exists test_block_removed_event on event_log");
		jdbc.execute("drop function if exists test_block_write()");
	}

	private void blockInserts(String table, String whenClause) {
		jdbc.execute("""
				create or replace function test_block_write() returns trigger as $$
				begin
				    raise exception 'blocked by test';
				end;
				$$ language plpgsql
				""");
		String triggerName = table.equals("journey_edit_log") ? "test_block_edit_log" : "test_block_removed_event";
		jdbc.execute("create trigger " + triggerName + " before insert on " + table + " for each row " + whenClause
				+ " execute function test_block_write()");
	}

	// ---- S8 ----

	@Test
	@DisplayName("AC-ED-S8 커밋 직후 runEdited 가 정확히 1회 호출되고 인자 snapshot 이 응답과 같으며, 호출 시점에 다른 커넥션으로 새 journey_item 행이 보인다(커밋 후)")
	void handsOverExactlyOnceAfterCommit() throws Exception {
		EditCase editCase = newEditCase();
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

		JsonNode data = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 5))), 200);

		ArgumentCaptor<JourneyEditedEvent> captor = ArgumentCaptor.forClass(JourneyEditedEvent.class);
		verify(runner, times(1)).runEdited(captor.capture());
		JourneyEditedEvent event = captor.getValue();
		assertThat(event.journeyId()).isEqualTo(editCase.journey().journeyId());
		assertThat(event.userId()).isEqualTo(editCase.owner().userId());
		assertThat(event.sessionId()).isEqualTo(editCase.sessionId());
		assertThat(event.snapshot().reasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(event.snapshot().items()).hasSize(6);
		assertThat(event.snapshot().items().get(5).itemId()).isEqualTo(data.get("items").get(5).get("itemId").longValue());
		assertThat(event.snapshot().items().get(5).seqNo()).isEqualTo(6);
		assertThat(event.targetItemIds()).containsExactly(data.get("items").get(5).get("itemId").longValue());
		assertThat(event.revision()).isEqualTo(editLogs(editCase.id()).get(0).logId());
		verify(runner, times(1)).noteEditRevision(editCase.journey().journeyId(), event.revision());
		assertThat(newRowVisible.get()).as("호출 시점에 다른 커넥션으로 새 행이 보인다").isTrue();
		assertThat(reasonGeneration.count()).as("mock 러너라 포트는 호출되지 않는다").isZero();
	}

	@Test
	@DisplayName("AC-ED-S8 대상이 없는 편집(REMOVE·REORDER 만, 편집 전 DONE)에서는 runEdited·noteEditRevision 이 0회다")
	void noTargetsMeansNoHandover() throws Exception {
		EditCase editCase = newEditCase();

		ApiJson.successData(applyEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(3)))), 200);

		verify(runner, never()).runEdited(any(JourneyEditedEvent.class));
		verify(runner, never()).noteEditRevision(any(UUID.class), anyLong());
	}

	// ---- A4 ----

	@Test
	@DisplayName("AC-ED-A4 journey_edit_log INSERT 가 실패하면 항목 변경·reason_status 전이가 모두 롤백되고 runEdited 는 0회다. 트리거를 걷으면 같은 요청이 200 이다")
	void editLogFailureRollsEverythingBack() throws Exception {
		EditCase editCase = newEditCase();
		String before = stateOf(editCase.id());
		blockInserts("journey_edit_log", "");

		MvcResult failed = applyEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 5)));

		ApiJson.errorWithDefaultMessage(failed, ErrorCode.INTERNAL_ERROR);
		assertThat(stateOf(editCase.id())).as("항목·헤더·reason_status 모두 그대로").isEqualTo(before);
		assertThat(itemRows(editCase.id())).hasSize(5);
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
		verify(runner, never()).runEdited(any(JourneyEditedEvent.class));
		verify(runner, never()).noteEditRevision(any(UUID.class), anyLong());

		dropFailureTriggers();
		JsonNode data = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 5))), 200);

		assertThat(data.get("items").size()).isEqualTo(6);
		verify(runner, times(1)).runEdited(any(JourneyEditedEvent.class));
	}

	@Test
	@DisplayName("AC-ED-A4 REMOVE 의 event_log INSERT 가 실패해도 삭제·재번호·edit_log 가 모두 롤백된다")
	void eventLogFailureRollsEverythingBack() throws Exception {
		EditCase editCase = newEditCase();
		String before = stateOf(editCase.id());
		blockInserts("event_log", "when (new.event_type = 'journey_item_removed')");

		MvcResult failed = applyEdit(editCase.token(), editCase.id(),
				ops(removeOp(editCase.itemId(3)), addOp(spot(6), 4)));

		ApiJson.errorWithDefaultMessage(failed, ErrorCode.INTERNAL_ERROR);
		assertThat(stateOf(editCase.id())).isEqualTo(before);
		assertThat(editLogs(editCase.id())).isEmpty();
		assertThat(itemRows(editCase.id())).extracting(ItemRow::itemId).contains(editCase.itemId(3));
		verify(runner, never()).runEdited(any(JourneyEditedEvent.class));

		dropFailureTriggers();
		ApiJson.successData(applyEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(3)))), 200);
		assertThat(eventRows(editCase.id(), "journey_item_removed")).hasSize(1);
	}

	// ---- R10 ----

	@Test
	@DisplayName("AC-ED-R10 편집 경로(미리보기·적용)는 엔진 plan 을 쓰지 않는다: RatingWeightProvider.weightOf 0회")
	void editPathDoesNotUseEnginePlan() throws Exception {
		EditCase editCase = newEditCase();

		ApiJson.successData(previewEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(3)),
				replaceOp(editCase.itemId(2), spot(6)))), 200);
		ApiJson.successData(applyEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(3)),
				replaceOp(editCase.itemId(2), spot(6)))), 200);

		verify(ratingWeightProvider, never()).weightOf(any(), any());
	}
}
