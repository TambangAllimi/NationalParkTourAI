package com.npjourney.record.service;

import static com.npjourney.record.support.StoryFixtures.*;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.record.entity.Photo;
import com.npjourney.user.entity.AppUser;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 단위 테스트용 NAEJANG 엔티티(Handoff 6.0). 엔티티는 create + ReflectionTestUtils(id·photo 상태)로 만든다 — 사진 API 가
 * 범위 밖이라 Photo 에 매칭 상태를 바꾸는 도메인 메서드가 없다. 검증은 공개 동작(assemble 결과)으로만 한다.
 */
final class StoryEntityFixtures {

	static final String OWNER_ID = "owner-user-id";
	static final UUID JOURNEY_ID = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7");
	static final long ITEM_ID_BASE = 100L;

	private StoryEntityFixtures() {
	}

	/** 소유자가 있는 빈 Journey(항목 없음, 메모 없음). */
	static Journey emptyJourney() {
		Journey journey = Journey.create(AppUser.createGuest(OWNER_ID), null, ParkName.NAEJANGSAN, JOURNEY_TITLE,
				DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, LocalDate.of(2026, 11, 7));
		ReflectionTestUtils.setField(journey, "journeyId", JOURNEY_ID);
		return journey;
	}

	/** seqNo 번째 항목(itemId = 100 + seqNo). arrivalOrNull 이 null 이면 시각 없음. */
	static JourneyItem item(int seqNo, String name, PlaceCategory category, OffsetDateTime arrivalOrNull,
			boolean completed) {
		JourneyItem item = JourneyItem.create(seqNo, new PlaceRef(PlaceType.LOCAL_POI, 900_000L + seqNo), name,
				new GeoPoint(35.49, 126.89), category, new SourceInfo(DataSource.PLAN_B_TEAM, null), AddedVia.INITIAL);
		item.schedule(arrivalOrNull, arrivalOrNull == null ? null : arrivalOrNull.plusMinutes(30), 30, 10, false);
		if (completed) {
			item.markCompleted();
		}
		ReflectionTestUtils.setField(item, "itemId", ITEM_ID_BASE + seqNo);
		return item;
	}

	/** 사진 1장. itemOrNull 이 null 이면 항목 연결 없음. */
	static Photo photo(Journey journey, JourneyItem itemOrNull, long photoId, MatchStatus status,
			OffsetDateTime takenAtOrNull, String memoOrNull) {
		Photo photo = Photo.create(journey, "https://files.example/photo-" + photoId + ".jpg", takenAtOrNull, null);
		ReflectionTestUtils.setField(photo, "photoId", photoId);
		ReflectionTestUtils.setField(photo, "journeyItem", itemOrNull);
		ReflectionTestUtils.setField(photo, "matchStatus", status);
		ReflectionTestUtils.setField(photo, "memo", memoOrNull);
		return photo;
	}

	/** NAEJANG Journey: 5개 항목 + 여행 메모. */
	static Journey naejang() {
		Journey journey = emptyJourney();
		journey.addItem(item(1, TRAIL, PlaceCategory.TRAIL, ARRIVAL_1, true));
		journey.addItem(item(2, RESTAURANT, PlaceCategory.FOOD, ARRIVAL_2, true));
		journey.addItem(item(3, CABLE_CAR, PlaceCategory.EXPERIENCE, ARRIVAL_3, false));
		journey.addItem(item(4, TEA_HOUSE, PlaceCategory.FOOD, ARRIVAL_4, false));
		journey.addItem(item(5, MARKET, PlaceCategory.COMMERCIAL, ARRIVAL_5, true));
		journey.updateMemo(TRIP_MEMO);
		return journey;
	}

	/** NAEJANG 사진 5장(UNMATCHED 15번 포함). 수정 가능한 목록. */
	static List<Photo> naejangPhotos(Journey journey) {
		List<JourneyItem> items = journey.getItems();
		return new ArrayList<>(List.of(
				photo(journey, items.get(0), 11, MatchStatus.AUTO, TAKEN_11, MEMO_LEAVES),
				photo(journey, items.get(0), 12, MatchStatus.AUTO, TAKEN_12, MEMO_PARENTS),
				photo(journey, items.get(1), 13, MatchStatus.MANUAL, TAKEN_13, MEMO_BIBIMBAP),
				photo(journey, items.get(3), 14, MatchStatus.MANUAL, TAKEN_14, null),
				photo(journey, null, 15, MatchStatus.UNMATCHED, TAKEN_15, MEMO_UNMATCHED)));
	}

	/** UNMATCHED 를 뺀 NAEJANG 사진(저장소 조회 결과와 같은 집합). */
	static List<Photo> naejangMatchedPhotos(Journey journey) {
		return naejangPhotos(journey).stream().filter(p -> p.getMatchStatus() != MatchStatus.UNMATCHED).toList();
	}
}
