package com.npjourney.journey.integration;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.journey.replan.ScriptableConditionExtraction;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.port.ConditionExtraction;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 재계획 통합 테스트 전용 포트 스텁(Step A' 자유 텍스트 해석). JourneyPortStubs·EditPortStubs 와 같은 방식으로 @Primary 로
 * Fake 를 가린다. 후보 검색·이동시간·Step E 는 JourneyPortStubs 의 스크립트 가능한 빈을 그대로 쓴다.
 *
 * <p>1차 단위 테스트의 {@link ScriptableConditionExtraction}(결과·예외·호출 수·트랜잭션 여부 기록)을 재사용하되 컨텍스트가
 * 테스트 사이에 공유되므로 {@link ReplanConditionExtraction#reset()} 이 새 인스턴스로 바꿔 기록을 비운다. 이 설정을 import
 * 하는 컨텍스트는 replan 통합 테스트만 쓴다(기존 통합 테스트의 컨텍스트에는 영향이 없다).
 */
@TestConfiguration(proxyBeanMethods = false)
public class ReplanIntegrationStubs {

	/** 교체 가능한 {@link ScriptableConditionExtraction} 을 감싼 ConditionExtraction. */
	public static final class ReplanConditionExtraction implements ConditionExtraction {

		private volatile ScriptableConditionExtraction current = new ScriptableConditionExtraction();

		/** 결과·예외 지정과 호출 기록(횟수·인자·트랜잭션 여부)을 읽는 스크립트. */
		public ScriptableConditionExtraction script() {
			return current;
		}

		/** 기록과 스크립트를 비운다(기본 결과는 빈 목록, Fake 와 같다). */
		public void reset() {
			current = new ScriptableConditionExtraction();
		}

		@Override
		public ExtractedConditionDto extract(String userText, ExtractedConditionDto alreadyInput) {
			return current.extract(userText, alreadyInput);
		}

		@Override
		public List<ReplanReason> interpretReplan(String reasonText) {
			return current.interpretReplan(reasonText);
		}
	}

	@Bean
	@Primary
	ReplanConditionExtraction replanConditionExtraction() {
		return new ReplanConditionExtraction();
	}
}
