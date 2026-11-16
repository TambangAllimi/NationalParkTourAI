package com.npjourney.record;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.record.controller.PhotoController;
import com.npjourney.record.service.PhotoService;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** photo 슬라이스 구조 규칙(U4). 소스 텍스트와 리플렉션으로 고정한다. Gradle 테스트 작업 디렉터리는 server/ 이다. */
@DisplayName("photo 구조 규칙 (U4, 소스 텍스트 스캔 + 리플렉션)")
class PhotoStructureRulesTest {

	private static final Path RECORD = Path.of("src/main/java/com/npjourney/record");

	private static List<String> importLines(Path source) throws IOException {
		return Files.readAllLines(source).stream().map(String::strip).filter(line -> line.startsWith("import "))
				.toList();
	}

	@Test
	@DisplayName("U4 PhotoMatcher 는 순수 Java 다: jakarta.persistence·org.springframework import 가 없다")
	void matcherIsPureJava() throws IOException {
		List<String> imports = importLines(RECORD.resolve("service/PhotoMatcher.java"));

		assertThat(imports).isNotEmpty();
		assertThat(imports).noneMatch(line -> line.contains("jakarta.persistence") || line.contains("org.springframework"));
	}

	@Test
	@DisplayName("U4 PhotoController 의 인스턴스 필드는 PhotoService 하나이고 Repository 를 주입받지 않는다")
	void controllerDependsOnlyOnService() throws IOException {
		List<Field> fields = Arrays.stream(PhotoController.class.getDeclaredFields())
				.filter(field -> !Modifier.isStatic(field.getModifiers())).toList();

		assertThat(fields).extracting(Field::getType).containsExactly(PhotoService.class);
		assertThat(importLines(RECORD.resolve("controller/PhotoController.java")))
				.noneMatch(line -> line.contains(".repository."));
	}
}
