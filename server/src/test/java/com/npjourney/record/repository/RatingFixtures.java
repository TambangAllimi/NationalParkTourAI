package com.npjourney.record.repository;

import com.npjourney.journey.integration.JourneyDbFixtures;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 평점 집계용 행을 JdbcTemplate 로 넣는 픽스처(AT-12). journey·journey_item 은 {@link JourneyDbFixtures} 를 쓰고,
 * travel_story·photo 만 여기서 넣는다. 소유자 없는 여행(user_id NULL)을 쓴다.
 */
public final class RatingFixtures {

	public static final String PARK_COURSE = "park_course";
	public static final String LOCAL_POI = "local_poi";

	private final JdbcTemplate jdbc;
	private final JourneyDbFixtures journeys;

	public RatingFixtures(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
		this.journeys = new JourneyDbFixtures(jdbc);
	}

	/** journey 를 CASCADE 로 지워 journey_item·photo·travel_story 를 함께 비운다. */
	public void clear() {
		jdbc.update("delete from journey");
	}

	public UUID journey() {
		return journeys.insertJourney(JourneySpec.of(null));
	}

	/** rating 이 null 이면 평점 없는 여행기. */
	public void story(UUID journeyId, Integer rating) {
		jdbc.update("insert into travel_story (journey_id, content, rating) values (cast(? as uuid), ?, ?)",
				journeyId.toString(), "여행기", rating);
	}

	/** 장소를 지정한 항목. 나머지 값은 {@link ItemSpec#standard} 와 같다. */
	public long item(UUID journeyId, int seqNo, String placeType, long placeRefId, boolean completed) {
		ItemSpec base = ItemSpec.standard(seqNo, false);
		return journeys.insertItem(journeyId, new ItemSpec(seqNo, placeType, placeRefId, base.placeName(), base.lat(),
				base.lng(), base.category(), base.arrivalTime(), base.departureTime(), base.durationMin(),
				base.travelTimeToNextMin(), base.travelEstimated(), completed, base.recommendReason(), base.source(),
				base.sourceUrl()));
	}

	/** matchStatus: auto / manual / unmatched. */
	public void photo(UUID journeyId, long itemId, String matchStatus) {
		jdbc.update("""
				insert into photo (journey_id, journey_item_id, file_url, match_status)
				values (cast(? as uuid), ?, ?, ?)
				""", journeyId.toString(), itemId, "https://example.test/" + itemId + ".jpg", matchStatus);
	}

	/** 평점 있는 여행 하나에 완료 항목 하나. */
	public UUID visited(int rating, String placeType, long placeRefId) {
		UUID journeyId = journey();
		story(journeyId, rating);
		item(journeyId, 1, placeType, placeRefId, true);
		return journeyId;
	}
}
