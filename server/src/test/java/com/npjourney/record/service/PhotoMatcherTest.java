package com.npjourney.record.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.record.config.PhotoMatchProperties;
import com.npjourney.record.entity.Photo;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 자동 매칭 규칙(U1: C1~C3·C6·C8 + C4)을 Spring·DB 없이 검증한다. 엔티티는 공개 팩토리로 만들고, photoId 만 테스트 준비용으로
 * 넣는다(IDENTITY 키라 공개 경로가 없다). 거리는 북쪽으로만 옮겨 Haversine 값이 정확히 그 미터가 되게 한다.
 */
@DisplayName("PhotoMatcher 자동 매칭 규칙 (U1, 순수 Java)")
class PhotoMatcherTest {

	private static final ZoneOffset KST = ZoneOffset.ofHours(9);
	private static final double EARTH_RADIUS_M = 6_371_000.0;
	private static final GeoPoint SPOT = new GeoPoint(35.4900, 126.8800);
	private static final OffsetDateTime ARRIVAL = at(10, 0);
	private static final OffsetDateTime DEPARTURE = at(11, 0);

	private final PhotoMatcher matcher = new PhotoMatcher(PhotoMatchProperties.defaults());

	private static OffsetDateTime at(int hour, int minute) {
		return OffsetDateTime.of(2026, 10, 17, hour, minute, 0, 0, KST);
	}

	/** point 에서 북쪽으로 meters 만큼 옮긴 좌표. */
	private static GeoPoint north(GeoPoint point, double meters) {
		return new GeoPoint(point.getLat() + Math.toDegrees(meters / EARTH_RADIUS_M), point.getLng());
	}

	private static JourneyItem item(int seqNo, PlaceCategory category, GeoPoint point, OffsetDateTime arrival,
			OffsetDateTime departure) {
		JourneyItem item = JourneyItem.create(seqNo, new PlaceRef(PlaceType.LOCAL_POI, 900_000L + seqNo), "장소-" + seqNo,
				point, category, null, AddedVia.INITIAL);
		item.schedule(arrival, departure, 60, null, false);
		return item;
	}

	private static JourneyItem item(int seqNo, GeoPoint point) {
		return item(seqNo, PlaceCategory.SIGHTSEEING, point, ARRIVAL, DEPARTURE);
	}

	private static Photo photo(long photoId, OffsetDateTime takenAt, GeoPoint gps) {
		Photo photo = Photo.create(null, "/uploads/photos/" + photoId + ".jpg", takenAt, gps);
		ReflectionTestUtils.setField(photo, "photoId", photoId);
		return photo;
	}

	// ---- C1 ----

	@Test
	@DisplayName("U1·C1 시간창 안·거리 안(100m)이면 그 항목으로 매칭한다")
	void matchesInsideWindowAndDistance() {
		JourneyItem spot = item(1, SPOT);

		Map<Long, JourneyItem> result = matcher.match(List.of(photo(1L, at(10, 30), north(SPOT, 100))), List.of(spot));

		assertThat(result).containsExactlyEntriesOf(Map.of(1L, spot));
	}

	// ---- C2 ----

	@Test
	@DisplayName("U1·C2 slack 경계: 도착 정확히 30분 전·출발 정확히 30분 뒤는 매칭, 31분 전·31분 뒤는 미매칭")
	void timeSlackBoundaries() {
		JourneyItem spot = item(1, SPOT);
		GeoPoint near = north(SPOT, 50);
		List<Photo> photos = List.of(photo(1L, at(9, 30), near), photo(2L, at(11, 30), near), photo(3L, at(9, 29), near),
				photo(4L, at(11, 31), near));

		Map<Long, JourneyItem> result = matcher.match(photos, List.of(spot));

		assertThat(result).containsOnlyKeys(1L, 2L);
	}

	@Test
	@DisplayName("U1·C2 timeSlackMinutes 설정값을 따른다(10분이면 20분 전 사진은 미매칭)")
	void respectsConfiguredSlack() {
		PhotoMatcher strict = new PhotoMatcher(new PhotoMatchProperties(10, null, null));
		List<Photo> photos = List.of(photo(1L, at(9, 40), SPOT), photo(2L, at(9, 50), SPOT));

		Map<Long, JourneyItem> result = strict.match(photos, List.of(item(1, SPOT)));

		assertThat(result).containsOnlyKeys(2L);
	}

	// ---- C3 ----

	@Test
	@DisplayName("U1·C3 일반 항목은 500m 이내만: 490m 매칭, 501m 미매칭")
	void generalDistanceThreshold() {
		List<Photo> photos = List.of(photo(1L, at(10, 30), north(SPOT, 490)), photo(2L, at(10, 30), north(SPOT, 501)));

		Map<Long, JourneyItem> result = matcher.match(photos, List.of(item(1, SPOT)));

		assertThat(result).containsOnlyKeys(1L);
	}

	@Test
	@DisplayName("U1·C3 TRAIL(탐방) 항목은 3,000m 이내: 2,900m 매칭, 3,100m 미매칭")
	void trailDistanceThreshold() {
		JourneyItem trail = item(1, PlaceCategory.TRAIL, SPOT, ARRIVAL, DEPARTURE);
		List<Photo> photos = List.of(photo(1L, at(10, 30), north(SPOT, 2_900)),
				photo(2L, at(10, 30), north(SPOT, 3_100)));

		Map<Long, JourneyItem> result = matcher.match(photos, List.of(trail));

		assertThat(result).containsExactlyEntriesOf(Map.of(1L, trail));
	}

	// ---- C4 ----

	@Test
	@DisplayName("U1·C4 촬영시간이 없거나 GPS 가 없는 사진은 매칭하지 않는다")
	void requiresBothTimeAndGps() {
		List<Photo> photos = List.of(photo(1L, null, SPOT), photo(2L, at(10, 30), null));

		assertThat(matcher.match(photos, List.of(item(1, SPOT)))).isEmpty();
	}

	// ---- C6 ----

	@Test
	@DisplayName("U1·C6 후보가 둘이면 더 가까운 항목(100m < 200m)을 고른다")
	void picksNearestCandidate() {
		JourneyItem far = item(1, north(SPOT, 200));
		JourneyItem near = item(2, north(SPOT, 100));

		Map<Long, JourneyItem> result = matcher.match(List.of(photo(1L, at(10, 30), SPOT)), List.of(far, near));

		assertThat(result.get(1L)).isSameAs(near);
	}

	@Test
	@DisplayName("U1·C6 거리가 같으면 seqNo 가 작은 항목을 고른다(목록 순서와 무관)")
	void tieBreaksBySeqNo() {
		JourneyItem second = item(2, SPOT);
		JourneyItem first = item(1, SPOT);

		Map<Long, JourneyItem> result = matcher.match(List.of(photo(1L, at(10, 30), north(SPOT, 50))),
				List.of(second, first));

		assertThat(result.get(1L)).isSameAs(first);
	}

	@Test
	@DisplayName("U1·C6 시간창이 겹치지 않는 가까운 항목은 후보가 아니다(시간 맞는 먼 항목으로 매칭)")
	void nearestOnlyAmongTimeCandidates() {
		JourneyItem nearButLater = item(1, PlaceCategory.SIGHTSEEING, SPOT, at(14, 0), at(15, 0));
		JourneyItem fartherButNow = item(2, north(SPOT, 300));

		Map<Long, JourneyItem> result = matcher.match(List.of(photo(1L, at(10, 30), SPOT)),
				List.of(nearButLater, fartherButNow));

		assertThat(result.get(1L)).isSameAs(fartherButNow);
	}

	// ---- C8 ----

	@Test
	@DisplayName("U1·C8 도착·출발 시각이나 좌표가 없는 항목은 후보에서 빠진다")
	void itemsWithoutTimesOrPointAreSkipped() {
		List<JourneyItem> items = List.of(item(1, PlaceCategory.SIGHTSEEING, SPOT, null, DEPARTURE),
				item(2, PlaceCategory.SIGHTSEEING, SPOT, ARRIVAL, null),
				item(3, PlaceCategory.SIGHTSEEING, null, ARRIVAL, DEPARTURE));

		assertThat(matcher.match(List.of(photo(1L, at(10, 30), SPOT)), items)).isEmpty();
	}

	// ---- 순수성 ----

	@Test
	@DisplayName("U1 빈 입력이면 빈 결과다")
	void emptyInputs() {
		assertThat(matcher.match(List.of(), List.of(item(1, SPOT)))).isEmpty();
		assertThat(matcher.match(List.of(photo(1L, at(10, 30), SPOT)), List.of())).isEmpty();
	}

	@Test
	@DisplayName("U1 입력 리스트·사진 상태를 바꾸지 않는다(불변 리스트 허용, 사진은 UNMATCHED·항목 없음 그대로)")
	void doesNotMutateInputs() {
		JourneyItem second = item(2, SPOT);
		JourneyItem first = item(1, SPOT);
		Photo photo = photo(1L, at(10, 30), SPOT);
		List<JourneyItem> items = new ArrayList<>(List.of(second, first));
		List<Photo> photos = new ArrayList<>(List.of(photo));

		matcher.match(List.copyOf(photos), List.copyOf(items));
		matcher.match(photos, items);

		assertThat(items).containsExactly(second, first);
		assertThat(photos).containsExactly(photo);
		assertThat(photo.getMatchStatus()).isEqualTo(MatchStatus.UNMATCHED);
		assertThat(photo.getJourneyItem()).isNull();
	}

	@Test
	@DisplayName("U1 결정론: 같은 입력이면 같은 결과다")
	void deterministic() {
		List<JourneyItem> items = List.of(item(1, SPOT), item(2, north(SPOT, 100)));
		List<Photo> photos = List.of(photo(1L, at(10, 30), north(SPOT, 90)), photo(2L, at(10, 40), north(SPOT, 10)));

		assertThat(matcher.match(photos, items)).isEqualTo(matcher.match(photos, items));
	}
}
