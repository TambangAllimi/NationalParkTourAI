package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.TestcontainersConfiguration;
import com.npjourney.pipeline.fake.FakeConditionExtraction;
import com.npjourney.pipeline.fake.FakeReasonGeneration;
import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.pipeline.port.ReasonGeneration;
import com.npjourney.record.service.FakeStoryGeneration;
import com.npjourney.record.service.StoryGeneration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * fake 프로필 전체 컨텍스트(AC-EX-X1). Ollama 없이 기동해야 한다(Spring AI 자동 구성이 기동 시 연결하지 않음).
 * DB 는 Testcontainers PostgreSQL(Docker 필요).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@ActiveProfiles("fake")
@DisplayName("fake 프로필에서 LLM 실구현 미등록")
class LlmProfileRegistrationTest {

	@Autowired
	private ApplicationContext context;

	@Test
	@DisplayName("AC-EX-X1 ConditionExtraction 빈은 FakeConditionExtraction 하나이고 ConditionExtractionService·LlmClient 는 없다")
	void onlyFakeConditionExtractionRegistered() {
		assertThat(context.getBeansOfType(ConditionExtraction.class)).hasSize(1).allSatisfy(
				(name, bean) -> assertThat(bean).isInstanceOf(FakeConditionExtraction.class));
		assertThat(context.getBeanNamesForType(ConditionExtractionService.class)).isEmpty();
		assertThat(context.getBeanNamesForType(LlmClient.class)).isEmpty();
		assertThat(context.getBeanNamesForType(LlmProperties.class)).isEmpty();
	}

	@Test
	@DisplayName("AC-RE-H3 ReasonGeneration 빈은 FakeReasonGeneration 하나이고 ReasonGenerationService 는 없다")
	void onlyFakeReasonGenerationRegistered() {
		assertThat(context.getBeansOfType(ReasonGeneration.class)).hasSize(1).allSatisfy(
				(name, bean) -> assertThat(bean).isInstanceOf(FakeReasonGeneration.class));
		assertThat(context.getBeanNamesForType(ReasonGenerationService.class)).isEmpty();
	}

	@Test
	@DisplayName("AC-ST-H3 StoryGeneration 빈은 FakeStoryGeneration 하나이고 StoryGenerationService 는 없다")
	void onlyFakeStoryGenerationRegistered() {
		assertThat(context.getBeansOfType(StoryGeneration.class)).hasSize(1).allSatisfy(
				(name, bean) -> assertThat(bean).isInstanceOf(FakeStoryGeneration.class));
		assertThat(context.getBeanNamesForType(StoryGenerationService.class)).isEmpty();
	}
}
