package com.npjourney.session.support;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.dto.SessionConditionResponseDto;
import java.time.LocalDate;
import java.time.LocalTime;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** session 슬라이스 테스트 공용 값. 계약 JSON(session.create.json)의 예시 값과 같다. */
public final class SessionFixtures {

	public static final String CREATE_CONTRACT = "session.create.json";
	public static final String GET_CONTRACT = "session.get.json";
	public static final String JOURNEY_CONTRACT = "journey.stub.json";

	/** 계약 예시의 sessionId. */
	public static final String CONTRACT_SESSION_ID = "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34";

	private SessionFixtures() {
	}

	/** 계약 request.body 와 같은 14필드 요청(themeId 만 바꿀 수 있다). */
	public static SessionConditionRequestDto fullRequest(Long themeId) {
		return new SessionConditionRequestDto(themeId, ParkName.NAEJANGSAN, "단풍 구경", "부모님", "한식",
				LocalDate.of(2026, 10, 17), DurationType.DAY_TRIP, "전주시 덕진구", 35.847, 127.13,
				LocalTime.of(8, 0), LocalTime.of(18, 0), TransportType.PRIVATE_CAR, WalkLevel.NORMAL);
	}

	/** 모든 필드가 null 인 요청({} 와 같다). */
	public static SessionConditionRequestDto emptyRequest() {
		return new SessionConditionRequestDto(null, null, null, null, null, null, null, null, null, null, null,
				null, null, null);
	}

	/** region 만 채운 요청. */
	public static SessionConditionRequestDto regionOnly(ParkName region) {
		return new SessionConditionRequestDto(null, region, null, null, null, null, null, null, null, null, null,
				null, null, null);
	}

	/** 계약 /responses/201/data 와 같은 값의 응답 DTO. */
	public static SessionConditionResponseDto contractResponse() {
		return new SessionConditionResponseDto(CONTRACT_SESSION_ID, 1L, ParkName.NAEJANGSAN, "단풍 구경", "부모님", "한식",
				LocalDate.of(2026, 10, 17), DurationType.DAY_TRIP, "전주시 덕진구", 35.847, 127.13,
				LocalTime.of(8, 0), LocalTime.of(18, 0), TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null);
	}

	/** 계약 request.body JSON 문자열. themeIdOrNull 이 null 이면 themeId 키를 지운다. */
	public static String contractCreateBody(Long themeIdOrNull) {
		ObjectNode body = (ObjectNode) ApiJson.contract(CREATE_CONTRACT).at("/request/body").deepCopy();
		if (themeIdOrNull == null) {
			body.remove("themeId");
		}
		else {
			body.put("themeId", themeIdOrNull);
		}
		return body.toString();
	}

	/** 계약 JSON 의 jsonPointer 위치 노드. */
	public static JsonNode contractNode(String file, String jsonPointer) {
		return ApiJson.contract(file).at(jsonPointer);
	}

	/** node 의 복사본에서 주어진 키들을 지운다(비교에서 제외할 값용). */
	public static ObjectNode without(JsonNode node, String... keys) {
		ObjectNode copy = (ObjectNode) node.deepCopy();
		for (String key : keys) {
			copy.remove(key);
		}
		return copy;
	}
}
