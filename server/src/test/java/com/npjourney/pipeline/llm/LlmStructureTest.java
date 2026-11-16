package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.pipeline.port.ReasonGeneration;
import com.npjourney.record.service.StoryGeneration;
import com.npjourney.record.service.TravelStoryCreateService;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

/** 구조·빈 등록 규칙(AC-EX-H1~H3). 리플렉션과 소스 텍스트 스캔만 쓰고 Spring 을 띄우지 않는다. 작업 디렉터리는 server/. */
@DisplayName("pipeline/llm 구조·경계 (리플렉션, 소스 스캔)")
class LlmStructureTest {

	private static final Path LLM_SOURCE = Path.of("src/main/java/com/npjourney/pipeline/llm");
	private static final Pattern CONDITION_EXTRACTION_AS_DEPENDENCY = Pattern
			.compile("\\bConditionExtraction\\s+\\w+\\s*[;,)]");
	private static final List<String> EXPECTED_FILES = List.of("ConditionExtractionService.java",
			"ConditionField.java", "EventLoggingLlmClient.java", "ExtractionPrompts.java",
			"ExtractionResponseParser.java", "LlmClient.java", "LlmConfig.java", "LlmProperties.java", "LlmStep.java", "LlmWarmup.java",
			"ReasonGenerationService.java", "ReasonPrompts.java", "ReasonResponseParser.java", "SpringAiLlmClient.java",
			"StoryGenerationService.java", "StoryPrompts.java", "StoryResponseParser.java");
	private static final Path RECORD_SOURCE = Path.of("src/main/java/com/npjourney/record");
	private static final List<String> ALLOWED_RECORD_IMPORTS = List.of(
			"import com.npjourney.record.repository.EventLogRepository;",
			"import com.npjourney.record.entity.EventLog;",
			"import com.npjourney.record.service.StoryGeneration;",
			"import com.npjourney.record.dto.VisitLogDto;",
			"import com.npjourney.record.dto.VisitLogItemDto;");
	private static final List<String> SPRING_AI_ADAPTER_FILES = List.of("LlmConfig.java", "SpringAiLlmClient.java");

	private static List<Path> llmSources() throws IOException {
		try (Stream<Path> files = Files.list(LLM_SOURCE)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	private static List<String> importsContaining(Path file, String fragment) throws IOException {
		return Files.readAllLines(file).stream().map(String::strip).filter(line -> line.startsWith("import "))
				.filter(line -> line.contains(fragment)).toList();
	}

	private static String fileName(Path path) {
		return path.getFileName().toString();
	}

	// ---- H1

	@Test
	@DisplayName("AC-EX-H1 ConditionExtractionService: @Service·@Profile(\"!fake\")·ConditionExtraction 구현")
	void serviceIsNonFakeImplementation() {
		assertThat(ConditionExtractionService.class.isAnnotationPresent(Service.class)).isTrue();
		assertThat(ConditionExtractionService.class.getAnnotation(Profile.class).value()).containsExactly("!fake");
		assertThat(ConditionExtraction.class).isAssignableFrom(ConditionExtractionService.class);
	}

	@Test
	@DisplayName("AC-EX-H1 LlmConfig: @Configuration·@Profile(\"!fake\")")
	void configIsNonFake() {
		assertThat(LlmConfig.class.isAnnotationPresent(Configuration.class)).isTrue();
		assertThat(LlmConfig.class.getAnnotation(Profile.class).value()).containsExactly("!fake");
	}

	@ParameterizedTest(name = "AC-EX-H1 {0} 는 @Component/@Service 빈이 아니다(LlmConfig 가 조립)")
	@ValueSource(classes = {SpringAiLlmClient.class, EventLoggingLlmClient.class})
	void clientsAreNotComponents(Class<?> type) {
		assertThat(AnnotatedElementUtils.hasAnnotation(type, Component.class)).isFalse();
	}

	@Test
	@DisplayName("AC-EX-H1 ConditionExtractionService 클래스·메서드에 @Transactional 이 없다(Spring·Jakarta 모두)")
	void serviceIsNotTransactional() {
		assertThat(hasTransactional(ConditionExtractionService.class.getAnnotations())).isFalse();
		for (Method method : ConditionExtractionService.class.getDeclaredMethods()) {
			assertThat(hasTransactional(method.getAnnotations())).as(method.getName()).isFalse();
		}
	}

	@Test
	@DisplayName("AC-RE-H1 ReasonGenerationService: @Service·@Profile(\"!fake\")·ReasonGeneration 구현")
	void reasonServiceIsNonFakeImplementation() {
		assertThat(ReasonGenerationService.class.isAnnotationPresent(Service.class)).isTrue();
		assertThat(ReasonGenerationService.class.getAnnotation(Profile.class).value()).containsExactly("!fake");
		assertThat(ReasonGeneration.class).isAssignableFrom(ReasonGenerationService.class);
	}

	@Test
	@DisplayName("AC-RE-H1 ReasonGenerationService 클래스·메서드에 @Transactional 이 없다(Spring·Jakarta 모두)")
	void reasonServiceIsNotTransactional() {
		assertThat(hasTransactional(ReasonGenerationService.class.getAnnotations())).isFalse();
		for (Method method : ReasonGenerationService.class.getDeclaredMethods()) {
			assertThat(hasTransactional(method.getAnnotations())).as(method.getName()).isFalse();
		}
	}

	@ParameterizedTest(name = "AC-RE-H1 {0} 는 @Component 계열 빈이 아니다(정적 도우미)")
	@ValueSource(classes = {ReasonPrompts.class, ReasonResponseParser.class})
	void reasonHelpersAreNotComponents(Class<?> type) {
		assertThat(AnnotatedElementUtils.hasAnnotation(type, Component.class)).isFalse();
	}

	@Test
	@DisplayName("AC-ST-H1 StoryGenerationService: @Service·@Profile(\"!fake\")·StoryGeneration 구현, 클래스·메서드에 @Transactional 없음")
	void storyServiceIsNonFakeImplementation() {
		assertThat(StoryGenerationService.class.isAnnotationPresent(Service.class)).isTrue();
		assertThat(StoryGenerationService.class.getAnnotation(Profile.class).value()).containsExactly("!fake");
		assertThat(StoryGeneration.class).isAssignableFrom(StoryGenerationService.class);
		assertThat(hasTransactional(StoryGenerationService.class.getAnnotations())).isFalse();
		for (Method method : StoryGenerationService.class.getDeclaredMethods()) {
			assertThat(hasTransactional(method.getAnnotations())).as(method.getName()).isFalse();
		}
	}

	@ParameterizedTest(name = "AC-ST-H1 {0} 는 @Component 계열 빈이 아니다(정적 도우미)")
	@ValueSource(classes = {StoryPrompts.class, StoryResponseParser.class})
	void storyHelpersAreNotComponents(Class<?> type) {
		assertThat(AnnotatedElementUtils.hasAnnotation(type, Component.class)).isFalse();
	}

	@Test
	@DisplayName("AC-ST-H1 TravelStoryCreateService 클래스·메서드에 @Transactional 이 없다(LLM 호출을 트랜잭션 밖에 둔다)")
	void createServiceIsNotTransactional() {
		assertThat(hasTransactional(TravelStoryCreateService.class.getAnnotations())).isFalse();
		for (Method method : TravelStoryCreateService.class.getDeclaredMethods()) {
			assertThat(hasTransactional(method.getAnnotations())).as(method.getName()).isFalse();
		}
	}

	private static boolean hasTransactional(java.lang.annotation.Annotation[] annotations) {
		return Stream.of(annotations).anyMatch(a -> a.annotationType().getSimpleName().equals("Transactional"));
	}

	// ---- H2

	@Test
	@DisplayName("AC-EX-H2·AC-RE-H2·AC-ST-H2 pipeline/llm 소스는 정확히 17개이고 하위 디렉터리가 없다")
	void exactlySixteenSourcesWithoutSubpackages() throws IOException {
		assertThat(llmSources()).extracting(LlmStructureTest::fileName).containsExactlyElementsOf(EXPECTED_FILES);
		try (Stream<Path> entries = Files.list(LLM_SOURCE)) {
			assertThat(entries.filter(Files::isDirectory)).isEmpty();
		}
	}

	@ParameterizedTest(name = "AC-EX-H2 pipeline/llm 에 \"{0}\" import 가 없다")
	@ValueSource(strings = {"pipeline.fake", "pipeline.orchestration", "pipeline.engine", "pipeline.search",
			"npjourney.session.", "npjourney.journey.", "npjourney.user.", "npjourney.place.", "npjourney.theme."})
	void forbiddenImports(String forbidden) throws IOException {
		for (Path file : llmSources()) {
			assertThat(importsContaining(file, forbidden)).as("%s", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-EX-H2 .repository. import 는 EventLogRepository, .entity. import 는 EventLog 하나뿐이다")
	void onlyEventLogPersistenceImports() throws IOException {
		for (Path file : llmSources()) {
			assertThat(importsContaining(file, ".repository.")).as("%s", fileName(file))
					.allMatch(line -> line.equals("import com.npjourney.record.repository.EventLogRepository;"));
			assertThat(importsContaining(file, ".entity.")).as("%s", fileName(file))
					.allMatch(line -> line.equals("import com.npjourney.record.entity.EventLog;"));
		}
	}

	@Test
	@DisplayName("AC-ST-H2 pipeline/llm 의 npjourney.record. import 는 EventLogRepository·EventLog·StoryGeneration·VisitLogDto·VisitLogItemDto 뿐이다")
	void onlyAllowedRecordImports() throws IOException {
		for (Path file : llmSources()) {
			assertThat(importsContaining(file, "npjourney.record.")).as("%s", fileName(file))
					.allMatch(ALLOWED_RECORD_IMPORTS::contains);
		}
	}

	@Test
	@DisplayName("AC-ST-H2 record/** 소스에 pipeline.llm import 가 없다(인터페이스는 record 소유, 구현은 llm — 의존성 역전)")
	void recordDoesNotImportLlm() throws IOException {
		List<Path> recordSources;
		try (Stream<Path> files = Files.walk(RECORD_SOURCE)) {
			recordSources = files.filter(path -> path.toString().endsWith(".java")).toList();
		}
		assertThat(recordSources).isNotEmpty();
		for (Path file : recordSources) {
			assertThat(importsContaining(file, "pipeline.llm")).as("%s", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-EX-H2 org.springframework.ai import 는 SpringAiLlmClient·LlmConfig 에만 있다")
	void springAiOnlyInAdapters() throws IOException {
		List<String> holders = llmSources().stream().filter(file -> {
			try {
				return !importsContaining(file, "org.springframework.ai").isEmpty();
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}).map(LlmStructureTest::fileName).toList();

		assertThat(SPRING_AI_ADAPTER_FILES).containsAll(holders);
	}

	// ---- H3

	@Test
	@DisplayName("AC-EX-H3 pipeline/llm 어디에도 AC-M5 정규식(ConditionExtraction 을 필드·인자로 받음) 매치가 없다")
	void noConditionExtractionDependencyText() throws IOException {
		for (Path file : llmSources()) {
			assertThat(CONDITION_EXTRACTION_AS_DEPENDENCY.matcher(Files.readString(file)).find())
					.as("%s", fileName(file)).isFalse();
		}
	}
}
