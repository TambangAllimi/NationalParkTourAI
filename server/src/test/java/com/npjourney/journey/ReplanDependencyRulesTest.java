package com.npjourney.journey;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.config.AsyncConfig;
import com.npjourney.journey.controller.JourneyEditController;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.edit.JourneyEditOrchestrator;
import com.npjourney.journey.event.JourneyCreatedEventListener;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.replan.ReplanOrchestrator;
import com.npjourney.journey.replan.ReplanPlanner;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.pipeline.orchestration.PlanInputAssembler;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * replan 슬라이스의 의존 경계·구조(AC-RP-D1~D8). ArchUnit 없이 소스 텍스트의 import 줄과 리플렉션으로 확인한다.
 * Gradle 테스트 작업 디렉터리는 server/ 이다. D8 의 컨텍스트 빈 개수는 2차 통합 테스트가 맡는다(여기서는 어노테이션만).
 */
@DisplayName("replan 의존 경계 (소스 텍스트 스캔 + 리플렉션)")
class ReplanDependencyRulesTest {

	private static final Path MAIN_JAVA = Path.of("src/main/java");
	private static final Path MAIN = MAIN_JAVA.resolve("com/npjourney");
	private static final Path JOURNEY = MAIN.resolve("journey");
	private static final Path PIPELINE = MAIN.resolve("pipeline");
	private static final Path REPLAN = JOURNEY.resolve("replan");
	private static final List<String> NEW_DTO_FILES = List.of("ReplanRequestDto.java", "ReplanConfirmRequestDto.java",
			"ReplanProposalResponseDto.java");
	private static final Set<String> ENTITY_IMPORTING_DTOS = Set.of("JourneyResponseDto.java",
			"JourneyItemResponseDto.java");
	private static final Set<String> ALLOWED_EDIT_PIPELINE_IMPORTS_EXACT = Set.of(
			"import com.npjourney.pipeline.port.PlaceResolver;",
			"import com.npjourney.pipeline.port.CandidateSearch;",
			"import com.npjourney.pipeline.port.TravelTimeService;",
			"import com.npjourney.pipeline.port.WeatherClient;",
			"import com.npjourney.pipeline.engine.JourneyEngine;",
			"import com.npjourney.pipeline.engine.StayTimePolicy;");
	private static final String ALLOWED_PIPELINE_DTO_PREFIX = "import com.npjourney.pipeline.dto.";
	private static final String ALLOWED_REPLAN_ENTITY_IMPORT = "import com.npjourney.session.entity.SessionCondition;";
	private static final String ALLOWED_EDIT_REPLAN_IMPORT = "import com.npjourney.journey.replan.ReplanOrchestrator;";
	private static final Set<String> EVENT_FILES = Set.of("JourneyCreatedEventListener.java",
			"ReasonGenerationRunner.java");
	private static final Set<String> ALLOWED_EVENT_PIPELINE_IMPORTS = Set.of(
			"import com.npjourney.pipeline.port.ReasonGeneration;",
			"import com.npjourney.pipeline.dto.TimelineDto;",
			"import com.npjourney.pipeline.dto.TimelineSlotDto;",
			"import com.npjourney.pipeline.dto.ReasonResultDto;");
	private static final List<String> PERSISTENCE_FRAGMENTS = List.of(".repository.", "jakarta.persistence",
			"org.springframework.data", "org.springframework.transaction");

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
				&& !Modifier.isStatic(field.getModifiers())).map(Field::getType).map(Class::getSimpleName).toList();
	}

	// ---- D1 ----

	@ParameterizedTest(name = "AC-RP-D1: journey/{0} 소스에 com.npjourney.pipeline import 가 없다(새 DTO·EditCommit 포함)")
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
	@DisplayName("AC-RP-D2 journey/dto 의 새 파일(ReplanRequestDto·ReplanConfirmRequestDto·ReplanProposalResponseDto)은 모두 record 다")
	void newDtosAreRecords() throws IOException {
		for (String name : NEW_DTO_FILES) {
			Path file = JOURNEY.resolve("dto").resolve(name);

			assertThat(file).as(name).exists();
			assertThat(Files.readString(file)).as(name).containsPattern("public\\s+record\\s+");
			assertThat(importsContaining(file, ".entity.")).as(name).isEmpty();
			assertThat(importsContaining(file, "common.embeddable")).as(name).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-RP-D2 journey/dto 에서 journey.entity·common.embeddable 을 import 하는 파일은 여전히 JourneyResponseDto·JourneyItemResponseDto 둘뿐이다")
	void onlyTwoDtosImportEntityTypes() throws IOException {
		List<String> importing = javaFilesIn(JOURNEY.resolve("dto")).stream().filter(file -> {
			try {
				return !importsContaining(file, ".entity.").isEmpty()
						|| !importsContaining(file, "common.embeddable").isEmpty();
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}).map(ReplanDependencyRulesTest::fileName).toList();

		assertThat(importing).containsExactlyInAnyOrderElementsOf(ENTITY_IMPORTING_DTOS);
		assertThat(JourneyResponseDto.class.getRecordComponents()).hasSize(17);
	}

	// ---- D3 ----

	@Test
	@DisplayName("AC-RP-D3 JourneyEditController 의 필드는 JourneyEditOrchestrator·JourneyEditService 둘 그대로이고 pipeline·persistence import 가 없다")
	void editControllerStaysThin() throws IOException {
		Path file = JOURNEY.resolve("controller/JourneyEditController.java");

		assertThat(fieldTypeNames(JourneyEditController.class)).containsExactlyInAnyOrder(
				JourneyEditOrchestrator.class.getSimpleName(), JourneyEditService.class.getSimpleName());
		assertThat(importsContaining(file, "com.npjourney.pipeline")).isEmpty();
		for (String fragment : List.of(".repository.", ".entity.", "jakarta.persistence", "org.springframework.data")) {
			assertThat(importsContaining(file, fragment)).as(fragment).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-RP-D3 JourneyEditController 에 재계획 메서드 proposeReplan·confirmReplan 이 있고 기존 메서드 7개가 그대로다")
	void editControllerHasReplanMethods() {
		List<String> methods = Arrays.stream(JourneyEditController.class.getDeclaredMethods())
				.filter(method -> Modifier.isPublic(method.getModifiers())).map(Method::getName).sorted().toList();

		assertThat(methods).containsExactly("apply", "candidates", "complete", "confirmReplan", "live", "preview",
				"proposeReplan", "uncomplete");
	}

	// ---- D4 ----

	@Test
	@DisplayName("AC-RP-D4 journey/replan 에는 .repository.·jakarta.persistence·org.springframework.data·org.springframework.transaction import 가 없고 .entity. 는 session.entity.SessionCondition 한 줄뿐이다")
	void replanPackageHasNoPersistenceImports() throws IOException {
		List<Path> files = javaFilesIn(REPLAN);

		assertThat(files).isNotEmpty();
		for (Path file : files) {
			for (String fragment : PERSISTENCE_FRAGMENTS) {
				assertThat(importsContaining(file, fragment)).as("%s %s", fileName(file), fragment).isEmpty();
			}
			List<String> entityImports = importsContaining(file, ".entity.").stream()
					.filter(line -> !line.equals(ALLOWED_REPLAN_ENTITY_IMPORT)).toList();
			assertThat(entityImports).as("%s .entity.", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-RP-D4 journey/replan 에는 @Transactional 이 없고(클래스·메서드) journey.edit 를 import 하지 않는다(순환 방지)")
	void replanPackageHasNoTransactionalAndDoesNotImportEdit() throws IOException {
		for (Path file : javaFilesIn(REPLAN)) {
			assertThat(Files.readString(file)).as(fileName(file)).doesNotContain("@Transactional");
			assertThat(importsContaining(file, "com.npjourney.journey.edit")).as(fileName(file)).isEmpty();
		}
		for (Class<?> type : List.of(ReplanOrchestrator.class, ReplanPlanner.class)) {
			assertThat(type.getAnnotation(Transactional.class)).as(type.getSimpleName()).isNull();
			for (Method method : type.getDeclaredMethods()) {
				assertThat(method.getAnnotation(Transactional.class)).as(method.getName()).isNull();
			}
		}
	}

	@Test
	@DisplayName("AC-RP-D4 ReplanIntentResolver 는 순수 Java 다: org.springframework·com.npjourney.pipeline.port import 가 없다")
	void intentResolverIsPure() throws IOException {
		Path file = REPLAN.resolve("ReplanIntentResolver.java");

		assertThat(file).exists();
		assertThat(importsContaining(file, "org.springframework")).isEmpty();
		assertThat(importsContaining(file, "com.npjourney.pipeline.port")).isEmpty();
		assertThat(Files.readString(file)).doesNotContain("@Component").doesNotContain("@Service");
	}

	@Test
	@DisplayName("서버 시계·날씨 포트를 계산에 쓰지 않는다: journey/replan 소스에 Clock·now(·WeatherClient 가 없고 주입 필드에도 없다")
	void replanDoesNotUseServerClockOrWeather() throws IOException {
		for (Path file : javaFilesIn(REPLAN)) {
			String text = Files.readString(file);
			assertThat(text).as(fileName(file)).doesNotContain("Clock").doesNotContain(".now(")
					.doesNotContain("WeatherClient");
		}
		for (Class<?> type : List.of(ReplanOrchestrator.class, ReplanPlanner.class)) {
			assertThat(fieldTypeNames(type)).as(type.getSimpleName()).doesNotContain("Clock", "WeatherClient");
		}
	}

	@Test
	@DisplayName("ReplanOrchestrator 의 협력 객체는 서비스·세션·프로필·ConditionExtraction·CurrentUserProvider·ReplanPlanner 이고 저장소·포트(후보·이동시간)를 직접 갖지 않는다")
	void orchestratorCollaborators() {
		assertThat(fieldTypeNames(ReplanOrchestrator.class)).containsExactlyInAnyOrder("JourneyEditService",
				"SessionConditionService", "UserProfileService", "ConditionExtraction", "CurrentUserProvider",
				"ReplanPlanner");
		assertThat(fieldTypeNames(ReplanPlanner.class)).containsExactlyInAnyOrder("CandidateSearch",
				"TravelTimeService", "JourneyEngine");
	}

	// ---- D5 ----

	@Test
	@DisplayName("AC-RP-D5 journey/edit 의 pipeline import 는 기존 허용 목록 그대로이고 새 import 는 journey.replan.ReplanOrchestrator 뿐이다")
	void editPackageImportsStayWithinAllowedList() throws IOException {
		for (Path file : javaFilesIn(JOURNEY.resolve("edit"))) {
			for (String line : importsContaining(file, "com.npjourney.pipeline")) {
				boolean allowed = ALLOWED_EDIT_PIPELINE_IMPORTS_EXACT.contains(line)
						|| line.startsWith(ALLOWED_PIPELINE_DTO_PREFIX);
				assertThat(allowed).as("%s: %s", fileName(file), line).isTrue();
			}
			assertThat(importsContaining(file, "com.npjourney.journey.replan")).as(fileName(file))
					.isSubsetOf(ALLOWED_EDIT_REPLAN_IMPORT);
			assertThat(Files.readString(file)).as(fileName(file)).doesNotContain("@Transactional");
		}
	}

	@Test
	@DisplayName("AC-RP-D5 JourneyEditOrchestrator 는 기존 7인자 생성자를 유지하고 @Autowired 8인자(+ReplanOrchestrator)가 하나뿐이며 @Transactional 이 없다")
	void editOrchestratorKeepsSevenArgConstructor() {
		List<Constructor<?>> constructors = Arrays.asList(JourneyEditOrchestrator.class.getConstructors());

		assertThat(constructors).extracting(Constructor::getParameterCount).containsExactlyInAnyOrder(7, 8);
		List<Constructor<?>> autowired = constructors.stream()
				.filter(constructor -> constructor.isAnnotationPresent(Autowired.class)).toList();
		assertThat(autowired).hasSize(1);
		assertThat(autowired.get(0).getParameterCount()).isEqualTo(8);
		assertThat(Arrays.asList(autowired.get(0).getParameterTypes())).contains(ReplanOrchestrator.class);
		assertThat(JourneyEditOrchestrator.class.getAnnotation(Transactional.class)).isNull();
		for (Method method : JourneyEditOrchestrator.class.getDeclaredMethods()) {
			assertThat(method.getAnnotation(Transactional.class)).as(method.getName()).isNull();
		}
	}

	// ---- D6 ----

	@Test
	@DisplayName("AC-RP-D6 @TransactionalEventListener 는 소스 전체에서 여전히 JourneyCreatedEventListener.java 한 파일뿐이고 onJourneyEdited 는 AFTER_COMMIT 이다")
	void transactionalEventListenerStaysInOneFile() throws IOException {
		List<Path> files = filesWithAnnotationLine("@TransactionalEventListener");

		assertThat(files).extracting(ReplanDependencyRulesTest::fileName)
				.containsExactly("JourneyCreatedEventListener.java");
		Method edited = Arrays.stream(JourneyCreatedEventListener.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("onJourneyEdited")).findFirst().orElseThrow();
		TransactionalEventListener annotation = edited.getAnnotation(TransactionalEventListener.class);
		assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
		assertThat(annotation.fallbackExecution()).isFalse();
	}

	@Test
	@DisplayName("AC-RP-D6 @Async 는 여전히 ReasonGenerationRunner.java 한 파일뿐이고 이름 없는 @Async 가 없다")
	void asyncStaysInOneFileWithExecutorName() throws IOException {
		List<Path> files = filesWithAnnotationLine("@Async");

		assertThat(files).extracting(ReplanDependencyRulesTest::fileName).containsExactly("ReasonGenerationRunner.java");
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
			assertThat(async.value()).as(name).isEqualTo(AsyncConfig.STEP_E_EXECUTOR);
		}
	}

	@Test
	@DisplayName("AC-RP-D6 journey/event 소스는 여전히 정확히 2개이고 JourneyEditedEvent 구성요소는 UUID, String, String, long, JourneyResponseDto, Set 뿐이다")
	void eventPackageAndEventRecordAreUnchanged() throws IOException {
		List<Path> files = javaFilesIn(JOURNEY.resolve("event"));

		assertThat(files).extracting(ReplanDependencyRulesTest::fileName)
				.containsExactlyInAnyOrderElementsOf(EVENT_FILES);
		for (Path file : files) {
			assertThat(importsContaining(file, "com.npjourney.pipeline")).as(fileName(file))
					.isSubsetOf(ALLOWED_EVENT_PIPELINE_IMPORTS);
		}
		List<Class<?>> types = Arrays.stream(JourneyEditedEvent.class.getRecordComponents())
				.map(RecordComponent::getType).collect(java.util.stream.Collectors.toList());
		assertThat(types).containsExactly(UUID.class, String.class, String.class, long.class, JourneyResponseDto.class,
				Set.class);
	}

	// ---- D7 ----

	@Test
	@DisplayName("AC-RP-D7 pipeline/orchestration 소스 7개·dto 11개·port 8개·engine 16개 그대로이고 engine 에 하위 디렉터리가 없다")
	void pipelineSourceCountsAreUnchanged() throws IOException {
		assertThat(javaFilesIn(PIPELINE.resolve("orchestration"))).hasSize(7);
		assertThat(javaFilesIn(PIPELINE.resolve("dto"))).hasSize(11);
		assertThat(javaFilesIn(PIPELINE.resolve("port"))).hasSize(8);
		assertThat(javaFilesIn(PIPELINE.resolve("engine"))).hasSize(16);
		try (Stream<Path> children = Files.list(PIPELINE.resolve("engine"))) {
			assertThat(children.filter(Files::isDirectory)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-RP-D7 PlanInputAssembler 의 DEFAULT_END·BASIC_REST_MIN·OFTEN_REST_MIN 은 public static final 이고 값은 18:00·15·30 그대로다")
	void assemblerConstantsAreOnlyMadePublic() throws NoSuchFieldException {
		for (String name : List.of("DEFAULT_END", "BASIC_REST_MIN", "OFTEN_REST_MIN")) {
			int modifiers = PlanInputAssembler.class.getDeclaredField(name).getModifiers();
			assertThat(Modifier.isPublic(modifiers)).as(name).isTrue();
			assertThat(Modifier.isStatic(modifiers)).as(name).isTrue();
			assertThat(Modifier.isFinal(modifiers)).as(name).isTrue();
		}
		assertThat(PlanInputAssembler.DEFAULT_END).isEqualTo(LocalTime.of(18, 0));
		assertThat(PlanInputAssembler.BASIC_REST_MIN).isEqualTo(15);
		assertThat(PlanInputAssembler.OFTEN_REST_MIN).isEqualTo(30);
	}

	// ---- D8 (어노테이션만) ----

	@Test
	@DisplayName("AC-RP-D8 ReplanOrchestrator 는 @Service, ReplanPlanner 는 @Component, ReplanIntentResolver 는 빈이 아니다(정적 순수 클래스)")
	void beanAnnotations() throws IOException {
		assertThat(ReplanOrchestrator.class.isAnnotationPresent(Service.class)).isTrue();
		assertThat(ReplanPlanner.class.isAnnotationPresent(Component.class)).isTrue();
		assertThat(Files.readString(REPLAN.resolve("ReplanIntentResolver.java"))).doesNotContain("@Component");
	}
}
