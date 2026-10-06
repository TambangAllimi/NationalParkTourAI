package com.npjourney.pipeline.support;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import java.time.OffsetDateTime;
import java.util.List;

/** 유효한(필수 필드가 모두 채워진) DTO 를 만드는 테스트 도우미. 값 자체에는 의미가 없다. */
public final class DtoFixtures {

	public static final GeoPointDto ORIGIN = new GeoPointDto(35.0, 127.0);
	public static final OffsetDateTime START = OffsetDateTime.parse("2026-10-10T09:00:00+09:00");
	public static final OffsetDateTime END = START.plusHours(8);

	private DtoFixtures() {
	}

	/** id 마다 서로 다른 좌표(출발지와도 다름)를 돌려준다. */
	public static GeoPointDto pointOf(long id) {
		return new GeoPointDto(35.0 + 0.01 * id, 127.0 + 0.01 * id);
	}

	public static PlaceCandidateDto candidate(long id) {
		return candidate(id, PlaceCategory.FOOD, 0.5);
	}

	public static PlaceCandidateDto candidate(long id, PlaceCategory category, double score) {
		return candidateAt(id, category, score, pointOf(id));
	}

	public static PlaceCandidateDto candidateAt(long id, GeoPointDto point) {
		return candidateAt(id, PlaceCategory.FOOD, 0.5, point);
	}

	private static PlaceCandidateDto candidateAt(long id, PlaceCategory category, double score, GeoPointDto point) {
		return new PlaceCandidateDto(PlaceType.LOCAL_POI, id, "후보" + id, category, point,
				null, null, null, null, null, null, score);
	}

	public static TimelineSlotDto slot(int seqNo) {
		return slot(seqNo, "장소" + seqNo);
	}

	public static TimelineSlotDto slot(int seqNo, String placeName) {
		return new TimelineSlotDto(seqNo, PlaceType.LOCAL_POI, 100L + seqNo, placeName, PlaceCategory.FOOD,
				pointOf(seqNo), START.plusHours(seqNo), START.plusHours(seqNo).plusMinutes(30), 30,
				null, false, null, null);
	}

	public static TimelineDto timeline(List<TimelineSlotDto> slots) {
		return new TimelineDto(START, null, false, slots, null, false, END);
	}

	public static PlanInputDto planInput(
			List<PlaceCandidateDto> candidates, GeoPointDto returnPoint, List<TimelineSlotDto> lockedItems) {
		return new PlanInputDto(candidates, ORIGIN, START, END, returnPoint, null,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, lockedItems);
	}

	/** 8필드가 모두 null 인 조건. ExtractedConditionDto.empty() 에 의존하지 않기 위해 직접 만든다. */
	public static ExtractedConditionDto allNullCondition() {
		return new ExtractedConditionDto(null, null, null, null, null, null, null, null);
	}
}
