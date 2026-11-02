package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.journey.recovery.StalePendingReasonSweeper;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 기동 시 PENDING 고착 정리(AC-MG-S1~S5, S9, S12 일부, 통합). 시계는 {@code Clock.fixed} 로 고정해 sweep() 을 직접
 * 호출한다. 기준 시각을 2025-06-01 로 잡아 다른 테스트가 만든 행(updated_at 이 2026 년 이후)을 건드리지 않고, 공유 DB 에
 * 이 클래스의 이전 테스트가 남긴 행이 있어도 자신의 행 id 만 단언한다.
 */
@DisplayName("PENDING 고착 정리 (통합: Clock.fixed 로 sweep() 직접 호출, 직접 삽입 픽스처)")
class StalePendingSweepIntegrationTest extends ManageIntegrationSupport {

	private static final Instant NOW = Instant.parse("2025-06-01T03:00:00Z");
	private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final String STATUS_PENDING = ReasonStatus.PENDING.dbValue();
	private static final String STATUS_DONE = ReasonStatus.DONE.dbValue();
	private static final String STATUS_FAILED = ReasonStatus.FAILED.dbValue();

	@Autowired
	private JourneyService journeyService;

	private StalePendingReasonSweeper sweeper() {
		return new StalePendingReasonSweeper(journeyService, FIXED_CLOCK);
	}

	private static OffsetDateTime agoOf(Duration age) {
		return OffsetDateTime.ofInstant(NOW.minus(age), ZoneOffset.UTC);
	}

	/** reason_status 와 updated_at(NOW - age)을 지정한 Journey. itemReasons 는 항목별 recommend_reason(null 허용). */
	private UUID insertAged(String ownerUserIdOrNull, String sessionIdOrNull, String reasonStatus, Duration age,
			String... itemReasons) {
		JourneySpec spec = JourneySpec.of(ownerUserIdOrNull).withSessionId(sessionIdOrNull)
				.withReasonStatus(reasonStatus).withUpdatedAt(agoOf(age));
		List<ItemSpec> items = new ArrayList<>();
		for (int index = 0; index < itemReasons.length; index++) {
			items.add(ItemSpec.standard(index + 1, index == itemReasons.length - 1)
					.withRecommendReason(itemReasons[index]));
		}
		return fixtures.insertJourneyWithItems(spec, items);
	}

	private UUID insertAged(String ownerUserIdOrNull, String sessionIdOrNull, String reasonStatus, Duration age) {
		return insertAged(ownerUserIdOrNull, sessionIdOrNull, reasonStatus, age, (String) null, null, null);
	}

	private String reasonStatusOf(UUID journeyId) {
		return journeyRow(journeyId.toString()).reasonStatus();
	}

	private List<String> itemReasonsOf(UUID journeyId) {
		return itemRows(journeyId.toString()).stream().map(ItemRow::recommendReason).toList();
	}

	// ---- S1 ----

	@Test
	@DisplayName("AC-MG-S1 updated_at 이 now-6분인 PENDING 은 sweep() 후 FAILED 이고 reason_generation_failed 1행(user_id·session_id·journey_id, payload {journeyId, cause=STALE_PENDING})이 생기며 반환값에 포함된다")
	void stalePendingBecomesFailedWithOneEvent() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID stale = insertAged(owner.userId(), sessionId, STATUS_PENDING, Duration.ofMinutes(6));

		int swept = sweeper().sweep();

		assertThat(swept).as("반환값(FAILED 로 바꾼 건수)에 포함").isGreaterThanOrEqualTo(1);
		assertThat(reasonStatusOf(stale)).isEqualTo(STATUS_FAILED);
		List<FailureEvent> events = failureEvents(stale.toString());
		assertThat(events).hasSize(1);
		FailureEvent event = events.get(0);
		assertThat(event.userId()).isEqualTo(owner.userId());
		assertThat(event.sessionId()).isEqualTo(sessionId);
		assertThat(event.journeyId()).isEqualTo(stale);
		assertThat(ApiJson.keys(event.payload())).containsExactly("cause", "journeyId");
		assertThat(event.payload().get("journeyId").stringValue()).isEqualTo(stale.toString());
		assertThat(event.payload().get("cause").stringValue()).isEqualTo(ReasonFailureCause.STALE_PENDING.name())
				.isEqualTo("STALE_PENDING");
	}

	@Test
	@DisplayName("AC-MG-S1 오래된 PENDING 여러 건은 한 번의 sweep() 으로 모두 FAILED 가 되고 건마다 이벤트 1행이다")
	void severalStaleJourneysAreAllSwept() throws Exception {
		Caller owner = newGuest();
		UUID older = insertAged(owner.userId(), null, STATUS_PENDING, Duration.ofHours(3));
		UUID stale = insertAged(owner.userId(), null, STATUS_PENDING, Duration.ofMinutes(6));

		int swept = sweeper().sweep();

		assertThat(swept).isGreaterThanOrEqualTo(2);
		assertThat(reasonStatusOf(older)).isEqualTo(STATUS_FAILED);
		assertThat(reasonStatusOf(stale)).isEqualTo(STATUS_FAILED);
		assertThat(failureEvents(older.toString())).hasSize(1);
		assertThat(failureEvents(stale.toString())).hasSize(1);
	}

	// ---- S2 ----

	@Test
	@DisplayName("AC-MG-S2 now-1분 PENDING 은 PENDING 그대로(updated_at 불변)이고 이벤트 0행이다")
	void recentPendingIsLeftAlone() throws Exception {
		Caller owner = newGuest();
		UUID recent = insertAged(owner.userId(), null, STATUS_PENDING, Duration.ofMinutes(1));
		OffsetDateTime updatedBefore = updatedAtOf(recent.toString());

		sweeper().sweep();

		assertThat(reasonStatusOf(recent)).isEqualTo(STATUS_PENDING);
		assertThat(updatedAtOf(recent.toString())).isEqualTo(updatedBefore);
		assertThat(failureEvents(recent.toString())).isEmpty();
	}

	@Test
	@DisplayName("AC-MG-S2 경계: 정확히 now-5분은 오래된 것이 아니라 불변이고, now-5분-1초는 FAILED 가 된다")
	void boundaryIsExclusive() throws Exception {
		Caller owner = newGuest();
		UUID exactlyFive = insertAged(owner.userId(), null, STATUS_PENDING, Duration.ofMinutes(5));
		UUID justOver = insertAged(owner.userId(), null, STATUS_PENDING, Duration.ofMinutes(5).plusSeconds(1));
		OffsetDateTime exactUpdatedBefore = updatedAtOf(exactlyFive.toString());

		sweeper().sweep();

		assertThat(reasonStatusOf(exactlyFive)).as("정확히 5분 전").isEqualTo(STATUS_PENDING);
		assertThat(updatedAtOf(exactlyFive.toString())).isEqualTo(exactUpdatedBefore);
		assertThat(failureEvents(exactlyFive.toString())).isEmpty();
		assertThat(reasonStatusOf(justOver)).as("5분 1초 전").isEqualTo(STATUS_FAILED);
		assertThat(failureEvents(justOver.toString())).hasSize(1);
	}

	// ---- S3 ----

	@Test
	@DisplayName("AC-MG-S3 오래된 DONE·FAILED Journey 는 상태·updated_at·이벤트 모두 불변이다")
	void oldDoneAndFailedAreUntouched() throws Exception {
		Caller owner = newGuest();
		UUID done = insertAged(owner.userId(), null, STATUS_DONE, Duration.ofDays(2));
		UUID failed = insertAged(owner.userId(), null, STATUS_FAILED, Duration.ofDays(2));
		OffsetDateTime doneUpdated = updatedAtOf(done.toString());
		OffsetDateTime failedUpdated = updatedAtOf(failed.toString());

		sweeper().sweep();

		assertThat(reasonStatusOf(done)).isEqualTo(STATUS_DONE);
		assertThat(reasonStatusOf(failed)).isEqualTo(STATUS_FAILED);
		assertThat(updatedAtOf(done.toString())).isEqualTo(doneUpdated);
		assertThat(updatedAtOf(failed.toString())).isEqualTo(failedUpdated);
		assertThat(failureEvents(done.toString())).isEmpty();
		assertThat(failureEvents(failed.toString())).isEmpty();
	}

	// ---- S4 ----

	@Test
	@DisplayName("AC-MG-S4 정리 대상 Journey 의 journey_item.recommend_reason 은 정리 전과 같다(값은 값 그대로, null 은 null)")
	void itemReasonsAreNotTouched() throws Exception {
		Caller owner = newGuest();
		UUID stale = insertAged(owner.userId(), null, STATUS_PENDING, Duration.ofMinutes(30), "기존 이유 A", null,
				"기존 이유 C");
		List<String> before = itemReasonsOf(stale);
		List<ItemRow> itemsBefore = itemRows(stale.toString());
		assertThat(before).containsExactly("기존 이유 A", null, "기존 이유 C");

		sweeper().sweep();

		assertThat(reasonStatusOf(stale)).isEqualTo(STATUS_FAILED);
		assertThat(itemReasonsOf(stale)).isEqualTo(before);
		assertThat(itemRows(stale.toString())).isEqualTo(itemsBefore);
	}

	// ---- S5 ----

	@Test
	@DisplayName("AC-MG-S5 journey_edit_log 행이 있는 오래된 PENDING(편집 후 Step E 대기)도 FAILED 가 되고 이벤트 1행이 생긴다")
	void editedStalePendingIsAlsoSwept() throws Exception {
		Caller owner = newGuest();
		UUID edited = insertAged(owner.userId(), null, STATUS_PENDING, Duration.ofMinutes(10));
		jdbc.update("insert into journey_edit_log (journey_id, edit_type) values (cast(? as uuid), 'manual_edit')",
				edited.toString());

		sweeper().sweep();

		assertThat(reasonStatusOf(edited)).isEqualTo(STATUS_FAILED);
		assertThat(failureEvents(edited.toString())).hasSize(1);
	}

	@Test
	@DisplayName("AC-MG-S5 기존 failReasons 는 편집 이력이 있으면 여전히 상태를 PENDING 으로 두고(가드 유지) 이벤트만 남긴다")
	void failReasonsGuardIsUnchanged() throws Exception {
		Caller owner = newGuest();
		UUID edited = insertAged(owner.userId(), null, STATUS_PENDING, Duration.ofMinutes(10));
		jdbc.update("insert into journey_edit_log (journey_id, edit_type) values (cast(? as uuid), 'manual_edit')",
				edited.toString());

		journeyService.failReasons(edited, owner.userId(), null, ReasonFailureCause.STALE_PENDING);

		assertThat(reasonStatusOf(edited)).as("편집 이력이 있으면 failReasons 는 상태를 바꾸지 않는다").isEqualTo(STATUS_PENDING);
	}

	// ---- S9 ----

	@Test
	@DisplayName("AC-MG-S9 소유자 NULL·세션 NULL 인 오래된 PENDING 도 처리되고 이벤트 행의 user_id·session_id 는 NULL 이며 title·memo·status·items 는 불변이다")
	void ownerlessAndSessionlessStaleJourneyIsSwept() throws Exception {
		UUID stale = fixtures.insertJourneyWithItems(JourneySpec.of(null).withReasonStatus(STATUS_PENDING)
				.withMemo("그대로여야 하는 메모").withTitle("그대로여야 하는 제목").withUpdatedAt(agoOf(Duration.ofMinutes(20))), 3);
		JourneyRow rowBefore = journeyRow(stale.toString());
		List<ItemRow> itemsBefore = itemRows(stale.toString());

		sweeper().sweep();

		assertThat(reasonStatusOf(stale)).isEqualTo(STATUS_FAILED);
		List<FailureEvent> events = failureEvents(stale.toString());
		assertThat(events).hasSize(1);
		assertThat(events.get(0).userId()).isNull();
		assertThat(events.get(0).sessionId()).isNull();
		JourneyRow rowAfter = journeyRow(stale.toString());
		assertThat(rowAfter).usingRecursiveComparison().ignoringFields("reasonStatus").isEqualTo(rowBefore);
		assertThat(itemRows(stale.toString())).isEqualTo(itemsBefore);
	}
}
