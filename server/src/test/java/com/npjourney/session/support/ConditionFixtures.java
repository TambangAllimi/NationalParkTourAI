package com.npjourney.session.support;

import static com.npjourney.session.support.SessionFixtures.CONTRACT_SESSION_ID;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.session.dto.SessionConditionResponseDto;
import java.time.LocalDate;
import java.time.LocalTime;

/** condition 슬라이스(SES-02, USR-02~04) 테스트 공용 값. 값은 계약 JSON 의 예시와 같다. */
public final class ConditionFixtures {

	public static final String REFINE_CONTRACT = "session.refine.json";
	public static final String PROFILE_GET_CONTRACT = "user.profile.get.json";
	public static final String PROFILE_PUT_CONTRACT = "user.profile.put.json";
	public static final String PREFILL_CONTRACT = "user.prefill.json";

	private ConditionFixtures() {
	}

	/** session.refine.json /responses/200/data 의 17필드 부분과 같은 응답(travelStyle·restLevel 만 지정). */
	public static SessionConditionResponseDto responseOf(String sessionId, String travelStyle, RestLevel restLevel) {
		return new SessionConditionResponseDto(sessionId, 1L, ParkName.NAEJANGSAN, "단풍 구경", "부모님", "한식",
				LocalDate.of(2026, 10, 17), DurationType.DAY_TRIP, "전주시 덕진구", 35.847, 127.13, LocalTime.of(8, 0),
				LocalTime.of(18, 0), TransportType.PRIVATE_CAR, WalkLevel.NORMAL, travelStyle, restLevel);
	}

	public static SessionConditionResponseDto responseOf(String travelStyle, RestLevel restLevel) {
		return responseOf(CONTRACT_SESSION_ID, travelStyle, restLevel);
	}

	/** 폼 6필드(region, companion, durationType, transport, maxWalkLevel, foodPref)만 있는 현재 조건. */
	public static ExtractedConditionDto formCondition() {
		return new ExtractedConditionDto(ParkName.NAEJANGSAN, "부모님", DurationType.DAY_TRIP, TransportType.PRIVATE_CAR,
				WalkLevel.NORMAL, "한식", null, null);
	}
}
