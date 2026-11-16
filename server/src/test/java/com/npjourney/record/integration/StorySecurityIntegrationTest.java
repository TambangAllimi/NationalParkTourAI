package com.npjourney.record.integration;

import static com.npjourney.record.support.StoryFixtures.TRIP_MEMO;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.MvcResult;

/** 여행기 5개 API 의 인증·소유권·존재 확인(AC-ST-S1~S4). 본문은 모두 유효한 값이다. */
@DisplayName("STY-01~05 보안 (통합: 실제 Security·JWT, Testcontainers PostgreSQL)")
class StorySecurityIntegrationTest extends StoryIntegrationSupport {

	/** 5개 API. 경로 변수 journeyId 는 문자열 그대로 넣는다(형식 오류 시나리오용). */
	enum Api {
		CREATE, GET, UPDATE, RATING, DIARY
	}

	private MvcResult call(Api api, String tokenOrNull, String journeyId) throws Exception {
		return switch (api) {
			case CREATE -> postStory(tokenOrNull, journeyId);
			case GET -> getStory(tokenOrNull, journeyId);
			case UPDATE -> putContent(tokenOrNull, journeyId, jsonBody("content", "보안 테스트 본문"));
			case RATING -> putRating(tokenOrNull, journeyId, "{\"rating\":5,\"reuseIntent\":true}");
			case DIARY -> putDiary(tokenOrNull, journeyId, jsonBody("diaryContent", "보안 테스트 일기"));
		};
	}

	/** 근거(여행 메모)와 본문이 있는 여행기를 가진 소유자의 Journey — 본인이면 STY-01 은 409, 나머지는 200 이 될 상태. */
	private UUID journeyWithStory(String ownerUserIdOrNull) {
		UUID journeyId = insertJourneyWithItems(ownerUserIdOrNull, TRIP_MEMO, true);
		insertStory(journeyId, "원래 본문", "원래 일기", 3, false);
		return journeyId;
	}

	private UUID journeyWithoutStory(String ownerUserIdOrNull) {
		return insertJourneyWithItems(ownerUserIdOrNull, TRIP_MEMO, true);
	}

	// ---- S1

	@ParameterizedTest(name = "AC-ST-S1 {0} 토큰 없음 → 401 UNAUTHORIZED, 스텁 0회, 행 그대로")
	@EnumSource(Api.class)
	void withoutTokenIsUnauthorized(Api api) throws Exception {
		Caller owner = newGuest();
		UUID journeyId = journeyWithoutStory(owner.userId());

		ApiJson.errorWithDefaultMessage(call(api, null, journeyId.toString()), ErrorCode.UNAUTHORIZED);

		assertThat(storyGeneration.callCount()).isZero();
		assertThat(storyCount(journeyId)).isZero();
	}

	// ---- S2

	@ParameterizedTest(name = "AC-ST-S2 {0} 다른 사용자 토큰 → 403 FORBIDDEN, 행·스텁 변화 없음")
	@EnumSource(Api.class)
	void otherUserIsForbidden(Api api) throws Exception {
		Caller owner = newGuest();
		Caller stranger = newGuest();
		UUID journeyId = journeyWithStory(owner.userId());
		Map<String, Object> before = storyRow(journeyId);

		ApiJson.errorWithDefaultMessage(call(api, stranger.token(), journeyId.toString()), ErrorCode.FORBIDDEN);

		assertThat(storyRow(journeyId)).isEqualTo(before);
		assertThat(storyGeneration.callCount()).isZero();
	}

	@ParameterizedTest(name = "AC-ST-S2 {0} 다른 사용자 토큰 + 여행기 없는 Journey → 403(여행기 상태보다 소유권이 먼저), 행이 생기지 않는다")
	@EnumSource(Api.class)
	void otherUserIsForbiddenWithoutStory(Api api) throws Exception {
		Caller owner = newGuest();
		Caller stranger = newGuest();
		UUID journeyId = journeyWithoutStory(owner.userId());

		ApiJson.errorWithDefaultMessage(call(api, stranger.token(), journeyId.toString()), ErrorCode.FORBIDDEN);

		assertThat(storyCount(journeyId)).isZero();
		assertThat(storyGeneration.callCount()).isZero();
	}

	// ---- S3

	@ParameterizedTest(name = "AC-ST-S3 {0} 없는 UUID → 404 JOURNEY_NOT_FOUND")
	@EnumSource(Api.class)
	void missingJourneyIsNotFound(Api api) throws Exception {
		Caller owner = newGuest();

		ApiJson.error(call(api, owner.token(), UUID.randomUUID().toString()), ErrorCode.JOURNEY_NOT_FOUND);

		assertThat(storyGeneration.callCount()).isZero();
	}

	@ParameterizedTest(name = "AC-ST-S3 {0} journeyId=abc → 400 INVALID_REQUEST")
	@EnumSource(Api.class)
	void malformedJourneyIdIsBadRequest(Api api) throws Exception {
		Caller owner = newGuest();

		ApiJson.error(call(api, owner.token(), "abc"), ErrorCode.INVALID_REQUEST);
	}

	// ---- S4

	static Stream<Api> createAndGet() {
		return Stream.of(Api.CREATE, Api.GET);
	}

	@ParameterizedTest(name = "AC-ST-S4 {0} 소유자 없는(user_id NULL) Journey → 403")
	@MethodSource("createAndGet")
	void ownerlessJourneyIsForbidden(Api api) throws Exception {
		Caller someone = newGuest();
		UUID journeyId = api == Api.GET ? journeyWithStory(null) : journeyWithoutStory(null);

		ApiJson.errorWithDefaultMessage(call(api, someone.token(), journeyId.toString()), ErrorCode.FORBIDDEN);

		assertThat(storyGeneration.callCount()).isZero();
	}
}
