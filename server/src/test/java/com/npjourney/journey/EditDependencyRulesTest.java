package com.npjourney.journey;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.config.AsyncConfig;
import com.npjourney.journey.controller.JourneyController;
import com.npjourney.journey.controller.JourneyEditController;
import com.npjourney.journey.controller.JourneyManageController;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.edit.JourneyEditOrchestrator;
import com.npjourney.journey.event.JourneyCreatedEventListener;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.orchestration.JourneyOrchestrator;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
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
 * edit 슬라이스의 의존 경계·구조(AC-ED-D1~D9). ArchUnit 없이 소스 텍스트의 import 줄과 리플렉션으로 확인한다.
 * Gradle 테스트 작업 디렉터리는 server/ 이다. D10(컨텍스트 빈 수)은 통합 테스트가 맡는다.
 */
@DisplayName("edit 의존 경계 (소스 텍스트 스캔 + 리플렉션)")
class EditDependencyRulesTest {

	private static final Path MAIN_JAVA = Path.of("src/main/java");
	private static final Path MAIN = MAIN_JAVA.resolve("com/npjourney");
	private static final Path JOURNEY = MAIN.resolve("journey");
	private static final Path PIPELINE = MAIN.resolve("pipeline");
	private static final List<String> NEW_DTO_FILES = List.of("JourneyEditRequestDto.java",
			"JourneyEditOperationDto.java", "JourneyItemAddRequestDto.java", "JourneyItemReplaceRequestDto.java",
			"JourneyItemReorderRequestDto.java", "JourneyEditPreviewResponseDto.java",
			"ReplacementCandidateResponseDto.java", "JourneyLiveResponseDto.java", "JourneyWeatherDto.java",
			"JourneyEditBase.java", "EditCommit.java", "EditCommitItem.java");
	private static final Set<String> ENTITY_IMPORTING_DTOS = Set.of("JourneyResponseDto.java",
			"JourneyItemResponseDto.java");
	private static final Set<String> ALLOWED_EDIT_PIPELINE_IMPORTS_EXACT = Set.of(
			"import com.npjourney.pipeline.port.PlaceResolver;",
			"import com.npjourney.pipeline.port.CandidateSearch;",
			"import com.npjourney.pipeline.port.TravelTimeService;",
			"import com.npjourney.pipeline.port.WeatherClient;",
			"import com.npjourney.pipeline.engine.JourneyEngine;",
			"import com.npjourney.pipeline.engine.StayTimePolicy;");
	private static final String ALLOWED_EDIT_PIPELINE_DTO_PREFIX = "import com.npjourney.pipeline.dto.";
	private static final String ALLOWED_EDIT_ENTITY_IMPORT = "import com.npjourney.session.entity.SessionCondition;";
	private static final Set<String> EVENT_FILES = Set.of("JourneyCreatedEventListener.java",
			"ReasonGenerationRunner.java");
	private static final Set<String> ALLOWED_EVENT_PIPELINE_IMPORTS = Set.of(
			"import com.npjourney.pipeline.port.ReasonGeneration;",
			"import com.npjourney.pipeline.dto.TimelineDto;",
			"import com.npjourney.pipeline.dto.TimelineSlotDto;",
			"import com.npjourney.pipeline.dto.ReasonResultDto;");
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

	private static List<String> fieldTypeNames(Class<?> type) {
		return Arrays.stream(type.getDeclaredFields()).filter(field -> !field.isSynthetic()
				&& !java.lang.reflect.Modifier.isStatic(field.getModifiers())).map(Field::getType)
				.map(Class::getSimpleName).toList();
	}

	// ---- D1 ----

	@ParameterizedTest(name = "AC-ED-D1: journey/{0} 소스에 com.npjourney.pipeline import 가 없다(새 파일 포함)")
	@ValueSource(strings = {"service", "entity", "dto"})
	void journeyLayersDoNotImportPipeline(String layer) throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve(layer));

		assertThat(files).isNotEmpty();
		for (Path file : files) {
			assertThat(importsContaining(file, "com.npjourney.pipeline")).as("%s", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-ED-D1 새 파일 JourneyEditService·JourneyEditedEvent 가 journey/service 에 있다")
	void newServiceFilesExist() {
		assertThat(JOURNEY.resolve("service/JourneyEditService.java")).exists();
		assertThat(JOURNEY.resolve("service/JourneyEditedEvent.java")).exists();
	}

	// ---- D2 ----

	@Test
	@DisplayName("AC-ED-D2 journey/dto 의 새 파일은 모두 record 다")
	void newDtosAreRecords() throws IOException {
		for (String name : NEW_DTO_FILES) {
			Path file = JOURNEY.resolve("dto").resolve(name);

			assertThat(file).as(name).exists();
			assertThat(Files.readString(file)).as(name).containsPattern("public\\s+record\\s+");
		}
	}

	@Test
	@DisplayName("AC-ED-D2 journey/dto 에서 journey.entity·common.embeddable 을 import 하는 파일은 여전히 JourneyResponseDto·JourneyItemResponseDto 둘뿐이다")
	void onlyTwoDtosImportEntityTypes() throws IOException {
		List<String> importing = javaFilesIn(JOURNEY.resolve("dto")).stream().filter(file -> {
			try {
				return !importsContaining(file, ".entity.").isEmpty()
						|| !importsContaining(file, "common.embeddable").isEmpty();
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}).map(EditDependencyRulesTest::fileName).toList();

		assertThat(importing).containsExactlyInAnyOrderElementsOf(ENTITY_IMPORTING_DTOS);
		assertThat(JourneyResponseDto.class.getRecordComponents()).hasSize(17);
	}

	// ---- D3 ----

	@ParameterizedTest(name = "AC-ED-D3: journey/controller 소스에 \"{0}\" import 가 없다(JourneyEditController 포함)")
	@ValueSource(strings = {".repository.", ".entity.", "jakarta.persistence", "org.springframework.data"})
	void controllersDoNotImportPersistenceTypes(String forbidden) throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve("controller"));

		assertThat(files).extracting(EditDependencyRulesTest::fileName).contains("JourneyEditController.java");
		for (Path file : files) {
			assertThat(importsContaining(file, forbidden)).as("%s", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-ED-D3 JourneyEditController 는 com.npjourney.pipeline 을 import 하지 않고 필드가 오케스트레이터·서비스 둘뿐이다")
	void editControllerStaysThin() throws IOException {
		Path file = JOURNEY.resolve("controller/JourneyEditController.java");

		assertThat(importsContaining(file, "com.npjourney.pipeline")).isEmpty();
		assertThat(fieldTypeNames(JourneyEditController.class))
				.containsExactlyInAnyOrder(JourneyEditOrchestrator.class.getSimpleName(),
						JourneyEditService.class.getSimpleName());
	}

	@Test
	@DisplayName("AC-ED-D3 기존 컨트롤러의 필드는 그대로다(JourneyManageController: JourneyService 하나, JourneyController: JourneyOrchestrator 하나)")
	void existingControllersAreUnchanged() {
		assertThat(fieldTypeNames(JourneyManageController.class)).containsExactly(JourneyService.class.getSimpleName());
		assertThat(fieldTypeNames(JourneyController.class)).containsExactly(JourneyOrchestrator.class.getSimpleName());
	}

	// ---- D4 ----

	@Test
	@DisplayName("AC-ED-D4 journey/edit 소스에는 .repository.·.entity.(session.entity.SessionCondition 한 줄 제외)·jakarta.persistence·org.springframework.data·org.springframework.transaction import 가 없다")
	void editPackageHasNoPersistenceImports() throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve("edit"));

		assertThat(files).isNotEmpty();
		for (Path file : files) {
			for (String fragment : PERSISTENCE_FRAGMENTS) {
				List<String> imports = importsContaining(file, fragment).stream()
						.filter(line -> !line.equals(ALLOWED_EDIT_ENTITY_IMPORT)).toList();
				assertThat(imports).as("%s %s", fileName(file), fragment).isEmpty();
			}
			assertThat(importsContaining(file, "org.springframework.transaction")).as(fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-ED-D4 journey/edit 의 pipeline import 는 port.{PlaceResolver,CandidateSearch,TravelTimeService,WeatherClient}·dto.*·engine.{JourneyEngine,StayTimePolicy} 뿐이다")
	void editPackageImportsOnlyAllowedPipelineTypes() throws IOException {
		for (Path file : javaFilesIn(JOURNEY.resolve("edit"))) {
			for (String line : importsContaining(file, "com.npjourney.pipeline")) {
				boolean allowed = ALLOWED_EDIT_PIPELINE_IMPORTS_EXACT.contains(line)
						|| line.startsWith(ALLOWED_EDIT_PIPELINE_DTO_PREFIX);
				assertThat(allowed).as("%s: %s", fileName(file), line).isTrue();
			}
		}
	}

	@Test
	@DisplayName("AC-ED-D4 journey/edit 에는 @Transactional 이 없다(클래스·메서드 모두)")
	void editPackageHasNoTransactionalAnnotations() throws IOException {
		for (Path file : javaFilesIn(JOURNEY.resolve("edit"))) {
			assertThat(Files.readString(file)).as(fileName(file)).doesNotContain("@Transactional");
		}
		assertThat(JourneyEditOrchestrator.class.getAnnotation(Transactional.class)).isNull();
		for (Method method : JourneyEditOrchestrator.class.getDeclaredMethods()) {
			assertThat(method.getAnnotation(Transactional.class)).as(method.getName()).isNull();
		}
	}

	// ---- D5 ----

	@Test
	@DisplayName("AC-ED-D5 JourneyService 에 updateReasons·failReasons·save 오버로드가 없고 applyEditedReasons 는 쓰기, failEditedReasons 는 REQUIRES_NEW 다")
	void journeyServiceMethodShape() {
		for (String name : List.of("updateReasons", "failReasons", "save")) {
			long count = Arrays.stream(JourneyService.class.getDeclaredMethods())
					.filter(method -> method.getName().equals(name)).count();
			assertThat(count).as("%s 오버로드", name).isEqualTo(1);
		}
		Method apply = Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("applyEditedReasons")).findFirst().orElseThrow();
		Method fail = Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("failEditedReasons")).findFirst().orElseThrow();
		assertThat(apply.getAnnotation(Transactional.class).readOnly()).isFalse();
		assertThat(fail.getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.REQUIRES_NEW);
	}

	// ---- D6 ----

	@Test
	@DisplayName("AC-ED-D6 @TransactionalEventListener 는 소스 전체에서 여전히 JourneyCreatedEventListener.java 한 파일뿐이고 onJourneyEdited 도 AFTER_COMMIT·fallbackExecution=false 다")
	void transactionalEventListenerStaysInOneFile() throws IOException {
		List<Path> files = filesWithAnnotationLine("@TransactionalEventListener");

		assertThat(files).extracting(EditDependencyRulesTest::fileName).containsExactly("JourneyCreatedEventListener.java");
		Method edited = Arrays.stream(JourneyCreatedEventListener.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("onJourneyEdited")).findFirst().orElseThrow();
		TransactionalEventListener annotation = edited.getAnnotation(TransactionalEventListener.class);
		assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
		assertThat(annotation.fallbackExecution()).isFalse();
	}

	// ---- D7 ----

	@Test
	@DisplayName("AC-ED-D7 @Async 는 소스 전체에서 여전히 ReasonGenerationRunner.java 한 파일뿐이고 run·runEdited 모두 값이 stepEExecutor 다(이름 없는 @Async 0개)")
	void asyncStaysInOneFileWithExecutorName() throws IOException {
		List<Path> files = filesWithAnnotationLine("@Async");

		assertThat(files).extracting(EditDependencyRulesTest::fileName).containsExactly("ReasonGenerationRunner.java");
		for (Path file : files) {
			List<String> annotationLines = Files.readAllLines(file).stream().map(String::strip)
					.filter(line -> line.startsWith("@Async")).toList();
			assertThat(annotationLines).isNotEmpty().allMatch(line -> line.startsWith("@Async("));
		}
		for (String name : List.of("run", "runEdited")) {
			Method method = Arrays.stream(ReasonGenerationRunner.class.getDeclaredMethods())
					.filter(candidate -> candidate.getName().equals(name)).findFirst().orElseThrow();
			Async async = method.getAnnotation(Async.class);
			assertThat(async).as(name).isNotNull();
			assertThat(async.value()).as(name).isEqualTo(AsyncConfig.STEP_E_EXECUTOR).isEqualTo("stepEExecutor");
		}
	}

	// ---- D8 ----

	@Test
	@DisplayName("AC-ED-D8 journey/event 소스는 여전히 정확히 2개이고 pipeline import 는 기존 허용 4종뿐이다")
	void eventPackageStaysAtTwoSources() throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve("event"));

		assertThat(files).extracting(EditDependencyRulesTest::fileName)
				.containsExactlyInAnyOrderElementsOf(EVENT_FILES);
		for (Path file : files) {
			assertThat(importsContaining(file, "com.npjourney.pipeline")).as("%s", fileName(file))
					.isSubsetOf(ALLOWED_EVENT_PIPELINE_IMPORTS);
		}
	}

	@Test
	@DisplayName("AC-ED-D8 JourneyEditedEvent 의 구성요소는 UUID, String, String, long, JourneyResponseDto, Set 뿐이다(엔티티·pipeline 타입 없음)")
	void editedEventComponents() {
		List<Class<?>> types = Arrays.stream(JourneyEditedEvent.class.getRecordComponents())
				.map(RecordComponent::getType).collect(java.util.stream.Collectors.toList());

		assertThat(types).containsExactly(UUID.class, String.class, String.class, long.class,
				JourneyResponseDto.class, Set.class);
	}

	// ---- D9 ----

	@Test
	@DisplayName("AC-ED-D9 pipeline/orchestration 소스 7개·pipeline/dto 11개·pipeline/port 8개·pipeline/engine 16개 그대로다")
	void pipelineSourceCountsAreUnchanged() throws IOException {
		assertThat(javaFilesIn(PIPELINE.resolve("orchestration"))).hasSize(7);
		assertThat(javaFilesIn(PIPELINE.resolve("dto"))).hasSize(11);
		assertThat(javaFilesIn(PIPELINE.resolve("port"))).hasSize(8);
		assertThat(javaFilesIn(PIPELINE.resolve("engine"))).hasSize(16);
	}
}
