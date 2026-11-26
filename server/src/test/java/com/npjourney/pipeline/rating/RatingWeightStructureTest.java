package com.npjourney.pipeline.rating;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.port.RatingWeightProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** rating 구조·의존 경계(AC-RW-S1). 소스 텍스트 스캔. Gradle 테스트 작업 디렉터리는 server/ 이다. */
@DisplayName("rating 구조 · 의존 경계 (소스 스캔)")
class RatingWeightStructureTest {

	private static final Path RATING = Path.of("src/main/java/com/npjourney/pipeline/rating");

	private static List<String> importLines(String fileName) throws IOException {
		return Files.readAllLines(RATING.resolve(fileName)).stream()
				.map(String::strip)
				.filter(line -> line.startsWith("import "))
				.toList();
	}

	@Test
	@DisplayName("AC-RW-S1 RatingWeightPolicy 는 org.springframework·jakarta 를 import 하지 않는다")
	void policyIsPureJava() throws IOException {
		assertThat(importLines("RatingWeightPolicy.java"))
				.noneMatch(line -> line.contains("org.springframework") || line.contains("jakarta."));
	}

	@Test
	@DisplayName("AC-RW-S1 RatingWeightService 는 pipeline.engine 을 import 하지 않는다")
	void serviceDoesNotDependOnEngine() throws IOException {
		assertThat(importLines("RatingWeightService.java")).isNotEmpty()
				.noneMatch(line -> line.contains("pipeline.engine"));
	}

	@Test
	@DisplayName("AC-RW-S1·S2 RatingWeightService 는 @Component @Profile(\"!fake\") 이고 RatingWeightProvider 를 구현한다")
	void serviceIsNonFakeComponent() {
		Profile profile = RatingWeightService.class.getAnnotation(Profile.class);

		assertThat(RatingWeightService.class.isAnnotationPresent(Component.class)).isTrue();
		assertThat(profile).isNotNull();
		assertThat(profile.value()).containsExactly("!fake");
		assertThat(RatingWeightProvider.class).isAssignableFrom(RatingWeightService.class);
	}
}
