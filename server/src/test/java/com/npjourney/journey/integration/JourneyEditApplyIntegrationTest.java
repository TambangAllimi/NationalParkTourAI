package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.EditCommitItem;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.Row;
import com.npjourney.journey.integration.EditFixtures.Spot;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * EDT-02 편집 적용(통합). 응답 = DB, 편집 이력·이벤트 로그, 완료 구간 고정, 동시 변경 감지, 쿼리 수를 본다.
 * Step E 스텁은 기본 게이트 닫힘이라 이 클래스의 적용은 PENDING 에서 끝난다(결과는 JourneyEditStepEIntegrationTest).
 */
@DisplayName("EDT-02 편집 적용 (통합: Testcontainers PostgreSQL, Fake 프로필, 구간 표 이동시간)")
class JourneyEditApplyIntegrationTest extends JourneyEditIntegrationSupport {

	private static final String CONFLICT_MESSAGE = "다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.";
	private static final String CLOSED_MESSAGE = "종료된 여행은 수정할 수 없습니다.";

	@Autowired
	private JourneyEditService journeyEditService;
	@Autowired
	private jakarta.persistence.EntityManagerFactory entityManagerFactory;

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	enum Kind {
		REMOVE, REPLACE, REORDER, ADD, MIXED;

		String body(EditCase c) {
			return switch (this) {
				case REMOVE -> ops(removeOp(c.itemId(3)));
				case REPLACE -> ops(replaceOp(c.itemId(2), spot(6)));
				case REORDER -> ops(reorderOp(c.itemId(1), c.itemId(2), c.itemId(4), c.itemId(3), c.itemId(5)));
				case ADD -> ops(addOp(spot(6), 5));
				case MIXED -> ops(removeOp(c.itemId(4)), replaceOp(c.itemId(2), spot(7)), addOp(spot(6), 3));
			};
		}
	}

	private static JsonNode data(MvcResult result) {
		return ApiJson.successData(result, 200);
	}

	private JsonNode applied(EditCase editCase, String body) throws Exception {
		return data(applyEdit(editCase.token(), editCase.id(), body));
	}

	private static String idList(List<ItemRow> rows) {
		return rows.stream().map(row -> row.seqNo() + ":" + row.itemId()).toList().toString();
	}

	// ---- A1: 응답 = DB ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Kind.class)
	@DisplayName("AC-ED-A1 응답이 JourneyResponseDto 17키이고 items 의 seqNo 가 1..n 연속, 값이 DB 행과 같으며 이어 GET 이 같은 내용이다")
	void responseEqualsDatabase(Kind kind) throws Exception {
		EditCase editCase = newEditCase();

		JsonNode data = applied(editCase, kind.body(editCase));

		assertThat(ApiJson.keys(data)).hasSize(17);
		assertResponseMatchesDatabase(data, editCase.id());
		for (int index = 0; index < data.get("items").size(); index++) {
			assertThat(data.get("items").get(index).get("seqNo").intValue()).isEqualTo(index + 1);
		}
		JsonNode fetched = ApiJson.successData(getJourney(editCase.token(), editCase.id()), 200);
		for (String key : List.of("items", "timing", "segments", "routeEstimated", "reasonStatus", "mapRoute",
				"origin", "title", "status", "memo")) {
			assertThat(fetched.get(key)).as("GET 의 %s", key).isEqualTo(data.get(key));
		}
		assertAllTimestampsAreKst(data);
	}

	@Test
	@DisplayName("AC-ED-A1·O3 전체 역순 REORDER 도 uq_journey_item_seq 위반 없이 커밋되고 모든 itemId 가 유지된다")
	void fullReverseReorderCommits() throws Exception {
		EditCase editCase = newEditCase();
		List<Long> before = itemRows(editCase.id()).stream().map(ItemRow::itemId).toList();

		JsonNode data = applied(editCase, ops(reorderOp(editCase.itemId(5), editCase.itemId(4), editCase.itemId(3),
				editCase.itemId(2), editCase.itemId(1))));

		List<ItemRow> rows = itemRows(editCase.id());
		assertThat(rows).extracting(ItemRow::itemId).containsExactly(before.get(4), before.get(3), before.get(2),
				before.get(1), before.get(0));
		assertThat(rows).extracting(ItemRow::seqNo).containsExactly(1, 2, 3, 4, 5);
		assertResponseMatchesDatabase(data, editCase.id());
		assertItemsMatchScenario(data.get("items"), EditFixtures.scenario().spots(5, 4, 3, 2, 1).build());
	}

	// ---- 연산별 영속 결과 ----

	@Test
	@DisplayName("AC-ED-O1 REMOVE 3번: 행이 삭제되고 seqNo 가 1~4, 뒤 항목 시각이 당겨지며 앞 항목 시각은 그대로이고 이유는 보존된다")
	void removePersists() throws Exception {
		EditCase editCase = newEditCase();
		List<ItemRow> before = itemRows(editCase.id());

		applied(editCase, ops(removeOp(editCase.itemId(3))));

		List<ItemRow> after = itemRows(editCase.id());
		assertThat(after).extracting(ItemRow::itemId).containsExactly(before.get(0).itemId(), before.get(1).itemId(),
				before.get(3).itemId(), before.get(4).itemId());
		assertThat(after).extracting(ItemRow::seqNo).containsExactly(1, 2, 3, 4);
		assertThat(after.get(0)).isEqualTo(before.get(0));
		assertThat(after.get(2).arrivalTime().toInstant()).isBefore(before.get(3).arrivalTime().toInstant());
		assertThat(after).extracting(ItemRow::recommendReason).containsExactly(before.get(0).recommendReason(),
				before.get(1).recommendReason(), before.get(3).recommendReason(), before.get(4).recommendReason());
		EditScenario expected = EditFixtures.scenario().spots(1, 2, 4, 5).build();
		for (int index = 0; index < 4; index++) {
			assertThat(after.get(index).arrivalTime().toInstant())
					.isEqualTo(expected.row(index + 1).arrival().toInstant());
			assertThat(after.get(index).departureTime().toInstant())
					.isEqualTo(expected.row(index + 1).departure().toInstant());
		}
	}

	@Test
	@DisplayName("AC-ED-O2 REPLACE 2번: 옛 행 DELETE·새 행 INSERT(새 itemId, added_via=edit, 미완료, 이유 NULL, 체류=정책), 이름·좌표·출처는 장소 스냅샷")
	void replacePersistsAsNewRow() throws Exception {
		EditCase editCase = newEditCase();
		long oldId = editCase.itemId(2);

		JsonNode data = applied(editCase, ops(replaceOp(oldId, spot(6))));

		List<ItemRow> rows = itemRows(editCase.id());
		ItemRow replaced = rows.get(1);
		assertThat(replaced.itemId()).isNotEqualTo(oldId);
		assertThat(rows).extracting(ItemRow::itemId).doesNotContain(oldId);
		assertThat(replaced.seqNo()).isEqualTo(2);
		assertThat(replaced.placeRefId()).isEqualTo(spot(6).placeRefId());
		assertThat(replaced.placeName()).isEqualTo(spot(6).name());
		assertThat(replaced.lat()).isEqualTo(spot(6).point().lat());
		assertThat(replaced.lng()).isEqualTo(spot(6).point().lng());
		assertThat(replaced.category()).isEqualTo(spot(6).category().dbValue());
		assertThat(replaced.source()).isEqualTo(spot(6).source().dbValue());
		assertThat(replaced.addedVia()).isEqualTo(AddedVia.EDIT.dbValue());
		assertThat(replaced.completed()).isFalse();
		assertThat(replaced.recommendReason()).isNull();
		assertThat(replaced.durationMin()).isEqualTo(spot(6).stayMin());
		assertThat(data.get("items").get(1).get("itemId").longValue()).isEqualTo(replaced.itemId());
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("AC-ED-O3 REORDER: 모든 항목의 itemId·이유가 유지되고 seqNo·시각만 요청 순서대로 바뀐다")
	void reorderPersistsKeepingIdentity() throws Exception {
		EditCase editCase = newEditCase();
		List<ItemRow> before = itemRows(editCase.id());

		applied(editCase, Kind.REORDER.body(editCase));

		List<ItemRow> after = itemRows(editCase.id());
		assertThat(after).extracting(ItemRow::itemId).containsExactly(before.get(0).itemId(), before.get(1).itemId(),
				before.get(3).itemId(), before.get(2).itemId(), before.get(4).itemId());
		assertThat(after).extracting(ItemRow::recommendReason).containsExactly(before.get(0).recommendReason(),
				before.get(1).recommendReason(), before.get(3).recommendReason(), before.get(2).recommendReason(),
				before.get(4).recommendReason());
		EditScenario expected = EditFixtures.scenario().spots(1, 2, 4, 3, 5).build();
		for (int index = 0; index < 5; index++) {
			assertThat(after.get(index).arrivalTime().toInstant())
					.isEqualTo(expected.row(index + 1).arrival().toInstant());
		}
	}

	@Test
	@DisplayName("AC-ED-O4 ADD: 새 행(새 itemId, added_via=local_add, 미완료, 이유 NULL)이 afterSeqNo 뒤에 들어가고 체류는 정책 값이다")
	void addPersistsAtPosition() throws Exception {
		EditCase editCase = newEditCase();
		List<Long> before = itemRows(editCase.id()).stream().map(ItemRow::itemId).toList();

		applied(editCase, ops(addOp(spot(6), 2)));

		List<ItemRow> rows = itemRows(editCase.id());
		assertThat(rows).hasSize(6);
		ItemRow added = rows.get(2);
		assertThat(before).doesNotContain(added.itemId());
		assertThat(added.seqNo()).isEqualTo(3);
		assertThat(added.placeRefId()).isEqualTo(spot(6).placeRefId());
		assertThat(added.addedVia()).isEqualTo(AddedVia.LOCAL_ADD.dbValue());
		assertThat(added.completed()).isFalse();
		assertThat(added.recommendReason()).isNull();
		assertThat(added.durationMin()).isEqualTo(spot(6).stayMin());
		assertThat(rows.get(3).itemId()).isEqualTo(before.get(2));
	}

	@Test
	@DisplayName("AC-ED-O5 [REMOVE 1번, ADD after=1] 은 REMOVE 적용 후 목록 기준이라 DB 순서가 [2,6,3,4,5] 다")
	void operationOrderPersists() throws Exception {
		EditCase editCase = newEditCase();

		applied(editCase, ops(removeOp(editCase.itemId(1)), addOp(spot(6), 1)));

		assertThat(itemRows(editCase.id())).extracting(ItemRow::placeRefId).containsExactly(spot(2).placeRefId(),
				spot(6).placeRefId(), spot(3).placeRefId(), spot(4).placeRefId(), spot(5).placeRefId());
	}

	@Test
	@DisplayName("AC-ED-C2 1·2번 완료 상태에서 4번 REMOVE: 1·2번 행은 모든 값이 그대로이고 3번 이후만 재배정된다")
	void completedPrefixRowsAreUntouched() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().restMin(20).completed(1, 2));
		List<ItemRow> before = itemRows(editCase.id());

		applied(editCase, ops(removeOp(editCase.itemId(4))));

		List<ItemRow> after = itemRows(editCase.id());
		assertThat(after.get(0)).isEqualTo(before.get(0));
		assertThat(after.get(1)).isEqualTo(before.get(1));
		assertThat(after).extracting(ItemRow::completed).containsExactly(true, true, false, false);
		EditScenario expected = EditFixtures.scenario().spots(1, 2, 3, 5).restMin(20).completed(1, 2).build();
		assertThat(after.get(3).arrivalTime().toInstant()).isEqualTo(expected.row(4).arrival().toInstant());
	}

	// ---- A2·A3: 로그 ----

	@Test
	@DisplayName("AC-ED-A2 편집 이력 정확히 1행: ADD 만 → local_add, REMOVE·REPLACE·REORDER·혼합 → manual_edit, reason_text·reason_codes NULL")
	void editLogRowTypes() throws Exception {
		for (Kind kind : Kind.values()) {
			EditCase editCase = newEditCase();

			applied(editCase, kind.body(editCase));

			List<EditLogRow> logs = editLogs(editCase.id());
			assertThat(logs).as("%s 의 편집 이력", kind).hasSize(1);
			EditType expected = kind == Kind.ADD ? EditType.LOCAL_ADD : EditType.MANUAL_EDIT;
			assertThat(logs.get(0).editType()).as("%s", kind).isEqualTo(expected.dbValue());
			assertThat(logs.get(0).reasonText()).isNull();
			assertThat(logs.get(0).reasonCodes()).isNull();
			assertThat(logs.get(0).before().isObject()).isTrue();
			assertThat(logs.get(0).after().isObject()).isTrue();
		}
	}

	@Test
	@DisplayName("AC-ED-A2 스냅샷: fromSeqNo=firstChanged+1, 변경 앞 항목은 없고 항목에 lat·lng 가 있으며 시각은 +09:00, 출발지 좌표·메모는 없다")
	void snapshotsCoverAffectedRangeOnly() throws Exception {
		EditCase editCase = newEditCase();
		applied(editCase, ops(removeOp(editCase.itemId(3))));

		EditLogRow log = editLogs(editCase.id()).get(0);

		for (JsonNode snapshot : List.of(log.before(), log.after())) {
			assertThat(ApiJson.keys(snapshot)).containsExactlyInAnyOrder("fromSeqNo", "departureTime",
					"originTravelMin", "returnTravelMin", "returnArrivalTime", "items");
			assertThat(snapshot.get("fromSeqNo").intValue()).isEqualTo(3);
			assertThat(snapshot.get("departureTime").stringValue()).endsWith(KST_SUFFIX);
			assertThat(snapshot.get("returnArrivalTime").stringValue()).endsWith(KST_SUFFIX);
			for (JsonNode item : snapshot.get("items")) {
				assertThat(item.has("lat")).isTrue();
				assertThat(item.has("lng")).isTrue();
				assertThat(item.get("seqNo").intValue()).isGreaterThanOrEqualTo(3);
				assertThat(ApiJson.keys(item)).doesNotContain("recommendReason", "memo");
			}
		}
		assertThat(log.before().get("items").size()).isEqualTo(3);
		assertThat(log.before().get("items").get(0).get("itemId").longValue()).isEqualTo(editCase.itemId(3));
		assertThat(log.after().get("items").size()).isEqualTo(2);
		assertThat(log.after().get("items").get(0).get("itemId").longValue()).isEqualTo(editCase.itemId(4));
		assertThat(log.after().get("items").get(0).get("seqNo").intValue()).isEqualTo(3);
		assertThat(log.before().get("returnArrivalTime").stringValue())
				.isNotEqualTo(log.after().get("returnArrivalTime").stringValue());
	}

	@Test
	@DisplayName("AC-ED-A12 변경 없는 적용도 200 이고 edit_log 1행(items=[])이며 항목·이유는 그대로, reason_status 는 DONE 유지다")
	void unchangedApplyStillLogs() throws Exception {
		EditCase editCase = newEditCase();
		List<ItemRow> before = itemRows(editCase.id());

		JsonNode data = applied(editCase, ops(reorderOp(editCase.itemId(1), editCase.itemId(2),
				editCase.itemId(3), editCase.itemId(4), editCase.itemId(5))));

		assertThat(itemRows(editCase.id())).isEqualTo(before);
		List<EditLogRow> logs = editLogs(editCase.id());
		assertThat(logs).hasSize(1);
		assertThat(logs.get(0).before().get("items").size()).isZero();
		assertThat(logs.get(0).after().get("items").size()).isZero();
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("DONE");
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
	}

	@Test
	@DisplayName("AC-ED-A3 REMOVE 연산마다 journey_item_removed 정확히 1행(user_id·session_id·journey_id, payload 키 journeyId·itemId·placeName), 2건이면 2행")
	void removeWritesEventLogRows() throws Exception {
		EditCase editCase = newEditCase();

		applied(editCase, ops(removeOp(editCase.itemId(2)), removeOp(editCase.itemId(4))));

		List<EventRow> rows = eventRows(editCase.id(), "journey_item_removed");
		assertThat(rows).hasSize(2);
		assertThat(rows).extracting(EventRow::userId).containsOnly(editCase.owner().userId());
		assertThat(rows).extracting(EventRow::sessionId).containsOnly(editCase.sessionId());
		assertThat(rows).extracting(EventRow::journeyId).containsOnly(editCase.journey().journeyId());
		for (EventRow row : rows) {
			assertThat(ApiJson.keys(row.payload())).containsExactly("itemId", "journeyId", "placeName");
			assertThat(row.payload().get("journeyId").stringValue()).isEqualTo(editCase.id());
		}
		assertThat(rows.get(0).payload().get("itemId").longValue()).isEqualTo(editCase.itemId(2));
		assertThat(rows.get(0).payload().get("placeName").stringValue()).isEqualTo(spot(2).name());
		assertThat(rows.get(1).payload().get("itemId").longValue()).isEqualTo(editCase.itemId(4));
	}

	@Test
	@DisplayName("AC-ED-A3 REPLACE·ADD·REORDER 는 journey_item_removed 행을 만들지 않고 미리보기도 0행이다")
	void nonRemoveOperationsWriteNoRemovedEvents() throws Exception {
		EditCase editCase = newEditCase();
		data(previewEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(1)))));

		applied(editCase, ops(
				reorderOp(editCase.itemId(2), editCase.itemId(1), editCase.itemId(3), editCase.itemId(4),
						editCase.itemId(5)),
				replaceOp(editCase.itemId(3), spot(8)), addOp(spot(7), 5)));

		assertThat(eventRows(editCase.id(), "journey_item_removed")).isEmpty();
		assertThat(countEventRows(editCase.id())).isZero();
		assertThat(editLogs(editCase.id())).hasSize(1);
	}

	// ---- A5 ----

	@Test
	@DisplayName("AC-ED-A5 제거·교체된 항목의 행이 삭제되고 그 항목에 매칭된 사진의 journey_item_id 는 NULL 이 된다(사진 행은 남는다)")
	void removedItemsDetachPhotos() throws Exception {
		EditCase editCase = newEditCase();
		jdbc.update("""
				insert into photo (journey_id, journey_item_id, file_url, match_status)
				values (cast(? as uuid), ?, 'https://example.test/a.jpg', 'manual')
				""", editCase.id(), editCase.itemId(3));
		jdbc.update("""
				insert into photo (journey_id, journey_item_id, file_url, match_status)
				values (cast(? as uuid), ?, 'https://example.test/b.jpg', 'manual')
				""", editCase.id(), editCase.itemId(2));
		jdbc.update("""
				insert into photo (journey_id, journey_item_id, file_url, match_status)
				values (cast(? as uuid), ?, 'https://example.test/c.jpg', 'manual')
				""", editCase.id(), editCase.itemId(5));

		applied(editCase, ops(removeOp(editCase.itemId(3)), replaceOp(editCase.itemId(2), spot(6))));

		assertThat(itemRows(editCase.id())).extracting(ItemRow::itemId).doesNotContain(editCase.itemId(3),
				editCase.itemId(2));
		List<Long> photoItemIds = jdbc.queryForList(
				"select journey_item_id from photo where journey_id = cast(? as uuid) order by file_url", Long.class,
				editCase.id());
		assertThat(photoItemIds).hasSize(3);
		assertThat(photoItemIds.get(0)).as("a.jpg(3번 항목 REMOVE)").isNull();
		assertThat(photoItemIds.get(1)).as("b.jpg(2번 항목 REPLACE)").isNull();
		assertThat(photoItemIds.get(2)).as("c.jpg(유지 항목)").isEqualTo(editCase.itemId(5));
	}

	// ---- A6: 동시 변경 감지 ----

	private static void authenticateAs(String userId) {
		Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "none").subject(userId).claim("guest", true).build();
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
	}

	/** result 시나리오(결과 장소 목록)를 EditCommit 으로 만든다. keptIds[i] 가 null 이면 새 행이다. */
	private static EditCommit commitOf(JourneyEditBase base, EditScenario result, List<Long> keptIds,
			List<AddedVia> addedVias, EditType editType, int firstChanged, List<Long> removed) {
		List<EditCommitItem> items = new ArrayList<>();
		for (Row row : result.rows()) {
			Spot spot = row.spot();
			int index = row.seqNo() - 1;
			items.add(new EditCommitItem(keptIds.get(index), spot.placeType(), spot.placeRefId(), spot.name(),
					spot.category(), spot.point().lat(), spot.point().lng(), spot.source(), null,
					addedVias.get(index), row.arrival(), row.departure(), row.stayMin(), row.travelToNextMin(),
					row.travelEstimated()));
		}
		return new EditCommit(base.fingerprint(), editType, items, result.originTravelMin(),
				result.originTravelEstimated(), result.returnTravelMin(), result.returnTravelEstimated(),
				firstChanged, removed);
	}

	private EditCommit removeThirdCommit(EditCase editCase, JourneyEditBase base) {
		EditScenario result = EditFixtures.scenario().spots(1, 2, 4, 5).build();
		return commitOf(base, result, List.of(editCase.itemId(1), editCase.itemId(2), editCase.itemId(4),
				editCase.itemId(5)), java.util.Collections.nCopies(4, AddedVia.INITIAL), EditType.MANUAL_EDIT, 2,
				List.of(editCase.itemId(3)));
	}

	@Test
	@DisplayName("AC-ED-A6 읽은 뒤 다른 편집이 먼저 커밋되면 commit 은 409 INVALID_STATUS_TRANSITION(동시 변경 메시지)이고 DB 변경·edit_log 가 더해지지 않는다")
	void commitDetectsConcurrentEdit() throws Exception {
		EditCase editCase = newEditCase();
		authenticateAs(editCase.owner().userId());
		JourneyEditBase base = journeyEditService.loadEditable(editCase.journey().journeyId());
		EditCommit commit = removeThirdCommit(editCase, base);
		applied(editCase, ops(removeOp(editCase.itemId(5))));
		String afterFirstEdit = stateOf(editCase.id());
		authenticateAs(editCase.owner().userId());

		assertThatThrownBy(() -> journeyEditService.commit(editCase.journey().journeyId(), commit))
				.isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION);
					assertThat(error.getMessage()).isEqualTo(CONFLICT_MESSAGE);
				});

		assertThat(stateOf(editCase.id())).isEqualTo(afterFirstEdit);
		assertThat(editLogs(editCase.id())).hasSize(1);
		assertThat(itemRows(editCase.id())).hasSize(4);
	}

	@Test
	@DisplayName("AC-ED-A6 읽은 뒤 다른 요청이 완료를 토글해도 commit 은 409 이다(지문에 completed 포함)")
	void commitDetectsCompletionToggle() throws Exception {
		EditCase editCase = newEditCase();
		authenticateAs(editCase.owner().userId());
		JourneyEditBase base = journeyEditService.loadEditable(editCase.journey().journeyId());
		EditCommit commit = removeThirdCommit(editCase, base);
		ApiJson.successData(completeItem(editCase.token(), editCase.id(), editCase.itemId(5)), 200);
		String before = stateOf(editCase.id());
		authenticateAs(editCase.owner().userId());

		assertThatThrownBy(() -> journeyEditService.commit(editCase.journey().journeyId(), commit))
				.isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION);
					assertThat(error.getMessage()).isEqualTo(CONFLICT_MESSAGE);
				});

		assertThat(stateOf(editCase.id())).isEqualTo(before);
		assertThat(editLogs(editCase.id())).isEmpty();
	}

	@Test
	@DisplayName("AC-ED-A6 변경이 없던 경우의 지문은 통과한다(읽기·쓰기의 지문 형식이 같다)")
	void commitPassesWhenNothingChangedInBetween() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().completed(1));
		authenticateAs(editCase.owner().userId());
		JourneyEditBase base = journeyEditService.loadEditable(editCase.journey().journeyId());
		EditScenario result = EditFixtures.scenario().spots(1, 2, 4, 5).completed(1).build();
		EditCommit commit = commitOf(base, result, List.of(editCase.itemId(1), editCase.itemId(2),
				editCase.itemId(4), editCase.itemId(5)), java.util.Collections.nCopies(4, AddedVia.INITIAL),
				EditType.MANUAL_EDIT, 2, List.of(editCase.itemId(3)));

		var response = journeyEditService.commit(editCase.journey().journeyId(), commit);

		assertThat(response.items()).hasSize(4);
		assertThat(itemRows(editCase.id())).hasSize(4);
		assertThat(editLogs(editCase.id())).hasSize(1);
	}

	// ---- A7·A8·A9 ----

	@Test
	@DisplayName("AC-ED-A7 COMPLETED 면 적용도 409 '종료된 여행은 수정할 수 없습니다.' 이고 DB 불변, PLANNING·IN_PROGRESS 는 200")
	void completedJourneyCannotBeApplied() throws Exception {
		EditCase closed = newEditCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED));
		EditCase planning = newEditCase(EditFixtures.scenario().status(JourneyStatus.PLANNING));
		EditCase inProgress = newEditCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS));

		assertEditRejected(true, closed, ops(removeOp(closed.itemId(3))), ErrorCode.INVALID_STATUS_TRANSITION,
				CLOSED_MESSAGE);
		assertThat(applied(planning, ops(removeOp(planning.itemId(3)))).get("items").size()).isEqualTo(4);
		assertThat(applied(inProgress, ops(removeOp(inProgress.itemId(3)))).get("items").size()).isEqualTo(4);
	}

	@Test
	@DisplayName("AC-ED-A8 적용 전후 title·status·memo·departure_time·origin_*·region·transport 가 같다")
	void untouchedHeaderFieldsStayTheSame() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS));
		ApiJson.successData(putMemoText(editCase.token(), editCase.id(), "기억할 메모"), 200);
		JourneyRow before = journeyRow(editCase.id());

		applied(editCase, Kind.MIXED.body(editCase));

		JourneyRow after = journeyRow(editCase.id());
		assertThat(after.title()).isEqualTo(before.title());
		assertThat(after.status()).isEqualTo(before.status());
		assertThat(after.memo()).isEqualTo("기억할 메모");
		assertThat(after.departureTime().toInstant()).isEqualTo(before.departureTime().toInstant());
		assertThat(after.originName()).isEqualTo(before.originName());
		assertThat(after.originLat()).isEqualTo(before.originLat());
		assertThat(after.originLng()).isEqualTo(before.originLng());
		assertThat(after.region()).isEqualTo(before.region());
		assertThat(after.transport()).isEqualTo(before.transport());
		assertThat(after.userId()).isEqualTo(before.userId());
		assertThat(after.sessionId()).isEqualTo(before.sessionId());
		assertThat(after.startDate()).isEqualTo(before.startDate());
	}

	@Test
	@DisplayName("AC-ED-A9 journey.user_id 가 NULL 이면 적용도 403 이고 DB 는 그대로다")
	void ownerlessJourneyIsForbidden() throws Exception {
		Caller someone = newGuest();
		var inserted = EditFixtures.scenario().owner(null).session(null).build().insertInto(fixtures);
		String before = stateOf(inserted.id());

		MvcResult result = applyEdit(someone.token(), inserted.id(), ops(removeOp(inserted.itemId(1))));

		ApiJson.error(result, ErrorCode.FORBIDDEN);
		assertThat(stateOf(inserted.id())).isEqualTo(before);
	}

	// ---- A10·A11 ----

	/** 한 호출이 만든 prepared statement 수에서 INSERT·UPDATE·DELETE 엔티티 수를 뺀 값(SELECT 에 해당). */
	private long measureSelectStatements(ThrowingRunnable action) throws Exception {
		org.hibernate.stat.Statistics statistics = entityManagerFactory.unwrap(org.hibernate.SessionFactory.class)
				.getStatistics();
		statistics.setStatisticsEnabled(true);
		statistics.clear();
		action.run();
		long writes = statistics.getEntityInsertCount() + statistics.getEntityUpdateCount()
				+ statistics.getEntityDeleteCount();
		return statistics.getPrepareStatementCount() - writes;
	}

	@FunctionalInterface
	private interface ThrowingRunnable {

		void run() throws Exception;
	}

	@Test
	@DisplayName("AC-ED-A10 항목 2개 Journey 와 8개 Journey 에 같은 형태의 ADD(맨 뒤)를 적용할 때 SELECT 에 해당하는 statement 수(prepared - 엔티티 쓰기 수)가 같다(지연 컬렉션 로딩도 항목 수와 무관)")
	void statementCountIsIndependentOfItemCount() throws Exception {
		EditCase warmUp = newEditCase();
		applied(warmUp, ops(addOp(spot(6), 5)));
		EditCase small = newEditCase(EditFixtures.scenario().spots(1, 2));
		EditCase large = newEditCase(EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6, 7, 8));

		long smallSelects = measureSelectStatements(() -> applied(small, ops(addOp(spot(9), 2))));
		long smallLazyFetches = queries.collectionFetchCount();
		long largeSelects = measureSelectStatements(() -> applied(large, ops(addOp(spot(9), 8))));
		long largeLazyFetches = queries.collectionFetchCount();
		long smallStatements = smallSelects;
		long largeStatements = largeSelects;

		assertThat(largeStatements).as("항목 수와 무관한 쿼리 수(small=%d, large=%d)", smallStatements, largeStatements)
				.isEqualTo(smallStatements);
		assertThat(largeLazyFetches).as("지연 컬렉션 로딩 수도 항목 수와 무관").isEqualTo(smallLazyFetches);
		assertThat(smallLazyFetches).isLessThanOrEqualTo(1);
	}

	@Test
	@DisplayName("AC-ED-A11 같은 Journey 에 두 적용 요청이 동시에 오면 하나만 성공하고 다른 하나는 409 이며 journey_edit_log 는 1행이다")
	void concurrentAppliesAreSerialized() throws Exception {
		EditCase editCase = newEditCase();
		CyclicBarrier bothHaveRead = new CyclicBarrier(2);
		placeResolver.beforeResolve(() -> {
			try {
				bothHaveRead.await(10, TimeUnit.SECONDS);
			}
			catch (Exception e) {
				throw new IllegalStateException("두 요청이 같은 지점에서 만나지 못했다.", e);
			}
		});
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Future<MvcResult> first = pool.submit(() -> applyEdit(editCase.token(), editCase.id(),
					ops(addOp(spot(6), 5))));
			Future<MvcResult> second = pool.submit(() -> applyEdit(editCase.token(), editCase.id(),
					ops(addOp(spot(7), 5))));

			List<MvcResult> results = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));

			List<Integer> statuses = results.stream().map(result -> result.getResponse().getStatus()).sorted()
					.toList();
			assertThat(statuses).containsExactly(200, 409);
			MvcResult conflict = results.stream().filter(result -> result.getResponse().getStatus() == 409)
					.findFirst().orElseThrow();
			JsonNode error = ApiJson.error(conflict, ErrorCode.INVALID_STATUS_TRANSITION);
			assertThat(error.get("message").stringValue()).isEqualTo(CONFLICT_MESSAGE);
		}
		finally {
			pool.shutdownNow();
		}
		assertThat(editLogs(editCase.id())).hasSize(1);
		assertThat(itemRows(editCase.id())).hasSize(6);
	}

	// ---- R ----

	@Test
	@DisplayName("AC-ED-R1 restMin=30 인 일정에 혼합 편집을 적용한 DB 행의 모든 인접 쌍 휴식이 30 이고 첫 방문·귀가 앞에는 없다")
	void restRelationHoldsInDatabase() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().restMin(30));

		applied(editCase, Kind.MIXED.body(editCase));

		List<ItemRow> rows = itemRows(editCase.id());
		JourneyRow header = journeyRow(editCase.id());
		for (int index = 0; index + 1 < rows.size(); index++) {
			long gap = Duration.between(rows.get(index).departureTime(), rows.get(index + 1).arrivalTime())
					.toMinutes() - rows.get(index).travelTimeToNextMin();
			assertThat(gap).as("쌍 %d", index + 1).isEqualTo(30);
		}
		assertThat(Duration.between(header.departureTime(), rows.get(0).arrivalTime()).toMinutes())
				.isEqualTo(header.originTravelMin().longValue());
	}

	@Test
	@DisplayName("AC-ED-R5·R8 마감을 넘기는 ADD 도 200 으로 저장되고 응답 timing.returnArrivalTime 이 가용 종료 이후이며 deltaReturnMin 만큼 늦어진다")
	void overAvailableEditIsStillApplied() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario(), SessionRow.full().withTimes("08:00", "10:00"));

		JsonNode data = applied(editCase, ops(addOp(spot(6), 5)));

		assertThat(itemRows(editCase.id())).hasSize(6);
		assertThat(instantOf(data.get("timing").get("returnArrivalTime"))).isAfter(
				EditFixtures.DATE.atTime(LocalTime.of(10, 0)).atZone(SEOUL).toInstant());
		assertResponseMatchesDatabase(data, editCase.id());
		assertTimingMatchesScenario(data.get("timing"), EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).build());
	}

	@Test
	@DisplayName("AC-ED-R9 헤더 갱신: return_travel_min·estimated 가 새 마지막 항목 기준이고 departure_time·출발지는 불변, routeEstimated 가 구간 estimated 와 일치한다")
	void headerTravelValuesAreUpdated() throws Exception {
		EditCase editCase = newEditCase();
		JourneyRow before = journeyRow(editCase.id());

		JsonNode data = applied(editCase, ops(removeOp(editCase.itemId(5))));

		JourneyRow after = journeyRow(editCase.id());
		assertThat(after.returnTravelMin()).isEqualTo(EditFixtures.returnLeg(spot(4)).durationMin());
		assertThat(after.returnTravelEstimated()).isEqualTo(EditFixtures.returnLeg(spot(4)).estimated());
		assertThat(after.departureTime().toInstant()).isEqualTo(before.departureTime().toInstant());
		assertThat(after.originName()).isEqualTo(before.originName());
		assertThat(after.originLat()).isEqualTo(before.originLat());
		assertThat(after.originLng()).isEqualTo(before.originLng());
		assertThat(after.originTravelMin()).isEqualTo(before.originTravelMin());
		boolean anyEstimated = after.originTravelEstimated() || after.returnTravelEstimated()
				|| itemRows(editCase.id()).stream().anyMatch(ItemRow::travelEstimated);
		assertThat(data.get("routeEstimated").booleanValue()).isEqualTo(anyEstimated);
	}

	@Test
	@DisplayName("AC-ED-R12 이동시간 502·행렬 구간 누락 500 이면 DB(항목·edit_log·event_log)가 그대로다")
	void routeFailuresLeaveDatabaseUntouched() throws Exception {
		EditCase editCase = newEditCase();
		String body = ops(removeOp(editCase.itemId(3)));
		travelTimeService.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));

		assertEditRejected(true, editCase, body, ErrorCode.ROUTE_CALL_FAILED, null);

		travelTimeService.reset();
		travelTimeService.respondWith(TravelTimeMatrix.empty());
		String before = stateOf(editCase.id());
		ApiJson.errorWithDefaultMessage(applyEdit(editCase.token(), editCase.id(), body), ErrorCode.INTERNAL_ERROR);
		assertThat(stateOf(editCase.id())).isEqualTo(before);
		assertThat(editLogs(editCase.id())).isEmpty();
	}

	@Test
	@DisplayName("AC-ED-O9 없는 itemId·다른 Journey 의 itemId·afterSeqNo 초과는 적용에서도 거절되고 DB 가 불변이다")
	void rejectedApplyDoesNotWrite() throws Exception {
		EditCase editCase = newEditCase();
		EditCase other = newEditCase();

		assertEditRejected(true, editCase, ops(removeOp(other.itemId(1))), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
		assertEditRejected(true, editCase, ops(addOp(spot(6), 9)), ErrorCode.INVALID_REQUEST,
				"afterSeqNo 는 0 이상 현재 항목 수 이하여야 합니다.");
		assertEditRejected(true, editCase, ops(removeOp(editCase.itemId(1)), removeOp(999_999L)),
				ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
		assertThat(editLogs(editCase.id())).isEmpty();
		assertThat(countEventRows(editCase.id())).isZero();
	}

	@Test
	@DisplayName("AC-ED-C1·C3 완료 구간 위반은 적용에서도 400 이고 DB 불변이다(미리보기와 같은 메시지)")
	void frozenViolationsAreRejectedOnApply() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().completed(1, 3));

		assertEditRejected(true, editCase, ops(removeOp(editCase.itemId(1))), ErrorCode.INVALID_REQUEST,
				"완료한 항목은 삭제·교체·순서 변경할 수 없습니다.");
		assertEditRejected(true, editCase, ops(removeOp(editCase.itemId(2))), ErrorCode.INVALID_REQUEST,
				"완료한 항목보다 앞선 구간은 변경할 수 없습니다.");
		assertEditRejected(true, editCase, ops(addOp(spot(6), 2)), ErrorCode.INVALID_REQUEST,
				"완료한 항목보다 앞에는 장소를 추가할 수 없습니다.");
	}

	@Test
	@DisplayName("AC-ED-R13 session_id 가 NULL 인 Journey 도 200 이고 출발일 18:00 기준으로 계산된다")
	void journeyWithoutSessionIsApplied() throws Exception {
		EditCase editCase = newEditCaseWithoutSession(EditFixtures.scenario());

		JsonNode data = applied(editCase, ops(removeOp(editCase.itemId(3))));

		assertItemsMatchScenario(data.get("items"), EditFixtures.scenario().spots(1, 2, 4, 5).build());
		assertThat(journeyRow(editCase.id()).sessionId()).isNull();
	}

	// ---- T1·T2 ----

	@Test
	@DisplayName("AC-ED-T2 DB 에 UTC 로 저장된 Journey 를 적용하면 응답·GET 모두 +09:00 이고 변경 앞 항목은 같은 순간이다")
	void utcStoredJourneyIsServedInSeoulOffsetAfterApply() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID journeyId = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withSessionId(sessionId), 3);
		travelTimeService.reset();
		List<ItemRow> stored = itemRows(journeyId.toString());

		JsonNode data = data(applyEdit(owner.token(), journeyId.toString(), ops(removeOp(stored.get(2).itemId()))));
		JsonNode fetched = ApiJson.successData(getJourney(owner.token(), journeyId.toString()), 200);

		assertAllTimestampsAreKst(data);
		assertAllTimestampsAreKst(fetched);
		assertThat(instantOf(data.get("items").get(0).get("arrivalTime")))
				.isEqualTo(stored.get(0).arrivalTime().toInstant());
		assertThat(instantOf(fetched.get("timing").get("departureTime")))
				.isEqualTo(JourneyDbFixtures.DEPARTURE_UTC.toInstant());
		assertThat(data.get("items").size()).isEqualTo(2);
		assertThat(idList(itemRows(journeyId.toString()))).contains(stored.get(0).itemId() + "");
	}

	@Test
	@DisplayName("AC-ED-A1 적용 응답의 새 항목 source·category 가 PlaceResolver 스냅샷이다(REPLACE·ADD 의 이름·좌표·출처)")
	void newItemsCarryPlaceSnapshots() throws Exception {
		EditCase editCase = newEditCase();

		JsonNode items = applied(editCase, ops(replaceOp(editCase.itemId(2), spot(6)), addOp(spot(7), 5)))
				.get("items");

		JsonNode replaced = items.get(1);
		JsonNode added = items.get(5);
		assertThat(replaced.get("placeName").stringValue()).isEqualTo(spot(6).name());
		assertThat(replaced.get("category").stringValue()).isEqualTo(PlaceCategory.SIGHTSEEING.name());
		assertThat(replaced.get("source").stringValue()).isEqualTo(DataSource.PLAN_B_PUBLIC.name());
		assertThat(added.get("placeName").stringValue()).isEqualTo(spot(7).name());
		assertThat(added.get("lat").doubleValue()).isEqualTo(spot(7).point().lat());
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo(ReasonStatus.PENDING.name());
	}
}
