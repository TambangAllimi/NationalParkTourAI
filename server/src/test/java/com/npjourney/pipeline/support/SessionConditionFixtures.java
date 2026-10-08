package com.npjourney.pipeline.support;

import com.npjourney.common.enums.ParkName;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.entity.SessionCondition;

/** 포트 테스트용 SessionCondition. 리플렉션 대신 도메인 메서드(create + applyForm)로 만든다. */
public final class SessionConditionFixtures {

	private static final String SESSION_ID = "session-test-1";

	private SessionConditionFixtures() {
	}

	/** region 만 채운 조건. user·theme 은 null 이다. region 이 null 이면 권역 미정 조건이다. */
	public static SessionCondition withRegion(ParkName region) {
		SessionCondition condition = SessionCondition.create(SESSION_ID, null);
		condition.applyForm(new SessionConditionRequestDto(null, region, null, null, null, null, null, null, null,
				null, null, null, null, null), null);
		return condition;
	}
}
