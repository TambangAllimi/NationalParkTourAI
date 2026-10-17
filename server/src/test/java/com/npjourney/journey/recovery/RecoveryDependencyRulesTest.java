package com.npjourney.journey.recovery;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * journey/recovery 패키지 구조(AC-MG-S11). 서비스만 호출하는 얇은 정리기여야 하므로 영속성·pipeline 의존, 자체 트랜잭션,
 * Step E 실행기(ReasonGenerationRunner) 참조가 없어야 한다. ArchUnit 없이 소스 텍스트로 확인한다(기존 방식).
 * Gradle 테스트 작업 디렉터리는 server/ 이다.
 */
@DisplayName("journey/recovery 의존 경계 (소스 텍스트 스캔)")
class RecoveryDependencyRulesTest {

	private static final Path RECOVERY = Path.of("src/main/java/com/npjourney/journey/recovery");
	private static final List<String> FORBIDDEN_IMPORT_FRAGMENTS = List.of(".repository.", ".entity.",
			"jakarta.persistence", "org.springframework.data", "com.npjourney.pipeline");

	private static List<Path> sources() throws IOException {
		try (Stream<Path> files = Files.walk(RECOVERY)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	@Test
	@DisplayName("AC-MG-S11 소스는 .repository.·.entity.·jakarta.persistence·org.springframework.data·com.npjourney.pipeline 을 import 하지 않는다")
	void noPersistenceOrPipelineImports() throws IOException {
		List<Path> sources = sources();

		assertThat(sources).as("정리기 소스가 있다").isNotEmpty();
		for (Path source : sources) {
			List<String> imports = Files.readAllLines(source).stream().map(String::strip)
					.filter(line -> line.startsWith("import ")).toList();
			for (String fragment : FORBIDDEN_IMPORT_FRAGMENTS) {
				assertThat(imports).as("%s 의 import 에 %s 가 없다", source.getFileName(), fragment)
						.noneMatch(line -> line.contains(fragment));
			}
		}
	}

	@Test
	@DisplayName("AC-MG-S11 소스에 @Transactional 이 없고 ReasonGenerationRunner 를 참조하지 않는다")
	void noOwnTransactionAndNoStepERunnerReference() throws IOException {
		for (Path source : sources()) {
			String text = Files.readString(source);
			assertThat(text).as(source.getFileName().toString()).doesNotContain("@Transactional")
					.doesNotContain("ReasonGenerationRunner");
		}
	}
}
