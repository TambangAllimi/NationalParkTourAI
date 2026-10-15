package com.npjourney.journey.contract;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.dto.JourneyEditPreviewResponseDto;
import com.npjourney.journey.dto.JourneyEndpointDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyLiveResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.dto.JourneyWeatherDto;
import com.npjourney.journey.dto.ReplacementCandidateResponseDto;
import com.npjourney.journey.dto.RouteSegmentDto;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * 계약 JSON 의 data 예시를 응답 DTO 로 바꾼다(WebMvc 테스트가 서비스 mock 의 반환값으로 쓰고, 실제 응답이 예시와
 * 키·값까지 같은지 비교한다). 시각은 예시의 +09:00 오프셋을 그대로 보존한다.
 */
public final class EditContractDtos {

	private EditContractDtos() {
	}

	private static OffsetDateTime time(JsonNode node, String key) {
		return node.get(key).isNull() ? null : OffsetDateTime.parse(node.get(key).stringValue());
	}

	private static String text(JsonNode node, String key) {
		return node.get(key).isNull() ? null : node.get(key).stringValue();
	}

	private static Integer intOrNull(JsonNode node, String key) {
		return node.get(key).isNull() ? null : node.get(key).intValue();
	}

	private static Long longOrNull(JsonNode node, String key) {
		return node.get(key).isNull() ? null : node.get(key).longValue();
	}

	private static GeoPointDto point(JsonNode node) {
		return new GeoPointDto(node.get("lat").doubleValue(), node.get("lng").doubleValue());
	}

	public static JourneyItemResponseDto item(JsonNode item) {
		return new JourneyItemResponseDto(longOrNull(item, "itemId"), item.get("seqNo").intValue(),
				PlaceType.valueOf(text(item, "placeType")), item.get("placeRefId").longValue(),
				text(item, "placeName"), PlaceCategory.valueOf(text(item, "category")), item.get("lat").doubleValue(),
				item.get("lng").doubleValue(), time(item, "arrivalTime"), time(item, "departureTime"),
				intOrNull(item, "durationMin"), intOrNull(item, "travelTimeToNextMin"),
				item.get("travelEstimated").booleanValue(), item.get("completed").booleanValue(),
				text(item, "recommendReason"),
				item.get("source").isNull() ? null : DataSource.valueOf(text(item, "source")), text(item, "sourceUrl"),
				AddedVia.valueOf(text(item, "addedVia")));
	}

	private static List<JourneyItemResponseDto> items(JsonNode array) {
		List<JourneyItemResponseDto> items = new ArrayList<>();
		for (JsonNode node : array) {
			items.add(item(node));
		}
		return items;
	}

	public static JourneyTimingDto timing(JsonNode timing) {
		return new JourneyTimingDto(time(timing, "departureTime"), intOrNull(timing, "originTravelMin"),
				timing.get("originTravelEstimated").booleanValue(), intOrNull(timing, "returnTravelMin"),
				timing.get("returnTravelEstimated").booleanValue(), time(timing, "returnArrivalTime"));
	}

	public static JourneyResponseDto journey(JsonNode data) {
		JsonNode origin = data.get("origin");
		JourneyEndpointDto endpoint = origin.isNull() ? null
				: new JourneyEndpointDto(text(origin, "name"), point(origin.get("point")));
		JsonNode timing = data.get("timing");
		List<RouteSegmentDto> segments = new ArrayList<>();
		for (JsonNode segment : data.get("segments")) {
			segments.add(new RouteSegmentDto(segment.get("fromSeqNo").intValue(), segment.get("toSeqNo").intValue(),
					intOrNull(segment, "durationMin"), segment.get("estimated").booleanValue()));
		}
		List<GeoPointDto> mapRoute = new ArrayList<>();
		for (JsonNode route : data.get("mapRoute")) {
			mapRoute.add(point(route));
		}
		return new JourneyResponseDto(UUID.fromString(text(data, "journeyId")), text(data, "title"),
				ParkName.valueOf(text(data, "region")), JourneyStatus.valueOf(text(data, "status")),
				DurationType.valueOf(text(data, "durationType")), TransportType.valueOf(text(data, "transport")),
				LocalDate.parse(text(data, "startDate")), items(data.get("items")), endpoint,
				timing.isNull() ? null : timing(timing), segments, data.get("routeEstimated").booleanValue(),
				ReasonStatus.valueOf(text(data, "reasonStatus")), text(data, "memo"), mapRoute,
				time(data, "createdAt"), time(data, "updatedAt"));
	}

	public static ReplacementCandidateResponseDto candidate(JsonNode node) {
		return new ReplacementCandidateResponseDto(PlaceType.valueOf(text(node, "placeType")),
				node.get("placeRefId").longValue(), text(node, "placeName"),
				PlaceCategory.valueOf(text(node, "category")), node.get("lat").doubleValue(),
				node.get("lng").doubleValue(),
				node.get("source").isNull() ? null : DataSource.valueOf(text(node, "source")), text(node, "sourceUrl"));
	}

	public static List<ReplacementCandidateResponseDto> candidates(JsonNode array) {
		List<ReplacementCandidateResponseDto> candidates = new ArrayList<>();
		for (JsonNode node : array) {
			candidates.add(candidate(node));
		}
		return candidates;
	}

	public static JourneyEditPreviewResponseDto preview(JsonNode data) {
		return new JourneyEditPreviewResponseDto(items(data.get("items")), timing(data.get("before")),
				timing(data.get("after")), data.get("deltaReturnMin").intValue(),
				data.get("overAvailableTime").booleanValue(), candidates(data.get("alternatives")));
	}

	public static JourneyLiveResponseDto live(JsonNode data) {
		JsonNode weather = data.get("weather");
		JourneyWeatherDto weatherDto = weather.isNull() ? null
				: new JourneyWeatherDto(JourneyWeatherDto.WeatherCondition.valueOf(text(weather, "condition")),
						intOrNull(weather, "temperatureCelsius"));
		return new JourneyLiveResponseDto(journey(data.get("journey")),
				data.get("currentItem").isNull() ? null : item(data.get("currentItem")),
				data.get("nextItem").isNull() ? null : item(data.get("nextItem")), weatherDto);
	}
}
