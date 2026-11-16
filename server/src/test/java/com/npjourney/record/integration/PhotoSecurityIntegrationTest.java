package com.npjourney.record.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.record.support.PhotoImages;
import com.npjourney.session.support.ContractAssertions;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** PHO-01~04 인증·소유권(S1·S2). 거절된 요청은 사진 행·업로드 파일을 바꾸지 않는다. */
@DisplayName("PHO-01~04 보안 (통합: S1 401, S2 403·404)")
class PhotoSecurityIntegrationTest extends PhotoIntegrationSupport {

	private static final double LAT = 35.49;
	private static final double LNG = 126.88;

	private record Target(Caller owner, UUID journeyId, long itemId, long photoId) {
	}

	private Target newTarget() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long itemId = insertItem(journeyId, 1, CATEGORY_SIGHTSEEING, LAT, LNG, at(10, 0), at(11, 0));
		long photoId = insertPhoto(journeyId, at(10, 30), LAT, LNG, "unmatched", null, "원래 메모");
		return new Target(owner, journeyId, itemId, photoId);
	}

	/** tokenOrNull 로 4개 API 를 부른 결과(업로드·자동 매칭·수동 매칭·메모 순). */
	private List<MvcResult> callAll(String tokenOrNull, String journeyId, String photoId, long itemId) throws Exception {
		return List.of(
				upload(tokenOrNull, journeyId, file("a.jpg", PhotoImages.jpeg())),
				autoMatch(tokenOrNull, journeyId),
				putMatch(tokenOrNull, photoId, "{\"journeyItemId\":" + itemId + "}"),
				patchPhotoMemo(tokenOrNull, photoId, "{\"memo\":\"바꾼 메모\"}"));
	}

	private void assertUntouched(Target target, List<Map<String, Object>> before, long filesBefore) throws Exception {
		assertThat(photoRowsOf(target.journeyId())).isEqualTo(before);
		assertThat(storedFileCount()).isEqualTo(filesBefore);
	}

	@Test
	@DisplayName("S1 4개 API 모두 토큰 없음 → 401 UNAUTHORIZED(기본 메시지), 사진·파일 그대로")
	void withoutTokenIsUnauthorized() throws Exception {
		Target target = newTarget();
		List<Map<String, Object>> before = photoRowsOf(target.journeyId());
		long filesBefore = storedFileCount();

		List<MvcResult> results = callAll(null, target.journeyId().toString(), Long.toString(target.photoId()),
				target.itemId());

		for (MvcResult result : results) {
			ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		}
		assertUntouched(target, before, filesBefore);
	}

	@Test
	@DisplayName("S2 남의 Journey·사진(게스트·회원 타인) → 4개 API 모두 403 FORBIDDEN, 사진·파일 그대로, 본문에 메모·소유자 id 없음")
	void otherUsersAreForbidden() throws Exception {
		Target target = newTarget();
		List<Map<String, Object>> before = photoRowsOf(target.journeyId());
		long filesBefore = storedFileCount();
		Caller guest = newGuest();
		Caller member = upgrade(newGuest());

		for (Caller stranger : List.of(guest, member)) {
			List<MvcResult> results = callAll(stranger.token(), target.journeyId().toString(),
					Long.toString(target.photoId()), target.itemId());
			for (MvcResult result : results) {
				ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
				ContractAssertions.assertNoLeak(result, "원래 메모", target.owner().userId());
			}
		}
		assertUntouched(target, before, filesBefore);
	}

	@Test
	@DisplayName("S2 타인이 자기 Journey 의 항목 id 로 남의 사진을 수동 매칭해도 403(사진 소유 확인이 항목 확인보다 먼저)")
	void foreignPhotoWithOwnItemIsForbidden() throws Exception {
		Target target = newTarget();
		Caller stranger = newGuest();
		UUID strangerJourney = newJourney(stranger);
		long strangerItem = insertItem(strangerJourney, 1, CATEGORY_SIGHTSEEING, LAT, LNG, at(10, 0), at(11, 0));

		MvcResult result = putMatchItem(stranger.token(), target.photoId(), strangerItem);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		assertThat(photoRow(target.photoId()).get("match_status")).isEqualTo("unmatched");
	}

	@Test
	@DisplayName("S2 없는 Journey → 업로드·자동 매칭 404 JOURNEY_NOT_FOUND(타인 토큰이어도 404), 파일 저장 없음")
	void missingJourneyIsNotFound() throws Exception {
		Caller caller = newGuest();
		String missing = UUID.randomUUID().toString();
		long filesBefore = storedFileCount();

		MvcResult uploaded = upload(caller.token(), missing, file("a.jpg", PhotoImages.jpeg()));
		MvcResult matched = autoMatch(caller.token(), missing);

		ContractAssertions.assertContractError(uploaded, ErrorCode.JOURNEY_NOT_FOUND, "photo.upload.json",
				"/responses/404");
		ContractAssertions.assertContractError(matched, ErrorCode.JOURNEY_NOT_FOUND, "photo.automatch.json",
				"/responses/404");
		assertThat(storedFileCount()).isEqualTo(filesBefore);
	}

	@Test
	@DisplayName("S2 없는 사진 → 수동 매칭·메모 404 PHOTO_NOT_FOUND")
	void missingPhotoIsNotFound() throws Exception {
		Target target = newTarget();
		String missing = "987654321012";

		MvcResult matched = putMatch(target.owner().token(), missing, "{\"journeyItemId\":" + target.itemId() + "}");
		MvcResult memo = patchPhotoMemo(target.owner().token(), missing, "{\"memo\":\"x\"}");

		ContractAssertions.assertContractError(matched, ErrorCode.PHOTO_NOT_FOUND, "photo.match.json",
				"/responses/404/photoNotFound");
		ContractAssertions.assertContractError(memo, ErrorCode.PHOTO_NOT_FOUND, "photo.memo.json", "/responses/404");
	}
}
