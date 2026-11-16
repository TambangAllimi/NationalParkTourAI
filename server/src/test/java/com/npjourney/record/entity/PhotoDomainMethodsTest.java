package com.npjourney.record.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.journey.entity.JourneyItem;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Photo 도메인 메서드 (C5·D1·D4 단위)")
class PhotoDomainMethodsTest {

	private static final OffsetDateTime TAKEN = OffsetDateTime.of(2026, 10, 17, 10, 30, 0, 0, ZoneOffset.ofHours(9));

	private static JourneyItem item(int seqNo) {
		return JourneyItem.create(seqNo, new PlaceRef(PlaceType.LOCAL_POI, 900_000L + seqNo), "장소-" + seqNo,
				new GeoPoint(35.49, 126.88), PlaceCategory.SIGHTSEEING, null, AddedVia.INITIAL);
	}

	private static Photo newPhoto() {
		return Photo.create(null, "/uploads/photos/a.jpg", TAKEN, new GeoPoint(35.49, 126.88));
	}

	@Test
	@DisplayName("새 사진은 UNMATCHED·항목 없음·메모 없음이다")
	void createdUnmatched() {
		Photo photo = newPhoto();

		assertThat(photo.getMatchStatus()).isEqualTo(MatchStatus.UNMATCHED);
		assertThat(photo.getJourneyItem()).isNull();
		assertThat(photo.getMemo()).isNull();
	}

	@Test
	@DisplayName("C1 matchAutomatically: UNMATCHED 사진은 AUTO 가 되고 항목이 연결된다")
	void autoMatchesUnmatched() {
		Photo photo = newPhoto();
		JourneyItem target = item(1);

		photo.matchAutomatically(target);

		assertThat(photo.getMatchStatus()).isEqualTo(MatchStatus.AUTO);
		assertThat(photo.getJourneyItem()).isSameAs(target);
	}

	@Test
	@DisplayName("C5·D1 matchAutomatically: MANUAL 사진은 바뀌지 않는다")
	void autoMatchKeepsManual() {
		Photo photo = newPhoto();
		JourneyItem chosen = item(1);
		photo.matchManually(chosen);

		photo.matchAutomatically(item(2));

		assertThat(photo.getMatchStatus()).isEqualTo(MatchStatus.MANUAL);
		assertThat(photo.getJourneyItem()).isSameAs(chosen);
	}

	@Test
	@DisplayName("C5 matchAutomatically: 이미 AUTO 인 사진은 바뀌지 않는다")
	void autoMatchKeepsAuto() {
		Photo photo = newPhoto();
		JourneyItem first = item(1);
		photo.matchAutomatically(first);

		photo.matchAutomatically(item(2));

		assertThat(photo.getMatchStatus()).isEqualTo(MatchStatus.AUTO);
		assertThat(photo.getJourneyItem()).isSameAs(first);
	}

	@Test
	@DisplayName("D1 matchManually: 어떤 상태든 MANUAL 이 되고 고른 항목이 연결된다(AUTO → MANUAL 포함)")
	void manualMatchOverrides() {
		Photo photo = newPhoto();
		photo.matchAutomatically(item(1));
		JourneyItem chosen = item(2);

		photo.matchManually(chosen);

		assertThat(photo.getMatchStatus()).isEqualTo(MatchStatus.MANUAL);
		assertThat(photo.getJourneyItem()).isSameAs(chosen);
	}

	@Test
	@DisplayName("D4 changeMemo: 메모를 바꾸고 null 로 지운다")
	void changesAndClearsMemo() {
		Photo photo = newPhoto();

		photo.changeMemo("부모님이 좋아하심");
		assertThat(photo.getMemo()).isEqualTo("부모님이 좋아하심");

		photo.changeMemo(null);
		assertThat(photo.getMemo()).isNull();
	}
}
