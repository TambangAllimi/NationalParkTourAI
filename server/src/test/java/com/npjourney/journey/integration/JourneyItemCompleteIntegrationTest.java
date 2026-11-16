package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.exception.ErrorCode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/** EDT-04·07 항목 완료·해제(통합). 멱등·항목 소속·우선순위·상태와 편집과의 연동(AC-ED-M1~M5, M7, C7). */
@DisplayName("EDT-04·07 항목 완료·해제 (통합: Testcontainers PostgreSQL, Fake 프로필)")
class JourneyItemCompleteIntegrationTest extends JourneyEditIntegrationSupport {

	private static final String CLOSED_MESSAGE = "종료된 여행은 수정할 수 없습니다.";

	private static JsonNode data(MvcResult result) {
		return ApiJson.successData(result, 200);
	}

	@Test
	@DisplayName("AC-ED-M1 IN_PROGRESS 의 미완료 항목 complete → 200·18키·completed=true, DB is_completed=true, 다른 항목·헤더 불변. uncomplete → false")
	void completesAndUncompletesOneItem() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS));
		List<ItemRow> before = itemRows(editCase.id());
		JourneyRow headerBefore = journeyRow(editCase.id());

		JsonNode completed = data(completeItem(editCase.token(), editCase.id(), editCase.itemId(3)));

		assertThat(ApiJson.keys(completed)).hasSize(18);
		assertThat(completed.get("itemId").longValue()).isEqualTo(editCase.itemId(3));
		assertThat(completed.get("completed").booleanValue()).isTrue();
		List<ItemRow> after = itemRows(editCase.id());
		assertThat(after.get(2).completed()).isTrue();
		for (int index : new int[] {0, 1, 3, 4}) {
			assertThat(after.get(index)).isEqualTo(before.get(index));
		}
		assertThat(journeyRow(editCase.id())).isEqualTo(headerBefore);
		assertAllTimestampsAreKst(completed);

		JsonNode uncompleted = data(uncompleteItem(editCase.token(), editCase.id(), editCase.itemId(3)));

		assertThat(uncompleted.get("completed").booleanValue()).isFalse();
		assertThat(itemRows(editCase.id())).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-ED-M2 이미 완료인 항목에 complete, 이미 미완료인 항목에 uncomplete 를 다시 호출해도 200·같은 응답이다(멱등)")
	void isIdempotent() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().completed(1));

		JsonNode first = data(completeItem(editCase.token(), editCase.id(), editCase.itemId(1)));
		JsonNode second = data(completeItem(editCase.token(), editCase.id(), editCase.itemId(1)));
		JsonNode notCompleted = data(uncompleteItem(editCase.token(), editCase.id(), editCase.itemId(2)));
		JsonNode again = data(uncompleteItem(editCase.token(), editCase.id(), editCase.itemId(2)));

		assertThat(second).isEqualTo(first);
		assertThat(first.get("completed").booleanValue()).isTrue();
		assertThat(again).isEqualTo(notCompleted);
		assertThat(notCompleted.get("completed").booleanValue()).isFalse();
	}

	@Test
	@DisplayName("AC-ED-M3 다른 Journey 의 itemId·없는 id → 404 JOURNEY_ITEM_NOT_FOUND 이고 DB 불변")
	void itemMustBelongToJourney() throws Exception {
		EditCase editCase = newEditCase();
		EditCase other = newEditCase();
		String before = stateOf(editCase.id());
		String otherBefore = stateOf(other.id());

		ApiJson.error(completeItem(editCase.token(), editCase.id(), other.itemId(1)), ErrorCode.JOURNEY_ITEM_NOT_FOUND);
		ApiJson.error(uncompleteItem(editCase.token(), editCase.id(), other.itemId(2)),
				ErrorCode.JOURNEY_ITEM_NOT_FOUND);
		ApiJson.error(completeItem(editCase.token(), editCase.id(), 999_999L), ErrorCode.JOURNEY_ITEM_NOT_FOUND);

		assertThat(stateOf(editCase.id())).isEqualTo(before);
		assertThat(stateOf(other.id())).isEqualTo(otherBefore);
	}

	@Test
	@DisplayName("AC-ED-M4 토큰 없음 401, 남의 Journey 403(항목이 없는 id 여도), 없는 Journey 404, 순서는 404 → 403 → 409 → 항목 404")
	void authAndPrecedence() throws Exception {
		EditCase editCase = newEditCase();
		EditCase stranger = newEditCase();
		EditCase closed = newEditCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED));

		ApiJson.errorWithDefaultMessage(completeItem(null, editCase.id(), editCase.itemId(1)),
				ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(uncompleteItem(JwtTestSupport.expiredToken("x", true), editCase.id(),
				editCase.itemId(1)), ErrorCode.UNAUTHORIZED);
		ApiJson.error(completeItem(stranger.token(), editCase.id(), editCase.itemId(1)), ErrorCode.FORBIDDEN);
		ApiJson.error(completeItem(stranger.token(), editCase.id(), 999_999L), ErrorCode.FORBIDDEN);
		ApiJson.error(uncompleteItem(stranger.token(), editCase.id(), 999_999L), ErrorCode.FORBIDDEN);
		ApiJson.error(completeItem(editCase.token(), UUID.randomUUID().toString(), editCase.itemId(1)),
				ErrorCode.JOURNEY_NOT_FOUND);
		JsonNode closedError = ApiJson.error(completeItem(closed.token(), closed.id(), 999_999L),
				ErrorCode.INVALID_STATUS_TRANSITION);
		assertThat(closedError.get("message").stringValue()).isEqualTo(CLOSED_MESSAGE);
		ApiJson.error(completeItem(closed.token(), closed.id(), closed.itemId(1)),
				ErrorCode.INVALID_STATUS_TRANSITION);
	}

	@Test
	@DisplayName("AC-ED-M5 COMPLETED 면 complete·uncomplete 모두 409 '종료된 여행은 수정할 수 없습니다.' 이고 DB 불변, PLANNING·IN_PROGRESS 는 200")
	void statusRules() throws Exception {
		EditCase closed = newEditCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED).completed(1));
		EditCase planning = newEditCase(EditFixtures.scenario().status(JourneyStatus.PLANNING));
		EditCase inProgress = newEditCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS));
		String before = stateOf(closed.id());

		JsonNode completeError = ApiJson.error(completeItem(closed.token(), closed.id(), closed.itemId(2)),
				ErrorCode.INVALID_STATUS_TRANSITION);
		JsonNode uncompleteError = ApiJson.error(uncompleteItem(closed.token(), closed.id(), closed.itemId(1)),
				ErrorCode.INVALID_STATUS_TRANSITION);

		assertThat(completeError.get("message").stringValue()).isEqualTo(CLOSED_MESSAGE);
		assertThat(uncompleteError.get("message").stringValue()).isEqualTo(CLOSED_MESSAGE);
		assertThat(stateOf(closed.id())).isEqualTo(before);
		assertThat(data(completeItem(planning.token(), planning.id(), planning.itemId(1))).get("completed")
				.booleanValue()).isTrue();
		assertThat(data(completeItem(inProgress.token(), inProgress.id(), inProgress.itemId(1))).get("completed")
				.booleanValue()).isTrue();
	}

	@Test
	@DisplayName("AC-ED-M7·C7 complete 직후 그 항목 REMOVE 는 400, 그 앞 항목 편집도 400, uncomplete 후에는 같은 편집이 허용된다")
	void completionInteractsWithEditing() throws Exception {
		EditCase editCase = newEditCase();
		data(completeItem(editCase.token(), editCase.id(), editCase.itemId(3)));

		assertEditRejected(true, editCase, ops(removeOp(editCase.itemId(3))), ErrorCode.INVALID_REQUEST,
				"완료한 항목은 삭제·교체·순서 변경할 수 없습니다.");
		assertEditRejected(true, editCase, ops(removeOp(editCase.itemId(2))), ErrorCode.INVALID_REQUEST,
				"완료한 항목보다 앞선 구간은 변경할 수 없습니다.");
		data(uncompleteItem(editCase.token(), editCase.id(), editCase.itemId(3)));
		JsonNode applied = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(3)), addOp(spot(6), 4))), 200);

		assertThat(applied.get("items").size()).isEqualTo(5);
	}
}
