package com.npjourney.journey;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.config.AsyncConfig;
import com.npjourney.journey.controller.JourneyController;
import com.npjourney.journey.controller.JourneyManageController;
import com.npjourney.journey.dto.JourneyMemoUpdateRequestDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyStatusUpdateRequestDto;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.event.JourneyCreatedEventListener;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * journey-read 의존 경계·구조(AC-JR-D1~D8). ArchUnit 없이 소스 텍스트의 import 줄과 리플렉션으로 확인한다.
 * Gradle 테스트 작업 디렉터리는 server/ 이다. D10(컨텍스트 빈 수)은 통합 테스트가 맡는다.
 */
@DisplayName("journey-read 의존 경계 (소스 텍스트 스캔 + 리플렉션)")
class JourneyReadDependencyRulesTest {

	private static final Path MAIN_JAVA = Path.of("src/main/java");
	private static final Path MAIN = MAIN_JAVA.resolve("com/npjourney");
	private static final Path JOURNEY = MAIN.resolve("journey");
	private static final Set<String> EVENT_FILES = Set.of("JourneyCreatedEventListener.java",
			"ReasonGenerationRunner.java");
	private static final Set<String> ALLOWED_EVENT_PIPELINE_IMPORTS = Set.of(
			"import com.npjourney.pipeline.port.ReasonGeneration;",
			"import com.npjourney.pipeline.dto.TimelineDto;",
			"import com.npjourney.pipeline.dto.TimelineSlotDto;",
			"import com.npjourney.pipeline.dto.ReasonResultDto;");
	private static final String ORCHESTRATOR_IMPORT = "import com.npjourney.pipeline.orchestration.JourneyOrchestrator;";
	private static final List<String> PERSISTENCE_FRAGMENTS = List.of(".repository.", ".entity.",
			"jakarta.persistence", "org.springframework.data");

	private static List<Path> javaFilesIn(Path directory) throws IOException {
		try (Stream<Path> files = Files.walk(directory)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	private static List<String> importsContaining(Path file, String fragment) throws IOException {
		return Files.readAllLines(file).stream().map(String::strip)
				.filter(line -> line.startsWith("import ") && line.contains(fragment)).toList();
	}

	private static String fileName(Path file) {
		return file.getFileName().toString();
	}

	private static Method methodNamed(Class<?> type, String name) {
		return Arrays.stream(type.getDeclaredMethods()).filter(method -> method.getName().equals(name)).findFirst()
				.orElseThrow();
	}

	private static List<Path> filesWithAnnotationLine(String annotation) throws IOException {
		return javaFilesIn(MAIN_JAVA).stream().filter(file -> {
			try {
				return Files.readAllLines(file).stream().map(String::strip).anyMatch(line -> line.startsWith(annotation));
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}).toList();
	}

	// ---- D1 ----

	@ParameterizedTest(name = "AC-JR-D1: journey/{0} 소스에 com.npjourney.pipeline import 가 없다")
	@ValueSource(strings = {"service", "entity", "dto"})
	void journeyLayersDoNotImportPipeline(String layer) throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve(layer));

		assertThat(files).isNotEmpty();
		for (Path file : files) {
			assertThat(importsContaining(file, "com.npjourney.pipeline")).as("%s", fileName(file)).isEmpty();
		}
	}

	// ---- D2 ----

	@Test
	@DisplayName("AC-JR-D2 journey/event 소스는 정확히 2개(JourneyCreatedEventListener, ReasonGenerationRunner)다")
	void eventPackageHasExactlyTwoSources() throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve("event"));

		assertThat(files).extracting(JourneyReadDependencyRulesTest::fileName)
				.containsExactlyInAnyOrderElementsOf(EVENT_FILES);
	}

	@Test
	@DisplayName("AC-JR-D2 journey/event 의 pipeline import 는 ReasonGeneration·TimelineDto·TimelineSlotDto·ReasonResultDto 뿐이다")
	void eventPackageImportsOnlyAllowedPipelineTypes() throws IOException {
		for (Path file : javaFilesIn(JOURNEY.resolve("event"))) {
			assertThat(importsContaining(file, "com.npjourney.pipeline")).as("%s", fileName(file))
					.isSubsetOf(ALLOWED_EVENT_PIPELINE_IMPORTS);
		}
	}

	@ParameterizedTest(name = "AC-JR-D2: journey/event 소스에 \"{0}\" import 가 없다")
	@ValueSource(strings = {".repository.", ".entity.", "jakarta.persistence", "org.springframework.data"})
	void eventPackageDoesNotImportPersistenceTypes(String forbidden) throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve("event"));

		assertThat(files).isNotEmpty();
		for (Path file : files) {
			assertThat(importsContaining(file, forbidden)).as("%s", fileName(file)).isEmpty();
		}
	}

	// ---- D3 ----

	@ParameterizedTest(name = "AC-JR-D3: journey/controller 소스에 \"{0}\" import 가 없다")
	@ValueSource(strings = {".repository.", ".entity.", "jakarta.persistence", "org.springframework.data"})
	void controllersDoNotImportPersistenceTypes(String forbidden) throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve("controller"));

		assertThat(files).isNotEmpty();
		for (Path file : files) {
			assertThat(importsContaining(file, forbidden)).as("%s", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-JR-D3 JourneyManageController 는 com.npjourney.pipeline import 가 없고 JourneyController 는 JourneyOrchestrator 만 import 한다")
	void controllerPipelineImports() throws IOException {
		Path controllers = JOURNEY.resolve("controller");

		assertThat(importsContaining(controllers.resolve("JourneyManageController.java"), "com.npjourney.pipeline"))
				.isEmpty();
		assertThat(importsContaining(controllers.resolve("JourneyController.java"), "com.npjourney.pipeline"))
				.containsOnly(ORCHESTRATOR_IMPORT);
	}

	@Test
	@DisplayName("AC-JR-D3 JourneyController(JRN-01)의 주입 필드는 기존대로 JourneyOrchestrator 하나다(수정 없음)")
	void journeyControllerIsUnchanged() {
		List<Field> instanceFields = Arrays.stream(JourneyController.class.getDeclaredFields())
				.filter(field -> !Modifier.isStatic(field.getModifiers())).toList();

		assertThat(instanceFields).hasSize(1);
	}

	// ---- D4 ----

	@Test
	@DisplayName("AC-JR-D4 JourneyManageController 의 인스턴스 필드는 JourneyService 하나뿐이다")
	void manageControllerHasOnlyServiceField() {
		List<Field> instanceFields = Arrays.stream(JourneyManageController.class.getDeclaredFields())
				.filter(field -> !Modifier.isStatic(field.getModifiers())).toList();

		assertThat(instanceFields).hasSize(1);
		assertThat(instanceFields.get(0).getType()).isEqualTo(JourneyService.class);
	}

	@Test
	@DisplayName("AC-JR-D4 JourneyManageController 의 메서드 시그니처에 엔티티가 없다")
	void manageControllerSignaturesHaveNoEntity() {
		for (Method method : JourneyManageController.class.getDeclaredMethods()) {
			assertThat(method.toGenericString()).as(method.getName()).doesNotContain(".entity.");
		}
	}

	@ParameterizedTest(name = "AC-JR-D4: JourneyManageController 소스에 \"{0}\" 식별자가 없다")
	@ValueSource(strings = {"updateReasons", "failReasons"})
	void manageControllerDoesNotExposeSystemCalls(String identifier) throws IOException {
		String source = Files.readString(JOURNEY.resolve("controller/JourneyManageController.java"));

		assertThat(source).doesNotContain(identifier);
	}

	// ---- D5 ----

	@Test
	@DisplayName("AC-JR-D5 JourneyService 클래스는 @Transactional(readOnly=true) 이다")
	void serviceClassIsReadOnly() {
		Transactional onClass = JourneyService.class.getAnnotation(Transactional.class);

		assertThat(onClass).isNotNull();
		assertThat(onClass.readOnly()).isTrue();
	}

	@ParameterizedTest(name = "AC-JR-D5: JourneyService.{0} 에 쓰기 @Transactional(readOnly=false)")
	@ValueSource(strings = {"save", "changeStatus", "updateMemo", "updateReasons"})
	void mutatingMethodsAreWriteTransactions(String name) {
		Transactional transactional = methodNamed(JourneyService.class, name).getAnnotation(Transactional.class);

		assertThat(transactional).isNotNull();
		assertThat(transactional.readOnly()).isFalse();
		assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRED);
	}

	@Test
	@DisplayName("AC-JR-D5 failReasons 는 propagation=REQUIRES_NEW 쓰기 트랜잭션이다")
	void failReasonsRequiresNew() {
		Transactional transactional = methodNamed(JourneyService.class, "failReasons")
				.getAnnotation(Transactional.class);

		assertThat(transactional).isNotNull();
		assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
		assertThat(transactional.readOnly()).isFalse();
	}

	@ParameterizedTest(name = "AC-JR-D5: JourneyService.{0} 에는 메서드 수준 쓰기 @Transactional 이 없다")
	@ValueSource(strings = {"get", "listByUser"})
	void readMethodsHaveNoWriteTransaction(String name) {
		Transactional transactional = methodNamed(JourneyService.class, name).getAnnotation(Transactional.class);

		assertThat(transactional == null || transactional.readOnly()).isTrue();
	}

	@Test
	@DisplayName("AC-JR-D5 JourneyService 에 save 오버로드가 없다(save 이름 메서드가 정확히 1개)")
	void saveIsNotOverloaded() {
		assertThat(Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("save")).toList()).hasSize(1);
	}

	// ---- D6 ----

	@Test
	@DisplayName("AC-JR-D6 JourneyCreatedEvent 의 구성요소는 (UUID journeyId, String userId, String sessionId, JourneyResponseDto snapshot) 뿐이다")
	void eventComponentsAreSimple() {
		RecordComponent[] components = JourneyCreatedEvent.class.getRecordComponents();

		assertThat(Arrays.stream(components).map(RecordComponent::getName)).containsExactly("journeyId", "userId",
				"sessionId", "snapshot");
		assertThat(Arrays.stream(components).map(RecordComponent::getType)).containsExactly(UUID.class, String.class,
				String.class, JourneyResponseDto.class);
	}

	// ---- D7 ----

	@ParameterizedTest(name = "AC-JR-D7: {0} 는 record 이고 journey.entity·common.embeddable 을 import 하지 않는다")
	@ValueSource(strings = {"JourneySummaryResponseDto", "JourneyStatusUpdateRequestDto",
			"JourneyMemoUpdateRequestDto"})
	void newDtosAreRecordsWithoutEntityImports(String simpleName) throws IOException {
		Class<?> type = switch (simpleName) {
			case "JourneySummaryResponseDto" -> JourneySummaryResponseDto.class;
			case "JourneyStatusUpdateRequestDto" -> JourneyStatusUpdateRequestDto.class;
			default -> JourneyMemoUpdateRequestDto.class;
		};
		Path source = JOURNEY.resolve("dto/" + simpleName + ".java");

		assertThat(type.isRecord()).isTrue();
		assertThat(importsContaining(source, "journey.entity")).isEmpty();
		assertThat(importsContaining(source, "common.embeddable")).isEmpty();
	}

	@Test
	@DisplayName("AC-JR-D7 journey/dto 중 journey.entity·common.embeddable 을 import 하는 파일은 JourneyResponseDto, JourneyItemResponseDto 둘뿐이다")
	void onlyResponseDtosImportEntities() throws IOException {
		List<String> importing = javaFilesIn(JOURNEY.resolve("dto")).stream().filter(file -> {
			try {
				return !importsContaining(file, "journey.entity").isEmpty()
						|| !importsContaining(file, "common.embeddable").isEmpty();
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}).map(JourneyReadDependencyRulesTest::fileName).toList();

		assertThat(importing).containsExactlyInAnyOrder("JourneyResponseDto.java", "JourneyItemResponseDto.java");
	}

	// ---- D8 ----

	@Test
	@DisplayName("AC-JR-D8 @TransactionalEventListener 는 소스 전체에서 JourneyCreatedEventListener 하나뿐이다")
	void transactionalEventListenerIsUsedOnce() throws IOException {
		List<String> files = filesWithAnnotationLine("@TransactionalEventListener").stream()
				.map(JourneyReadDependencyRulesTest::fileName).toList();

		assertThat(files).containsExactly("JourneyCreatedEventListener.java");
	}

	@Test
	@DisplayName("AC-JR-D8 onJourneyCreated 는 @TransactionalEventListener(phase=AFTER_COMMIT, fallbackExecution=false)다")
	void listenerRunsAfterCommitOnly() throws NoSuchMethodException {
		Method method = JourneyCreatedEventListener.class.getMethod("onJourneyCreated", JourneyCreatedEvent.class);
		TransactionalEventListener annotation = method.getAnnotation(TransactionalEventListener.class);

		assertThat(annotation).isNotNull();
		assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
		assertThat(annotation.fallbackExecution()).isFalse();
	}

	@Test
	@DisplayName("AC-JR-D8 @Async 는 소스 전체에서 ReasonGenerationRunner 하나뿐이고 값은 stepEExecutor 다(이름 없는 @Async 금지)")
	void asyncIsUsedOnceWithNamedExecutor() throws IOException, NoSuchMethodException {
		List<String> files = filesWithAnnotationLine("@Async").stream()
				.map(JourneyReadDependencyRulesTest::fileName).toList();
		Method run = ReasonGenerationRunner.class.getMethod("run", JourneyCreatedEvent.class);
		Async async = run.getAnnotation(Async.class);

		assertThat(files).containsExactly("ReasonGenerationRunner.java");
		assertThat(async).isNotNull();
		assertThat(async.value()).isEqualTo("stepEExecutor").isEqualTo(AsyncConfig.STEP_E_EXECUTOR);
	}
}
