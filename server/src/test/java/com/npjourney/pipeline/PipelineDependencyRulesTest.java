package com.npjourney.pipeline;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 의존 경계(AC-G). ArchUnit 없이 소스 텍스트의 import 줄을 스캔한다.
 * Gradle 테스트 작업 디렉터리는 server/ 이다.
 */
@DisplayName("pipeline 의존 경계 (소스 텍스트 스캔)")
class PipelineDependencyRulesTest {

	private static final Path PIPELINE_SOURCE = Path.of("src/main/java/com/npjourney/pipeline");
	private static final String CANDIDATE_SEARCH = "CandidateSearch.java";
	private static final String SESSION_CONDITION_IMPORT = "import com.npjourney.session.entity.SessionCondition;";
	private static final int DTO_COUNT = 11;
	private static final int PORT_COUNT = 8;

	private static List<Path> javaFilesIn(String subPackage) throws IOException {
		try (Stream<Path> files = Files.walk(PIPELINE_SOURCE.resolve(subPackage))) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	private static List<String> importLines(Path file) throws IOException {
		return Files.readAllLines(file).stream()
				.map(String::strip)
				.filter(line -> line.startsWith("import "))
				.toList();
	}

	private static List<String> importsContaining(Path file, String fragment) throws IOException {
		return importLines(file).stream().filter(line -> line.contains(fragment)).toList();
	}

	private static boolean isCandidateSearch(Path file) {
		return file.getFileName().toString().equals(CANDIDATE_SEARCH);
	}

	@Test
	@DisplayName("AC-G1: 스캔 대상 dto 소스는 11개다 (빈 스캔으로 통과하지 않도록)")
	void dtoSourcesAreFound() throws IOException {
		assertThat(javaFilesIn("dto")).hasSize(DTO_COUNT);
	}

	@ParameterizedTest(name = "AC-G1: dto 소스에 \"{0}\" import 가 없다")
	@ValueSource(strings = {"org.springframework.data", "jakarta.persistence", ".entity.", "common.embeddable"})
	void dtoSourcesDoNotImportPersistenceTypes(String forbidden) throws IOException {
		for (Path file : javaFilesIn("dto")) {
			assertThat(importsContaining(file, forbidden)).as("%s", file.getFileName()).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-G2: 스캔 대상 port 소스는 8개다 (빈 스캔으로 통과하지 않도록)")
	void portSourcesAreFound() throws IOException {
		assertThat(javaFilesIn("port")).hasSize(PORT_COUNT);
	}

	@ParameterizedTest(name = "AC-G2: port 소스에 \"{0}\" import 가 없다")
	@ValueSource(strings = {"org.springframework.data", "jakarta.persistence"})
	void portSourcesDoNotImportSpringDataOrJpa(String forbidden) throws IOException {
		for (Path file : javaFilesIn("port")) {
			assertThat(importsContaining(file, forbidden)).as("%s", file.getFileName()).isEmpty();
		}
	}

	@ParameterizedTest(name = "AC-G2: CandidateSearch 외 7개 포트에 \"{0}\" import 가 없다")
	@ValueSource(strings = {".entity.", "common.embeddable"})
	void otherPortsDoNotImportEntityOrEmbeddable(String forbidden) throws IOException {
		List<Path> others = javaFilesIn("port").stream().filter(file -> !isCandidateSearch(file)).toList();

		assertThat(others).hasSize(PORT_COUNT - 1);
		for (Path file : others) {
			assertThat(importsContaining(file, forbidden)).as("%s", file.getFileName()).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-G2: CandidateSearch 는 SessionCondition 만 .entity. 로 import 한다")
	void candidateSearchImportsOnlySessionConditionEntity() throws IOException {
		Path candidateSearch = javaFilesIn("port").stream().filter(PipelineDependencyRulesTest::isCandidateSearch)
				.findFirst().orElseThrow();

		assertThat(importsContaining(candidateSearch, ".entity.")).containsExactly(SESSION_CONDITION_IMPORT);
	}

	@Test
	@DisplayName("AC-G2: CandidateSearch 는 common.embeddable 을 import 하지 않는다")
	void candidateSearchDoesNotImportEmbeddable() throws IOException {
		Path candidateSearch = javaFilesIn("port").stream().filter(PipelineDependencyRulesTest::isCandidateSearch)
				.findFirst().orElseThrow();

		assertThat(importsContaining(candidateSearch, "common.embeddable")).isEmpty();
	}

	@Test
	@DisplayName("AC-G3: 모든 포트·DTO 소스에 대응하는 클래스가 컴파일되어 로드된다")
	void allPortAndDtoClassesAreCompiled() throws IOException {
		for (String subPackage : List.of("port", "dto")) {
			for (Path file : javaFilesIn(subPackage)) {
				String simpleName = file.getFileName().toString().replace(".java", "");
				String className = "com.npjourney.pipeline." + subPackage + "." + simpleName;

				assertThat(loadable(className)).as(className).isTrue();
			}
		}
	}

	@Test
	@DisplayName("AC-G3: 포트 시그니처에 PlaceRef 가 없다")
	void portSignaturesDoNotUsePlaceRef() throws IOException {
		for (Path file : javaFilesIn("port")) {
			String simpleName = file.getFileName().toString().replace(".java", "");
			Class<?> port = loadClass("com.npjourney.pipeline.port." + simpleName);

			for (var method : port.getDeclaredMethods()) {
				assertThat(method.toGenericString()).as("%s.%s", simpleName, method.getName()).doesNotContain("PlaceRef");
			}
		}
	}

	private static boolean loadable(String className) {
		try {
			Class.forName(className);
			return true;
		} catch (ClassNotFoundException e) {
			return false;
		}
	}

	private static Class<?> loadClass(String className) {
		try {
			return Class.forName(className);
		} catch (ClassNotFoundException e) {
			throw new AssertionError("컴파일된 클래스를 찾을 수 없다: " + className, e);
		}
	}
}
