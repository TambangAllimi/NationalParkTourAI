package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.session.support.ContractAssertions;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** JRN-04 상태 전이·JRN-05 메모(AC-JR-S1~S5, M1~M6)와 동시 갱신 손실 없음(A20). */
@DisplayName("JRN-04 상태 전이·JRN-05 메모 (통합: 실제 Security·PostgreSQL, 직접 삽입 픽스처)")
class JourneyStatusMemoIntegrationTest extends JourneyIntegrationSupport {

	private static final String STATUS_CONTRACT = "journey.status.json";
	private static final String MEMO_CONTRACT = "journey.memo.json";
	private static final String CREATE_CONTRACT = "journey.create.json";
	private static final String CREATE_DATA = "/responses/201/data";
	private static final Set<String> SUMMARY_KEYS = Set.of("journeyId", "title", "region", "status", "startDate",
			"itemCount");
	private static final String LABEL_PLANNING = JourneyDbFixtures.STATUS_PLANNING;
	private static final String LABEL_IN_PROGRESS = JourneyDbFixtures.STATUS_IN_PROGRESS;
	private static final String LABEL_COMPLETED = JourneyDbFixtures.STATUS_COMPLETED;

	@Autowired
	private PlatformTransactionManager transactionManager;
	@Autowired
	private JourneyRepository journeyRepository;

	private UUID insertOwned(Caller owner, String statusLabel) {
		return fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withStatus(statusLabel), 3);
	}

	private UUID insertOwnedWithMemo(Caller owner, String memo) {
		return fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withMemo(memo), 3);
	}

	private String dbMemo(UUID id) {
		return jdbc.queryForObject("select memo from journey where journey_id = cast(? as uuid)", String.class,
				id.toString());
	}

	// ---- AC-JR-S ----

	@Test
	@DisplayName("AC-JR-S1 PLANNING → IN_PROGRESS → COMPLETED 두 번의 전이: 200, data 6키, itemCount 정확, DB 라벨이 진행중 → 종료")
	void movesThroughBothTransitions() throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwned(owner, LABEL_PLANNING);

		JsonNode first = ApiJson.successData(patchStatusTo(owner.token(), id.toString(), "IN_PROGRESS"), 200);
		assertThat(ApiJson.keys(first)).isEqualTo(new TreeSet<>(SUMMARY_KEYS));
		assertThat(first.get("journeyId").stringValue()).isEqualTo(id.toString());
		assertThat(first.get("status").stringValue()).isEqualTo("IN_PROGRESS");
		assertThat(first.get("itemCount").intValue()).isEqualTo(3);
		assertThat(journeyRow(id.toString()).status()).isEqualTo(LABEL_IN_PROGRESS);

		JsonNode second = ApiJson.successData(patchStatusTo(owner.token(), id.toString(), "COMPLETED"), 200);
		assertThat(second.get("status").stringValue()).isEqualTo("COMPLETED");
		assertThat(second.get("itemCount").intValue()).isEqualTo(3);
		assertThat(journeyRow(id.toString()).status()).isEqualTo(LABEL_COMPLETED);
	}

	static Stream<Arguments> invalidTransitions() {
		return Stream.of(
				Arguments.of(LABEL_PLANNING, "COMPLETED"),
				Arguments.of(LABEL_IN_PROGRESS, "PLANNING"),
				Arguments.of(LABEL_COMPLETED, "IN_PROGRESS"),
				Arguments.of(LABEL_COMPLETED, "PLANNING"),
				Arguments.of(LABEL_PLANNING, "PLANNING"),
				Arguments.of(LABEL_IN_PROGRESS, "IN_PROGRESS"),
				Arguments.of(LABEL_COMPLETED, "COMPLETED"));
	}

	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@MethodSource("invalidTransitions")
	@DisplayName("AC-JR-S2 허용되지 않는 7가지 전이 → 409 INVALID_STATUS_TRANSITION(계약 409), DB status·updated_at 불변")
	void rejectsInvalidTransitions(String currentLabel, String requested) throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwned(owner, currentLabel);
		OffsetDateTime updatedBefore = updatedAtOf(id.toString());

		MvcResult result = patchStatusTo(owner.token(), id.toString(), requested);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_STATUS_TRANSITION, STATUS_CONTRACT,
				"/responses/409");
		assertThat(journeyRow(id.toString()).status()).isEqualTo(currentLabel);
		assertThat(updatedAtOf(id.toString())).isEqualTo(updatedBefore);
	}

	static Stream<Arguments> invalidStatusBodies() {
		return Stream.of(
				Arguments.of("본문 없음", null, false),
				Arguments.of("빈 객체", "{}", true),
				Arguments.of("status null", "{\"status\":null}", true),
				Arguments.of("허용값 밖 DONE", "{\"status\":\"DONE\"}", false),
				Arguments.of("한글 라벨", "{\"status\":\"진행중\"}", false));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("invalidStatusBodies")
	@DisplayName("AC-JR-S3 본문 검증: 본문 없음·{}·null·허용값 밖 → 400 INVALID_REQUEST(null 은 계약 statusNull 과 같은 메시지), DB 불변")
	void rejectsInvalidBodies(String description, String body, boolean mustMatchStatusNullContract) throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwned(owner, LABEL_PLANNING);
		OffsetDateTime updatedBefore = updatedAtOf(id.toString());

		MvcResult result = patchStatus(owner.token(), id.toString(), body);

		if (mustMatchStatusNullContract) {
			ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, STATUS_CONTRACT,
					"/responses/400/statusNull");
		}
		else {
			ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		}
		assertThat(journeyRow(id.toString()).status()).isEqualTo(LABEL_PLANNING);
		assertThat(updatedAtOf(id.toString())).isEqualTo(updatedBefore);
	}

	@Test
	@DisplayName("AC-JR-S4 우선순위: 남의 Journey 에 위반 전이 → 403(409 아님), 없는 Journey + 잘못된 본문 → 400(404 아님), 없는 Journey + 올바른 본문 → 404")
	void errorPrecedence() throws Exception {
		Caller userA = newGuest();
		Caller userB = newGuest();
		UUID others = insertOwned(userA, LABEL_PLANNING);
		String missing = UUID.randomUUID().toString();

		MvcResult forbidden = patchStatusTo(userB.token(), others.toString(), "COMPLETED");
		MvcResult badBody = patchStatus(userB.token(), missing, "{\"status\":\"DONE\"}");
		MvcResult notFound = patchStatusTo(userB.token(), missing, "IN_PROGRESS");

		ContractAssertions.assertContractError(forbidden, ErrorCode.FORBIDDEN, STATUS_CONTRACT, "/responses/403");
		ApiJson.error(badBody, ErrorCode.INVALID_REQUEST);
		ContractAssertions.assertContractError(notFound, ErrorCode.JOURNEY_NOT_FOUND, STATUS_CONTRACT,
				"/responses/404");
		assertThat(journeyRow(others.toString()).status()).isEqualTo(LABEL_PLANNING);
	}

	@Test
	@DisplayName("AC-JR-S5 전이 후 DB updated_at 이 호출 전보다 크고, 요약 응답에는 items·createdAt 키가 없다")
	void refreshesUpdatedAtAndReturnsSummaryOnly() throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwned(owner, LABEL_PLANNING);
		OffsetDateTime updatedBefore = updatedAtOf(id.toString());

		JsonNode data = ApiJson.successData(patchStatusTo(owner.token(), id.toString(), "IN_PROGRESS"), 200);

		assertThat(updatedAtOf(id.toString())).isAfter(updatedBefore);
		assertThat(data.has("items")).isFalse();
		assertThat(data.has("createdAt")).isFalse();
		assertThat(data.has("updatedAt")).isFalse();
	}

	// ---- AC-JR-M ----

	@Test
	@DisplayName("AC-JR-M1 PUT memo → 200, data 17키, memo 저장·응답 일치, updatedAt 이 호출 전 이상이고 DB updated_at 과 1초 이내, GET 도 같은 메모, 나머지 값은 호출 전과 같다")
	void savesMemoAndKeepsOtherValues() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(
				JourneySpec.of(owner.userId()).withReasonStatus("PENDING").withTitle("메모 전 제목"), 3);
		JourneyRow before = journeyRow(id.toString());
		List<ItemRow> itemsBefore = itemRows(id.toString());
		OffsetDateTime updatedBefore = updatedAtOf(id.toString());

		MvcResult result = putMemoText(owner.token(), id.toString(), "오늘 단풍이 좋았다");

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(CREATE_CONTRACT, CREATE_DATA));
		assertThat(data.get("memo").stringValue()).isEqualTo("오늘 단풍이 좋았다");
		assertThat(dbMemo(id)).isEqualTo("오늘 단풍이 좋았다");
		assertThat(instantOf(data.get("updatedAt"))).isAfterOrEqualTo(updatedBefore.toInstant());
		assertThat(Duration.between(instantOf(data.get("updatedAt")), updatedAtOf(id.toString()).toInstant()).abs())
				.isLessThan(Duration.ofSeconds(1));
		JsonNode detail = ApiJson.successData(getJourney(owner.token(), id.toString()), 200);
		assertThat(detail.get("memo").stringValue()).isEqualTo("오늘 단풍이 좋았다");
		assertThat(journeyRow(id.toString())).usingRecursiveComparison().ignoringFields("memo").isEqualTo(before);
		assertThat(itemRows(id.toString())).isEqualTo(itemsBefore);
		assertThat(data.get("status").stringValue()).isEqualTo("PLANNING");
		assertThat(data.get("title").stringValue()).isEqualTo("메모 전 제목");
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(data.get("items").size()).isEqualTo(3);
		assertResponseMatchesDatabase(data, id.toString());
	}

	@Test
	@DisplayName("AC-JR-M2 경계: 한글 500자는 저장되고, 501자는 400 INVALID_REQUEST('memo: 메모는 500자 이하여야 합니다.', 계약 tooLong)이며 DB 는 불변이다")
	void enforcesFiveHundredCharacterLimit() throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwnedWithMemo(owner, "이전 메모");

		JsonNode accepted = ApiJson.successData(putMemoText(owner.token(), id.toString(), "가".repeat(500)), 200);
		assertThat(accepted.get("memo").stringValue()).hasSize(500);
		assertThat(dbMemo(id)).hasSize(500);

		jdbc.update("update journey set memo = ? where journey_id = cast(? as uuid)", "이전 메모", id.toString());
		MvcResult tooLong = putMemoText(owner.token(), id.toString(), "가".repeat(501));

		JsonNode error = ApiJson.error(tooLong, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isEqualTo("memo: 메모는 500자 이하여야 합니다.");
		ContractAssertions.assertContractError(tooLong, ErrorCode.INVALID_REQUEST, MEMO_CONTRACT,
				"/responses/400/tooLong");
		assertThat(dbMemo(id)).isEqualTo("이전 메모");
	}

	static Stream<Arguments> clearingBodies() {
		return Stream.of(
				Arguments.of("memo=null", "{\"memo\":null}", null),
				Arguments.of("memo 키 없음", "{}", null),
				Arguments.of("빈 문자열(트리밍 없음)", "{\"memo\":\"\"}", ""),
				Arguments.of("공백 문자열(트리밍 없음)", "{\"memo\":\"   \"}", "   "));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("clearingBodies")
	@DisplayName("AC-JR-M3 기존 메모를 통째로 교체한다: null·키 없음 → NULL, 빈 문자열·공백은 그대로 저장된다")
	void replacesWholeMemo(String description, String body, String expected) throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwnedWithMemo(owner, "기존 메모");

		JsonNode data = ApiJson.successData(putMemo(owner.token(), id.toString(), body), 200);

		if (expected == null) {
			assertThat(data.get("memo").isNull()).isTrue();
			assertThat(dbMemo(id)).isNull();
		}
		else {
			assertThat(data.get("memo").stringValue()).isEqualTo(expected);
			assertThat(dbMemo(id)).isEqualTo(expected);
		}
	}

	@Test
	@DisplayName("AC-JR-M4 두 번 PUT 하면 마지막 값이 남고, 줄바꿈·HTML 문자·한글·이모지는 변형 없이 저장·응답된다")
	void overwritesAndKeepsSpecialCharacters() throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwnedWithMemo(owner, null);
		String special = "첫 줄\n둘째 줄 <script>alert(1)</script> & \"따옴표\" 한글 😀";

		ApiJson.successData(putMemoText(owner.token(), id.toString(), "먼저 쓴 메모"), 200);
		JsonNode data = ApiJson.successData(putMemoText(owner.token(), id.toString(), special), 200);

		assertThat(data.get("memo").stringValue()).isEqualTo(special);
		assertThat(dbMemo(id)).isEqualTo(special);
	}

	@Test
	@DisplayName("AC-JR-M4 길이는 UTF-16 단위: 이모지 250개(500단위)는 200, 251개는 400")
	void countsLengthInUtf16Units() throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwnedWithMemo(owner, null);

		MvcResult accepted = putMemoText(owner.token(), id.toString(), "😀".repeat(250));
		MvcResult rejected = putMemoText(owner.token(), id.toString(), "😀".repeat(251));

		ApiJson.successData(accepted, 200);
		ApiJson.error(rejected, ErrorCode.INVALID_REQUEST);
		assertThat(dbMemo(id)).isEqualTo("😀".repeat(250));
	}

	static Stream<Arguments> malformedMemoBodies() {
		return Stream.of(
				Arguments.of("객체 값", "{\"memo\":{\"a\":1}}"),
				Arguments.of("본문 없음", null),
				Arguments.of("깨진 JSON", "{\"memo\":"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("malformedMemoBodies")
	@DisplayName("AC-JR-M5 본문 형식 오류(객체 값·본문 없음·깨진 JSON) → 400 INVALID_REQUEST, DB 불변")
	void rejectsMalformedBodies(String description, String body) throws Exception {
		Caller owner = newGuest();
		UUID id = insertOwnedWithMemo(owner, "그대로여야 함");
		OffsetDateTime updatedBefore = updatedAtOf(id.toString());

		MvcResult result = putMemo(owner.token(), id.toString(), body);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(dbMemo(id)).isEqualTo("그대로여야 함");
		assertThat(updatedAtOf(id.toString())).isEqualTo(updatedBefore);
	}

	@Test
	@DisplayName("AC-JR-M6 성공(200)·검증 실패(400)·남의 것(403)·없음(404) 경로에서 캡처한 모든 로그 이벤트에 메모 문자열이 없다")
	void memoNeverAppearsInLogs() throws Exception {
		Caller owner = newGuest();
		Caller stranger = newGuest();
		UUID id = insertOwnedWithMemo(owner, null);
		String secret = "비밀메모-3c1d";

		try (LogCapture logs = LogCapture.root()) {
			LoggerFactory.getLogger(JourneyStatusMemoIntegrationTest.class).info("capture-control");
			assertThat(logs.messages()).as("로그 캡처가 동작한다(대조군)").contains("capture-control");
			ApiJson.successData(putMemoText(owner.token(), id.toString(), secret), 200);
			ApiJson.error(putMemoText(owner.token(), id.toString(), secret + "가".repeat(500)), ErrorCode.INVALID_REQUEST);
			ApiJson.error(putMemoText(stranger.token(), id.toString(), secret), ErrorCode.FORBIDDEN);
			ApiJson.error(putMemoText(owner.token(), UUID.randomUUID().toString(), secret), ErrorCode.JOURNEY_NOT_FOUND);

			assertThat(logs.fullTexts()).noneMatch(text -> text.contains(secret));
		}
	}

	// ---- AC-JR-A20 ----

	/** 다른 트랜잭션(별도 스레드의 HTTP 호출)이 커밋하는 동안 이 트랜잭션은 Journey 를 로드한 채 열려 있다. */
	private MvcResult inOtherThread(java.util.concurrent.Callable<MvcResult> call) throws Exception {
		return CompletableFuture.supplyAsync(() -> {
			try {
				return call.call();
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		}).get(30, TimeUnit.SECONDS);
	}

	@Test
	@DisplayName("AC-JR-A20 Journey 를 로드(PLANNING)한 트랜잭션이 열린 사이 다른 스레드가 changeStatus(IN_PROGRESS)를 커밋해도, 원래 트랜잭션이 markReasonStatus(DONE)으로 커밋하면 status 는 '진행중' 으로 남고 reason_status 는 DONE 이다")
	void concurrentStatusChangeIsNotLostToReasonStatusUpdate() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withReasonStatus("PENDING"), 3);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		transaction.executeWithoutResult(txStatus -> {
			Journey loaded = journeyRepository.findWithItemsByJourneyId(id).orElseThrow();
			assertThat(loaded.getStatus()).isEqualTo(JourneyStatus.PLANNING);
			try {
				MvcResult other = inOtherThread(() -> patchStatusTo(owner.token(), id.toString(), "IN_PROGRESS"));
				ApiJson.successData(other, 200);
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
			loaded.markReasonStatus(ReasonStatus.DONE);
		});

		JourneyRow after = journeyRow(id.toString());
		assertThat(after.status()).isEqualTo(LABEL_IN_PROGRESS);
		assertThat(after.reasonStatus()).isEqualTo("DONE");
	}

	@Test
	@DisplayName("AC-JR-A20 같은 방식으로 다른 스레드가 memo 를 커밋해도 markReasonStatus(DONE) 커밋 뒤 memo 가 보존된다")
	void concurrentMemoIsNotLostToReasonStatusUpdate() throws Exception {
		Caller owner = newGuest();
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withReasonStatus("PENDING"), 3);
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		transaction.executeWithoutResult(txStatus -> {
			Journey loaded = journeyRepository.findWithItemsByJourneyId(id).orElseThrow();
			assertThat(loaded.getMemo()).isNull();
			try {
				MvcResult other = inOtherThread(() -> putMemoText(owner.token(), id.toString(), "동시에 쓴 메모"));
				ApiJson.successData(other, 200);
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
			loaded.markReasonStatus(ReasonStatus.DONE);
		});

		assertThat(dbMemo(id)).isEqualTo("동시에 쓴 메모");
		assertThat(journeyRow(id.toString()).reasonStatus()).isEqualTo("DONE");
	}
}
