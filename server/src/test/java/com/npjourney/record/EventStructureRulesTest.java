package com.npjourney.record;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.record.controller.EventLogController;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.repository.Repository;

/** event 슬라이스 구조·경계(AC-EV-E3). 소스 텍스트 스캔과 리플렉션만 쓰고 Spring 을 띄우지 않는다. */
@DisplayName("event 구조·경계 규칙 (소스 스캔, 리플렉션)")
class EventStructureRulesTest {

	private static final Path SERVICE_SOURCE = Path
			.of("src/main/java/com/npjourney/record/service/EventLogService.java");

	@Test
	@DisplayName("AC-EV-E3 EventLogService 는 pipeline.* 를 import 하지 않는다")
	void serviceDoesNotImportPipeline() throws IOException {
		List<String> imports = Files.readAllLines(SERVICE_SOURCE).stream().map(String::strip)
				.filter(line -> line.startsWith("import ")).toList();

		assertThat(imports).as("빈 스캔으로 통과하지 않도록").isNotEmpty();
		assertThat(imports).noneMatch(line -> line.contains("com.npjourney.pipeline"));
	}

	@Test
	@DisplayName("AC-EV-E3 EventLogController 는 Repository 를 필드·생성자로 주입받지 않는다")
	void controllerDoesNotInjectRepositories() {
		Stream<Class<?>> fieldTypes = Arrays.stream(EventLogController.class.getDeclaredFields()).map(Field::getType);
		Stream<Class<?>> constructorTypes = Arrays.stream(EventLogController.class.getDeclaredConstructors())
				.map(Constructor::getParameterTypes).flatMap(Arrays::stream);

		List<Class<?>> injected = Stream.concat(fieldTypes, constructorTypes).toList();

		assertThat(injected).as("빈 스캔으로 통과하지 않도록").isNotEmpty();
		assertThat(injected).noneMatch(type -> Repository.class.isAssignableFrom(type)
				|| type.getSimpleName().endsWith("Repository"));
	}
}
