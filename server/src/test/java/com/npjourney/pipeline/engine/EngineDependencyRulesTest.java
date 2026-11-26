package com.npjourney.pipeline.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * engine 의존 경계·결정론 금지 목록(AC-G1~G4). 소스 텍스트를 스캔한다. Gradle 테스트 작업 디렉터리는 server/ 이다.
 */
@DisplayName("pipeline.engine 의존 경계 (소스 텍스트 스캔)")
class EngineDependencyRulesTest {

	private static final Path ENGINE_SOURCE = Path.of("src/main/java/com/npjourney/pipeline/engine");
	private static final int ENGINE_SOURCE_COUNT = 16;
	private static final Set<String> SPRING_ALLOWED =
			Set.of("StayTimeProperties.java", "StayTimePolicy.java", "JourneyEngineConfig.java");
	private static final String ENGINE_FILE = "JourneyEngine.java";
	private static final String RATING_WEIGHT_IMPORT = "import com.npjourney.pipeline.port.RatingWeightProvider;";

	private static List<Path> engineSources() throws IOException {
		try (Stream<Path> files = Files.walk(ENGINE_SOURCE)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	private static List<String> importsContaining(Path file, String fragment) throws IOException {
		return Files.readAllLines(file).stream()
				.map(String::strip)
				.filter(line -> line.startsWith("import ") && line.contains(fragment))
				.toList();
	}

	private static String fileName(Path file) {
		return file.getFileName().toString();
	}

	@Test
	@DisplayName("AC-G1: 스캔 대상 engine 소스는 16개다 (빈 스캔으로 통과하지 않도록)")
	void engineSourcesAreFound() throws IOException {
		assertThat(engineSources()).hasSize(ENGINE_SOURCE_COUNT);
	}

	@ParameterizedTest(name = "AC-G1: engine 소스에 \"{0}\" import 가 없다")
	@ValueSource(strings = {"jakarta.persistence", "org.springframework.data", ".entity.", "common.embeddable",
			"pipeline.fake"})
	void engineDoesNotImportPersistenceOrFake(String forbidden) throws IOException {
		for (Path file : engineSources()) {
			assertThat(importsContaining(file, forbidden)).as("%s", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-G2: org.springframework import 는 StayTimeProperties·StayTimePolicy·JourneyEngineConfig 에만 있다")
	void springImportsOnlyInAllowedFiles() throws IOException {
		for (Path file : engineSources()) {
			if (!SPRING_ALLOWED.contains(fileName(file))) {
				assertThat(importsContaining(file, "org.springframework")).as("%s", fileName(file)).isEmpty();
			}
		}
	}

	@Test
	@DisplayName("AC-G2: pipeline.port import 는 JourneyEngine 의 RatingWeightProvider 하나뿐이다")
	void onlyRatingWeightProviderPortIsImported() throws IOException {
		for (Path file : engineSources()) {
			List<String> portImports = importsContaining(file, "pipeline.port.");
			if (fileName(file).equals(ENGINE_FILE)) {
				assertThat(portImports).containsExactly(RATING_WEIGHT_IMPORT);
			} else {
				assertThat(portImports).as("%s", fileName(file)).isEmpty();
			}
		}
	}

	@ParameterizedTest(name = "AC-G3: engine 소스에 \"{0}\" 문자열이 없다 (결정론 금지 목록)")
	@ValueSource(strings = {"HashMap", "HashSet", "groupingBy", "parallelStream", "Random", "now(", "ZoneId", "Clock"})
	void engineAvoidsNondeterministicApis(String forbidden) throws IOException {
		for (Path file : engineSources()) {
			assertThat(Files.readString(file)).as("%s", fileName(file)).doesNotContain(forbidden);
		}
	}

	@Test
	@DisplayName("AC-G4: pipeline/engine 아래에 하위 디렉터리가 없다 (dto/ jacoco 제외 회피)")
	void engineHasNoSubdirectories() throws IOException {
		try (Stream<Path> children = Files.list(ENGINE_SOURCE)) {
			assertThat(children.filter(Files::isDirectory).toList()).isEmpty();
		}
	}

	// ---- engine-2 연장: AC-G2(설정 record), AC-G5 ----

	private static final Path PIPELINE_SOURCE = Path.of("src/main/java/com/npjourney/pipeline");
	private static final String RULE_PROPERTIES_FILE = "EngineRuleProperties.java";
	private static final int DTO_COUNT = 11;
	private static final int PORT_COUNT = 8;

	@ParameterizedTest(name = "AC-G2[engine-2]: EngineRuleProperties 에 \"{0}\" 가 없다 (Spring 비의존 record)")
	@ValueSource(strings = {"@ConfigurationProperties", "@Component", "org.springframework"})
	void acG2e2_engineRulePropertiesIsFreeOfSpring(String forbidden) throws IOException {
		List<String> codeLines = Files.readAllLines(ENGINE_SOURCE.resolve(RULE_PROPERTIES_FILE)).stream()
				.map(String::strip)
				.filter(line -> !line.startsWith("*") && !line.startsWith("/*") && !line.startsWith("//"))
				.toList();
		assertThat(codeLines).noneMatch(line -> line.contains(forbidden));
	}

	@Test
	@DisplayName("AC-G5[engine-2]: pipeline/dto 는 11개, pipeline/port 는 8개로 변하지 않는다")
	void acG5_dtoAndPortFileCountsAreUnchanged() throws IOException {
		assertThat(javaFileCount("dto")).isEqualTo(DTO_COUNT);
		assertThat(javaFileCount("port")).isEqualTo(PORT_COUNT);
	}

	private static long javaFileCount(String subPackage) throws IOException {
		try (Stream<Path> files = Files.walk(PIPELINE_SOURCE.resolve(subPackage))) {
			return files.filter(path -> path.toString().endsWith(".java")).count();
		}
	}
}
