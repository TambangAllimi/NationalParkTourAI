package com.npjourney.journey.integration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * JdbcTemplate 로 journey·journey_item 행을 직접 넣는 픽스처(SES-01·JRN-01 을 거치지 않는다).
 * 읽기 API 테스트가 쓰기 API 의 결함에 영향받지 않게 하고, API 로는 만들 수 없는 상태(소유자 NULL, 시각을 UTC 로 저장,
 * seq_no 를 임의 순서로 삽입, 출발지·출처 NULL)를 만든다.
 *
 * <p>시각은 INSERT 때 지정한다: {@code set_updated_at} 트리거는 UPDATE 에만 걸리므로 {@code updated_at} 도 그대로 저장된다.
 * 기본값은 모두 UTC 오프셋이라 DB 에서 다시 읽은 값의 오프셋 정규화(AC-JR-T2)를 확인할 수 있다.
 * 컬럼의 NOT NULL·CHECK 는 V1 DDL 과 같다(한글 라벨, TEXT CHECK).
 */
public final class JourneyDbFixtures {

	public static final String STATUS_PLANNING = "계획중";
	public static final String STATUS_IN_PROGRESS = "진행중";
	public static final String STATUS_COMPLETED = "종료";

	public static final String ORIGIN_NAME = "전주시 덕진구";
	public static final OffsetDateTime DEPARTURE_UTC = OffsetDateTime.of(2026, 10, 17, 0, 0, 0, 0, ZoneOffset.UTC);
	public static final OffsetDateTime CREATED_UTC = OffsetDateTime.of(2026, 1, 2, 3, 0, 0, 0, ZoneOffset.UTC);
	public static final OffsetDateTime UPDATED_UTC = OffsetDateTime.of(2026, 1, 2, 3, 30, 0, 0, ZoneOffset.UTC);

	private static final String INSERT_JOURNEY = """
			insert into journey (journey_id, user_id, session_id, region, title, status, duration_type, transport,
			    start_date, origin_name, origin_lat, origin_lng, departure_time, origin_travel_min,
			    origin_travel_estimated, return_travel_min, return_travel_estimated, memo, reason_status,
			    created_at, updated_at)
			values (cast(? as uuid), ?, ?, ?, ?, ?, ?, ?, cast(? as date), ?, ?, ?, cast(? as timestamptz), ?, ?, ?, ?,
			    ?, ?, cast(? as timestamptz), cast(? as timestamptz))
			""";

	private static final String INSERT_ITEM = """
			insert into journey_item (journey_id, seq_no, place_type, place_ref_id, place_name, lat, lng, category,
			    arrival_time, departure_time, duration_min, travel_time_to_next_min, travel_estimated, is_completed,
			    recommend_reason, source, source_url, added_via, created_at, updated_at)
			values (cast(? as uuid), ?, ?, ?, ?, ?, ?, ?, cast(? as timestamptz), cast(? as timestamptz), ?, ?, ?, ?, ?,
			    ?, ?, ?, cast(? as timestamptz), cast(? as timestamptz))
			""";

	/** journey 한 행의 값. 기본값은 {@link #of(String)}. */
	public record JourneySpec(String ownerUserId, String sessionId, String region, String title, String status,
			String durationType, String transport, LocalDate startDate, String originName, Double originLat,
			Double originLng, OffsetDateTime departureTime, Integer originTravelMin, boolean originTravelEstimated,
			Integer returnTravelMin, boolean returnTravelEstimated, String memo, String reasonStatus,
			OffsetDateTime createdAt, OffsetDateTime updatedAt) {

		/** 내장산 당일, 계획중, reason_status DONE, 출발 2026-10-17 00:00Z(=09:00+09:00), 출발지 좌표 있음. */
		public static JourneySpec of(String ownerUserIdOrNull) {
			return new JourneySpec(ownerUserIdOrNull, null, "내장산", "내장산 국립공원 당일여행", STATUS_PLANNING, "당일", "자차",
					LocalDate.of(2026, 10, 17), ORIGIN_NAME, 35.847, 127.13, DEPARTURE_UTC, 60, true, 60, true, null,
					"DONE", CREATED_UTC, UPDATED_UTC);
		}

		public JourneySpec withSessionId(String value) {
			return new JourneySpec(ownerUserId, value, region, title, status, durationType, transport, startDate,
					originName, originLat, originLng, departureTime, originTravelMin, originTravelEstimated,
					returnTravelMin, returnTravelEstimated, memo, reasonStatus, createdAt, updatedAt);
		}

		public JourneySpec withTitle(String value) {
			return new JourneySpec(ownerUserId, sessionId, region, value, status, durationType, transport, startDate,
					originName, originLat, originLng, departureTime, originTravelMin, originTravelEstimated,
					returnTravelMin, returnTravelEstimated, memo, reasonStatus, createdAt, updatedAt);
		}

		/** DB 라벨(계획중/진행중/종료). */
		public JourneySpec withStatus(String value) {
			return new JourneySpec(ownerUserId, sessionId, region, title, value, durationType, transport, startDate,
					originName, originLat, originLng, departureTime, originTravelMin, originTravelEstimated,
					returnTravelMin, returnTravelEstimated, memo, reasonStatus, createdAt, updatedAt);
		}

		public JourneySpec withMemo(String value) {
			return new JourneySpec(ownerUserId, sessionId, region, title, status, durationType, transport, startDate,
					originName, originLat, originLng, departureTime, originTravelMin, originTravelEstimated,
					returnTravelMin, returnTravelEstimated, value, reasonStatus, createdAt, updatedAt);
		}

		/** PENDING / DONE / FAILED. */
		public JourneySpec withReasonStatus(String value) {
			return new JourneySpec(ownerUserId, sessionId, region, title, status, durationType, transport, startDate,
					originName, originLat, originLng, departureTime, originTravelMin, originTravelEstimated,
					returnTravelMin, returnTravelEstimated, memo, value, createdAt, updatedAt);
		}

		public JourneySpec withUpdatedAt(OffsetDateTime value) {
			return new JourneySpec(ownerUserId, sessionId, region, title, status, durationType, transport, startDate,
					originName, originLat, originLng, departureTime, originTravelMin, originTravelEstimated,
					returnTravelMin, returnTravelEstimated, memo, reasonStatus, createdAt, value);
		}

		/** 출발지 좌표·출발 시각·이동 분이 모두 NULL 인 헤더. */
		public JourneySpec withoutDeparture() {
			return new JourneySpec(ownerUserId, sessionId, region, title, status, durationType, transport, startDate,
					null, null, null, null, null, false, null, false, memo, reasonStatus, createdAt, updatedAt);
		}

		/** duration_type·transport·start_date·title 이 NULL 인 헤더. */
		public JourneySpec withoutOptionalHeader() {
			return new JourneySpec(ownerUserId, sessionId, region, null, status, null, null, null, originName,
					originLat, originLng, departureTime, originTravelMin, originTravelEstimated, returnTravelMin,
					returnTravelEstimated, memo, reasonStatus, createdAt, updatedAt);
		}
	}

	/** journey_item 한 행의 값. */
	public record ItemSpec(int seqNo, String placeType, long placeRefId, String placeName, double lat, double lng,
			String category, OffsetDateTime arrivalTime, OffsetDateTime departureTime, Integer durationMin,
			Integer travelTimeToNextMin, boolean travelEstimated, boolean completed, String recommendReason,
			String source, String sourceUrl) {

		/**
		 * seqNo 번째 표준 항목: local_poi, 관광, 체류 30분, 다음 장소까지 10분(마지막이면 NULL), 출처 PLAN_B_공공,
		 * 도착 = 출발(DEPARTURE_UTC) + 30분 + (seqNo-1) × 60분, 모두 UTC 오프셋.
		 */
		public static ItemSpec standard(int seqNo, boolean last) {
			OffsetDateTime arrival = DEPARTURE_UTC.plusMinutes(30L + (seqNo - 1) * 60L);
			return new ItemSpec(seqNo, "local_poi", 900_000L + seqNo, "장소-" + seqNo, coordinate("35.4", seqNo),
					coordinate("126.8", seqNo), "관광", arrival, arrival.plusMinutes(30), 30, last ? null : 10, false, false,
					null, "PLAN_B_공공", null);
		}

		/** base + seqNo × 0.01 을 십진수로 계산한 double(예: 35.4 + 1 → 35.41). */
		private static double coordinate(String base, int seqNo) {
			return new BigDecimal(base).add(BigDecimal.valueOf(seqNo, 2)).doubleValue();
		}

		public ItemSpec withRecommendReason(String value) {
			return new ItemSpec(seqNo, placeType, placeRefId, placeName, lat, lng, category, arrivalTime, departureTime,
					durationMin, travelTimeToNextMin, travelEstimated, completed, value, source, sourceUrl);
		}

		public ItemSpec withCompleted(boolean value) {
			return new ItemSpec(seqNo, placeType, placeRefId, placeName, lat, lng, category, arrivalTime, departureTime,
					durationMin, travelTimeToNextMin, travelEstimated, value, recommendReason, source, sourceUrl);
		}

		/** source·source_url 이 NULL 인 항목(journey_item.source 는 NULL 허용). */
		public ItemSpec withoutSource() {
			return new ItemSpec(seqNo, placeType, placeRefId, placeName, lat, lng, category, arrivalTime, departureTime,
					durationMin, travelTimeToNextMin, travelEstimated, completed, recommendReason, null, null);
		}
	}

	private final JdbcTemplate jdbc;

	public JourneyDbFixtures(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** 초 단위까지 항상 쓰는 ISO 문자열(PostgreSQL timestamptz 로 캐스팅). null 이면 null. */
	private static String timestamp(OffsetDateTime value) {
		return value == null ? null : DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value);
	}

	/** 항목 없이 journey 한 행을 넣는다. */
	public UUID insertJourney(JourneySpec spec) {
		UUID journeyId = UUID.randomUUID();
		jdbc.update(INSERT_JOURNEY, journeyId.toString(), spec.ownerUserId(), spec.sessionId(), spec.region(),
				spec.title(), spec.status(), spec.durationType(), spec.transport(),
				spec.startDate() == null ? null : spec.startDate().toString(), spec.originName(), spec.originLat(),
				spec.originLng(), timestamp(spec.departureTime()),
				spec.originTravelMin(), spec.originTravelEstimated(), spec.returnTravelMin(),
				spec.returnTravelEstimated(), spec.memo(), spec.reasonStatus(), timestamp(spec.createdAt()),
				timestamp(spec.updatedAt()));
		return journeyId;
	}

	/** journey 에 항목 한 행을 넣는다(seq_no 순서는 호출 순서와 무관하다). 생성된 item_id 를 돌려준다. */
	public long insertItem(UUID journeyId, ItemSpec item) {
		jdbc.update(INSERT_ITEM, journeyId.toString(), item.seqNo(), item.placeType(), item.placeRefId(),
				item.placeName(), item.lat(), item.lng(), item.category(),
				timestamp(item.arrivalTime()),
				timestamp(item.departureTime()), item.durationMin(),
				item.travelTimeToNextMin(), item.travelEstimated(), item.completed(), item.recommendReason(),
				item.source(), item.sourceUrl(), "initial", timestamp(CREATED_UTC), timestamp(UPDATED_UTC));
		Long itemId = jdbc.queryForObject(
				"select item_id from journey_item where journey_id = cast(? as uuid) and seq_no = ?", Long.class,
				journeyId.toString(), item.seqNo());
		return itemId == null ? -1L : itemId;
	}

	/** 표준 항목 1..itemCount 를 가진 journey 를 넣는다(itemCount 0 이면 항목 없음). */
	public UUID insertJourneyWithItems(JourneySpec spec, int itemCount) {
		return insertJourneyWithItems(spec, IntStream.rangeClosed(1, itemCount)
				.mapToObj(seqNo -> ItemSpec.standard(seqNo, seqNo == itemCount)).toList());
	}

	/** 주어진 항목들(삽입 순서 그대로)을 가진 journey 를 넣는다. */
	public UUID insertJourneyWithItems(JourneySpec spec, List<ItemSpec> items) {
		UUID journeyId = insertJourney(spec);
		items.forEach(item -> insertItem(journeyId, item));
		return journeyId;
	}
}
