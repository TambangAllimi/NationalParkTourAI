package com.npjourney.pipeline.support;

import com.npjourney.common.enums.ParkName;
import com.npjourney.session.entity.SessionCondition;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * SessionCondition 은 값을 채우는 도메인 메서드가 아직 없다(session 슬라이스가 추가 예정).
 * 그 전까지 리플렉션으로 값을 넣는 곳을 이 클래스 한 군데로 모은다. 메서드가 생기면 이 클래스만 바꾼다.
 */
public final class SessionConditionFixtures {

	private static final String SESSION_ID = "session-test-1";

	private SessionConditionFixtures() {
	}

	/** region 만 채운 조건. user 는 null 이다. region 이 null 이면 권역 미정 조건이다. */
	public static SessionCondition withRegion(ParkName region) {
		SessionCondition condition = SessionCondition.create(SESSION_ID, null);
		ReflectionTestUtils.setField(condition, "region", region);
		return condition;
	}
}
