package com.npjourney.record.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.journey.integration.JourneyIntegrationSupport;
import com.npjourney.record.config.PhotoProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

/**
 * PHO-01~04 통합 테스트 공통 설정. {@link JourneyIntegrationSupport}(Testcontainers PostgreSQL·실제 Security·fake 프로필)를
 * 그대로 써서 컨텍스트를 공유한다. 업로드 폴더는 테스트 설정(config/application.yml)의 시스템 임시 폴더다.
 *
 * <p>PHO-02~04 의 사진 행은 PHO-01 을 거치지 않고 JdbcTemplate 으로 넣는다(업로드 결함이 매칭 테스트로 번지지 않게).
 * 모든 테스트가 새 사용자·새 Journey 를 쓰므로 행 정리는 하지 않고, 파일 수는 전후 차이로 비교한다.
 */
public abstract class PhotoIntegrationSupport extends JourneyIntegrationSupport {

	protected static final String PHOTOS_URL = "/api/v1/photos";
	protected static final ZoneOffset KST = ZoneOffset.ofHours(9);
	protected static final String CATEGORY_TRAIL = "탐방";
	protected static final String CATEGORY_SIGHTSEEING = "관광";
	protected static final String FILE_URL_JPG = "^/uploads/photos/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg$";
	protected static final String FILE_URL_PNG = FILE_URL_JPG.replace("jpg", "png");

	@Autowired
	protected PhotoProperties photoProperties;

	// ---- 호출 ----

	/** fileOrNull 이 null 이면 file 파트를 보내지 않는다. memo·override 가 null 이면 해당 파라미터를 보내지 않는다. */
	protected MvcResult upload(String tokenOrNull, String journeyId, MockMultipartFile fileOrNull, String memoOrNull,
			String overrideOrNull) throws Exception {
		MockMultipartHttpServletRequestBuilder request = multipart(JOURNEYS_URL + "/" + journeyId + "/photos");
		if (fileOrNull != null) {
			request.file(fileOrNull);
		}
		if (memoOrNull != null) {
			request.param("memo", memoOrNull);
		}
		if (overrideOrNull != null) {
			request.param("takenAtOverride", overrideOrNull);
		}
		if (tokenOrNull != null) {
			request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
		}
		return mockMvc.perform(request).andReturn();
	}

	protected MvcResult upload(String tokenOrNull, String journeyId, MockMultipartFile file) throws Exception {
		return upload(tokenOrNull, journeyId, file, null, null);
	}

	protected static MockMultipartFile file(String filename, byte[] bytes) {
		return new MockMultipartFile("file", filename, MediaType.APPLICATION_OCTET_STREAM_VALUE, bytes);
	}

	protected MvcResult autoMatch(String tokenOrNull, String journeyId) throws Exception {
		return mockMvc.perform(withToken(post(JOURNEYS_URL + "/" + journeyId + "/photos/auto-match"), tokenOrNull))
				.andReturn();
	}

	protected MvcResult putMatch(String tokenOrNull, String photoId, String body) throws Exception {
		return mockMvc.perform(withToken(put(PHOTOS_URL + "/" + photoId + "/match"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	protected MvcResult putMatchItem(String tokenOrNull, long photoId, long itemId) throws Exception {
		return putMatch(tokenOrNull, Long.toString(photoId), "{\"journeyItemId\":" + itemId + "}");
	}

	protected MvcResult patchPhotoMemo(String tokenOrNull, String photoId, String body) throws Exception {
		return mockMvc.perform(withToken(patch(PHOTOS_URL + "/" + photoId + "/memo"), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	// ---- 픽스처 ----

	/** 항목 없는 소유자 Journey. */
	protected UUID newJourney(Caller owner) {
		return fixtures.insertJourney(JourneySpec.of(owner.userId()));
	}

	/** 2026-10-17 hh:mm(+09:00). */
	protected static OffsetDateTime at(int hour, int minute) {
		return OffsetDateTime.of(2026, 10, 17, hour, minute, 0, 0, KST);
	}

	/** 좌표·카테고리(DB 라벨)·도착·출발을 지정한 항목. */
	protected long insertItem(UUID journeyId, int seqNo, String category, double lat, double lng,
			OffsetDateTime arrivalOrNull, OffsetDateTime departureOrNull) {
		return fixtures.insertItem(journeyId, new ItemSpec(seqNo, "local_poi", 900_000L + seqNo, "장소-" + seqNo, lat, lng,
				category, arrivalOrNull, departureOrNull, 60, null, false, false, null, "PLAN_B_공공", null));
	}

	/** 사진 한 행(matchStatus 는 DB 값 auto/manual/unmatched). 생성된 photo_id 를 돌려준다. */
	protected long insertPhoto(UUID journeyId, OffsetDateTime takenAtOrNull, Double latOrNull, Double lngOrNull,
			String dbStatus, Long itemIdOrNull, String memoOrNull) {
		Long id = jdbc.queryForObject("""
				insert into photo (journey_id, journey_item_id, file_url, taken_at, gps_lat, gps_lng, match_status, memo)
				values (cast(? as uuid), ?, ?, cast(? as timestamptz), ?, ?, ?, ?) returning photo_id
				""", Long.class, journeyId.toString(), itemIdOrNull, "/uploads/photos/" + UUID.randomUUID() + ".jpg",
				takenAtOrNull == null ? null : DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(takenAtOrNull), latOrNull,
				lngOrNull, dbStatus, memoOrNull);
		return id == null ? -1L : id;
	}

	protected long insertUnmatched(UUID journeyId, OffsetDateTime takenAtOrNull, Double latOrNull, Double lngOrNull) {
		return insertPhoto(journeyId, takenAtOrNull, latOrNull, lngOrNull, "unmatched", null, null);
	}

	// ---- DB·파일 확인 ----

	protected Map<String, Object> photoRow(long photoId) {
		return jdbc.queryForMap("select * from photo where photo_id = ?", photoId);
	}

	protected List<Map<String, Object>> photoRowsOf(UUID journeyId) {
		return jdbc.queryForList("select * from photo where journey_id = cast(? as uuid) order by photo_id",
				journeyId.toString());
	}

	protected int countPhotosOf(UUID journeyId) {
		return photoRowsOf(journeyId).size();
	}

	protected Path uploadDir() {
		return Path.of(photoProperties.uploadDir()).toAbsolutePath();
	}

	/** 업로드 폴더의 파일 수(폴더가 없으면 0). */
	protected long storedFileCount() throws IOException {
		if (!Files.isDirectory(uploadDir())) {
			return 0;
		}
		try (Stream<Path> files = Files.list(uploadDir())) {
			return files.count();
		}
	}

	/** fileUrl(/uploads/photos/{name}) 이 가리키는 업로드 폴더의 파일. */
	protected Path storedFile(String fileUrl) {
		return uploadDir().resolve(fileUrl.substring(fileUrl.lastIndexOf('/') + 1));
	}

	/** 북쪽으로 meters 옮긴 위도(Haversine, R=6,371km). */
	protected static double northLat(double lat, double meters) {
		return lat + Math.toDegrees(meters / 6_371_000.0);
	}
}
