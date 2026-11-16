package com.npjourney.record.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.record.support.PhotoImages;
import com.npjourney.record.support.PhotoImages.Exif;
import com.npjourney.session.support.ContractAssertions;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("PHO-01 사진 업로드 (통합: A1~A7, B1~B7, 계약 키)")
class PhotoUploadIntegrationTest extends PhotoIntegrationSupport {

	private static final String CONTRACT = "photo.upload.json";
	private static final String EXIF_TAKEN = "2026:10:17 10:15:00";
	private static final double LAT = 35.4912;
	private static final double LNG = 126.8891;
	private static final double GPS_TOLERANCE = 1e-5;
	private static final long TEN_MB = 10L * 1024 * 1024;

	private static final String MSG_FILE_REQUIRED = "file: 필수 입력입니다.";
	private static final String MSG_MEMO_TOO_LONG = "memo: 메모는 255자 이하여야 합니다.";
	private static final String MSG_OVERRIDE_FORMAT = "takenAtOverride: ISO-8601 형식이어야 합니다.";

	private static byte[] exifJpeg() {
		return PhotoImages.jpeg(Exif.none().taken(EXIF_TAKEN).gps(LAT, LNG).orientation(PhotoImages.ORIENTATION_ROTATE_90));
	}

	// ---- A ----

	@Test
	@DisplayName("A1 EXIF 촬영시간·GPS 있는 JPEG → 201, takenAt=EXIF(+09:00), gpsAvailable, UNMATCHED, journeyItemId=null, fileUrl UUID.jpg, DB gps 저장, 응답에 좌표 없음")
	void uploadsJpegWithExif() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);

		MvcResult result = upload(owner.token(), journeyId.toString(), file("IMG_2041.jpg", exifJpeg()));

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(data.get("journeyId").stringValue()).isEqualTo(journeyId.toString());
		assertThat(data.get("journeyItemId").isNull()).isTrue();
		assertThat(data.get("fileUrl").stringValue()).matches(FILE_URL_JPG);
		assertThat(OffsetDateTime.parse(data.get("takenAt").stringValue())).isEqualTo(at(10, 15));
		assertThat(data.get("gpsAvailable").booleanValue()).isTrue();
		assertThat(data.get("matchStatus").stringValue()).isEqualTo("UNMATCHED");
		assertThat(data.get("createdAt").isNull()).isFalse();
		assertThat(ApiJson.bodyText(result)).doesNotContain("35.49").doesNotContain("126.88")
				.doesNotContain("IMG_2041");

		Map<String, Object> row = photoRow(data.get("photoId").longValue());
		assertThat(row.get("match_status")).isEqualTo("unmatched");
		assertThat(row.get("file_url")).isEqualTo(data.get("fileUrl").stringValue());
		assertThat((Double) row.get("gps_lat")).isCloseTo(LAT, within(GPS_TOLERANCE));
		assertThat((Double) row.get("gps_lng")).isCloseTo(LNG, within(GPS_TOLERANCE));
	}

	@Test
	@DisplayName("A2 저장된 파일을 다시 읽으면 GPS 가 없고 DateTimeOriginal·Orientation 은 남아 있다")
	void storedJpegHasNoGps() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);

		JsonNode data = ApiJson.successData(upload(owner.token(), journeyId.toString(), file("a.jpg", exifJpeg())), 201);

		byte[] stored = Files.readAllBytes(storedFile(data.get("fileUrl").stringValue()));
		assertThat(PhotoImages.gpsOf(stored)).isNull();
		assertThat(PhotoImages.dateTimeOriginalOf(stored)).isEqualTo(EXIF_TAKEN);
		assertThat(PhotoImages.orientationOf(stored)).isEqualTo((int) PhotoImages.ORIENTATION_ROTATE_90);
		assertThat(PhotoImages.decode(stored)).isNotNull();
	}

	@Test
	@DisplayName("A3 takenAtOverride 가 EXIF 촬영시간보다 우선한다(GPS 는 EXIF 그대로)")
	void overrideWins() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);

		JsonNode data = ApiJson.successData(upload(owner.token(), journeyId.toString(), file("a.jpg", exifJpeg()), null,
				"2026-10-18T08:00:00+09:00"), 201);

		assertThat(OffsetDateTime.parse(data.get("takenAt").stringValue()))
				.isEqualTo(OffsetDateTime.of(2026, 10, 18, 8, 0, 0, 0, KST));
		assertThat(data.get("gpsAvailable").booleanValue()).isTrue();
		assertThat(photoRow(data.get("photoId").longValue()).get("taken_at")).isNotNull();
	}

	@Test
	@DisplayName("A4 EXIF 없는 PNG → 201, takenAt=null, gpsAvailable=false, fileUrl UUID.png, 저장 파일이 유효한 PNG")
	void uploadsPng() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);

		JsonNode data = ApiJson.successData(upload(owner.token(), journeyId.toString(), file("shot.png", PhotoImages.png())),
				201);

		assertThat(data.get("takenAt").isNull()).isTrue();
		assertThat(data.get("gpsAvailable").booleanValue()).isFalse();
		assertThat(data.get("fileUrl").stringValue()).matches(FILE_URL_PNG);
		byte[] stored = Files.readAllBytes(storedFile(data.get("fileUrl").stringValue()));
		assertThat(PhotoImages.isPng(stored)).isTrue();
		assertThat(PhotoImages.decode(stored)).isNotNull();
		Map<String, Object> row = photoRow(data.get("photoId").longValue());
		assertThat(row.get("gps_lat")).isNull();
		assertThat(row.get("taken_at")).isNull();
	}

	@Test
	@DisplayName("A5 memo 를 저장하고, 응답 data 키 9개가 계약(photo.upload.json 201)과 같다")
	void savesMemoAndMatchesContractKeys() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);

		MvcResult result = upload(owner.token(), journeyId.toString(), file("a.jpg", exifJpeg()), "부모님이 좋아하심", null);

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(data.get("memo").stringValue()).isEqualTo("부모님이 좋아하심");
		assertThat(photoRow(data.get("photoId").longValue()).get("memo")).isEqualTo("부모님이 좋아하심");
		assertThat(ApiJson.keys(data)).hasSize(9).isEqualTo(ApiJson.contractKeys(CONTRACT, "/responses/201/data"));
		ContractAssertions.assertSameShape(ApiJson.body(result), ApiJson.contract(CONTRACT).at("/responses/201"), "$");
	}

	@Test
	@DisplayName("A5 memo 255자는 받는다(경계)")
	void acceptsMemoOf255() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		String memo = "가".repeat(255);

		JsonNode data = ApiJson.successData(upload(owner.token(), journeyId.toString(), file("a.png", PhotoImages.png()),
				memo, null), 201);

		assertThat(data.get("memo").stringValue()).isEqualTo(memo);
	}

	@Test
	@DisplayName("A6 GET fileUrl 은 토큰 없이 200 이고 내용이 저장 파일과 같다")
	void storedFileIsPublic() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		String fileUrl = ApiJson.successData(upload(owner.token(), journeyId.toString(), file("a.jpg", exifJpeg())), 201)
				.get("fileUrl").stringValue();

		MvcResult result = mockMvc.perform(get(fileUrl)).andReturn();

		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(Files.readAllBytes(storedFile(fileUrl)));
	}

	static Stream<Arguments> upperCaseNames() {
		return Stream.of(Arguments.of("IMG.JPG", PhotoImages.jpeg(), FILE_URL_JPG),
				Arguments.of("IMG.Jpeg", PhotoImages.jpeg(), FILE_URL_JPG),
				Arguments.of("SHOT.PNG", PhotoImages.png(), FILE_URL_PNG));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("upperCaseNames")
	@DisplayName("A7 확장자는 대소문자를 무시한다(IMG.JPG·IMG.Jpeg·SHOT.PNG 허용), 저장 확장자는 내용 기준 소문자")
	void acceptsUpperCaseExtensions(String filename, byte[] bytes, String urlPattern) throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);

		JsonNode data = ApiJson.successData(upload(owner.token(), journeyId.toString(), file(filename, bytes)), 201);

		assertThat(data.get("fileUrl").stringValue()).matches(urlPattern);
	}

	// ---- B ----

	/** 400 INVALID_REQUEST + 정확한 메시지, 사진 행 0건, 업로드 폴더 파일 수 그대로. */
	private void assertRejected(Caller owner, UUID journeyId, MockMultipartFile fileOrNull, String memo,
			String override, String expectedMessage) throws Exception {
		long filesBefore = storedFileCount();

		MvcResult result = upload(owner.token(), journeyId.toString(), fileOrNull, memo, override);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isEqualTo(expectedMessage);
		assertThat(countPhotosOf(journeyId)).isZero();
		assertThat(storedFileCount()).isEqualTo(filesBefore);
	}

	private static String contractMessage(String key) {
		return ApiJson.contract(CONTRACT).at("/responses/400/" + key + "/error/message").stringValue();
	}

	@Test
	@DisplayName("B1 file 파트 없음 → 400 'file: 필수 입력입니다.'(계약 fileMissing)")
	void rejectsMissingFile() throws Exception {
		Caller owner = newGuest();
		assertThat(contractMessage("fileMissing")).isEqualTo(MSG_FILE_REQUIRED);

		assertRejected(owner, newJourney(owner), null, null, null, MSG_FILE_REQUIRED);
	}

	@Test
	@DisplayName("B2 빈 파일(0바이트) → 400 'file: 필수 입력입니다.'")
	void rejectsEmptyFile() throws Exception {
		Caller owner = newGuest();

		assertRejected(owner, newJourney(owner), file("a.jpg", new byte[0]), null, null, MSG_FILE_REQUIRED);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"a.gif", "a.heic", "a.HEIC", "noextension", "a.jpg.exe", "a."})
	@DisplayName("B3 허용되지 않는 확장자(gif·heic·확장자 없음 등, 내용은 JPEG) → 400 계약 unsupportedExtension 메시지")
	void rejectsUnsupportedExtensions(String filename) throws Exception {
		Caller owner = newGuest();

		assertRejected(owner, newJourney(owner), file(filename, PhotoImages.jpeg()), null, null,
				contractMessage("unsupportedExtension"));
	}

	static Stream<Arguments> mismatchedContent() {
		return Stream.of(Arguments.of("a.jpg", "PNG 내용", PhotoImages.png()),
				Arguments.of("a.jpg", "텍스트", "not an image".getBytes()),
				Arguments.of("a.png", "JPEG 내용", PhotoImages.jpeg()),
				Arguments.of("a.jpeg", "GIF 내용", "GIF89a......".getBytes()));
	}

	@ParameterizedTest(name = "[{index}] {0} ← {1}")
	@MethodSource("mismatchedContent")
	@DisplayName("B4 확장자와 내용(매직 바이트)이 다르거나 JPEG·PNG 가 아니면 → 400 계약 unsupportedExtension 메시지")
	void rejectsMismatchedContent(String filename, String description, byte[] bytes) throws Exception {
		Caller owner = newGuest();

		assertRejected(owner, newJourney(owner), file(filename, bytes), null, null,
				contractMessage("unsupportedExtension"));
	}

	@Test
	@DisplayName("B5 10MB + 1바이트 → 400 계약 tooLarge 메시지('file: 10MB 이하 파일만 올릴 수 있습니다.')")
	void rejectsTooLarge() throws Exception {
		Caller owner = newGuest();
		byte[] jpeg = PhotoImages.jpeg();
		byte[] big = Arrays.copyOf(jpeg, (int) TEN_MB + 1);

		assertRejected(owner, newJourney(owner), file("big.jpg", big), null, null, contractMessage("tooLarge"));
	}

	@Test
	@DisplayName("B6 memo 256자 → 400 'memo: 메모는 255자 이하여야 합니다.'")
	void rejectsLongMemo() throws Exception {
		Caller owner = newGuest();

		assertRejected(owner, newJourney(owner), file("a.jpg", PhotoImages.jpeg()), "가".repeat(256), null,
				MSG_MEMO_TOO_LONG);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"2026-10-17 10:15", "2026-10-17T10:15:00", "yesterday"})
	@DisplayName("B7 takenAtOverride 가 ISO-8601 오프셋 형식이 아니면 → 400 'takenAtOverride: ISO-8601 형식이어야 합니다.'")
	void rejectsBadOverride(String override) throws Exception {
		Caller owner = newGuest();

		assertRejected(owner, newJourney(owner), file("a.jpg", PhotoImages.jpeg()), null, override, MSG_OVERRIDE_FORMAT);
	}

	@Test
	@DisplayName("B 검사 순서: file 이 memo 보다 먼저(file 없음 + memo 256자 → file 메시지)")
	void fileIsCheckedBeforeMemo() throws Exception {
		Caller owner = newGuest();

		assertRejected(owner, newJourney(owner), null, "가".repeat(256), "bad", MSG_FILE_REQUIRED);
	}

	@Test
	@DisplayName("B 검사 순서: memo 가 takenAtOverride 보다 먼저")
	void memoIsCheckedBeforeOverride() throws Exception {
		Caller owner = newGuest();

		assertRejected(owner, newJourney(owner), file("a.jpg", PhotoImages.jpeg()), "가".repeat(256), "bad",
				MSG_MEMO_TOO_LONG);
	}

	@Test
	@DisplayName("B 검사 순서: 입력 400 이 Journey 404 보다 먼저(없는 Journey + file 없음 → 400)")
	void inputIsCheckedBeforeJourney() throws Exception {
		Caller owner = newGuest();

		MvcResult result = upload(owner.token(), UUID.randomUUID().toString(), null, null, null);

		assertThat(ApiJson.error(result, ErrorCode.INVALID_REQUEST).get("message").stringValue())
				.isEqualTo(MSG_FILE_REQUIRED);
	}

	@Test
	@DisplayName("계약 photo.upload.json 201 data 키는 9개다(PhotoResponseDto 9키)")
	void contractHasNineKeys() {
		assertThat(ApiJson.contractKeys(CONTRACT, "/responses/201/data")).isEqualTo(new TreeSet<>(java.util.Set.of(
				"photoId", "journeyId", "journeyItemId", "fileUrl", "takenAt", "gpsAvailable", "matchStatus", "memo",
				"createdAt")));
	}
}
