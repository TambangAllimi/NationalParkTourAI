package com.npjourney.pipeline.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.journey.controller.JourneyController;
import com.npjourney.journey.service.JourneyService;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.annotation.Transactional;

/**
 * orchestration 의존 경계·구조(AC-G1~G7, AC-T3). ArchUnit 없이 소스 텍스트의 import 줄과 리플렉션으로 확인한다.
 * Gradle 테스트 작업 디렉터리는 server/ 이다.
 */
@DisplayName("orchestration 의존 경계 (소스 텍스트 스캔 + 리플렉션)")
class OrchestrationDependencyRulesTest {

	private static final Path MAIN = Path.of("src/main/java/com/npjourney");
	private static final Path ORCHESTRATION = MAIN.resolve("pipeline/orchestration");
	private static final int ORCHESTRATION_SOURCE_COUNT = 7;
	private static final Set<String> ORCHESTRATION_FILES = Set.of("JourneyOrchestrator.java", "PlanInputAssembler.java",
			"JourneyAssembler.java", "OrchestrationConfig.java", "RegionAnchors.java", "ScheduleWindow.java",
			"AssembledPlanInput.java");
	private static final Set<String> ALLOWED_ENTITY_IMPORTS = Set.of(
			"import com.npjourney.session.entity.SessionCondition;",
			"import com.npjourney.journey.entity.Journey;",
			"import com.npjourney.journey.entity.JourneyItem;");
	private static final Set<String> ALLOWED_EMBEDDABLE_IMPORTS = Set.of(
			"import com.npjourney.common.embeddable.GeoPoint;",
			"import com.npjourney.common.embeddable.PlaceRef;",
			"import com.npjourney.common.embeddable.SourceInfo;");
	private static final String USER_PROFILE_REPOSITORY_IMPORT = "import com.npjourney.user.repository.UserProfileRepository;";
	// 자기 자신을 걸지 않도록 이어 붙인다(AC-G7).
	private static final String LEGACY_STUB_TOKEN = "Stub" + "Journey";

	private static List<Path> javaFilesIn(Path directory) throws IOException {
		try (Stream<Path> files = Files.walk(directory)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	private static List<Path> javaFilesDirectlyIn(Path directory) throws IOException {
		try (Stream<Path> files = Files.list(directory)) {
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

	// ---- AC-G1 ----

	@Test
	@DisplayName("AC-G1 스캔 대상 orchestration 소스는 정확히 7개다 (빈 스캔 방지)")
	void orchestrationSourcesAreFound() throws IOException {
		List<Path> files = javaFilesIn(ORCHESTRATION);

		assertThat(files).hasSize(ORCHESTRATION_SOURCE_COUNT);
		assertThat(files).extracting(OrchestrationDependencyRulesTest::fileName).containsExactlyInAnyOrderElementsOf(
				ORCHESTRATION_FILES);
	}

	@ParameterizedTest(name = "AC-G1: orchestration 소스에 \"{0}\" import 가 없다")
	@ValueSource(strings = {"jakarta.persistence", "org.springframework.data", "org.springframework.transaction",
			"jakarta.transaction", "pipeline.fake"})
	void orchestrationDoesNotImportPersistenceTransactionOrFake(String forbidden) throws IOException {
		for (Path file : javaFilesIn(ORCHESTRATION)) {
			assertThat(importsContaining(file, forbidden)).as("%s", fileName(file)).isEmpty();
		}
	}

	// ---- AC-G2 ----

	@Test
	@DisplayName("AC-G2 .repository. import 는 PlanInputAssembler 의 UserProfileRepository 하나뿐이다")
	void onlyUserProfileRepositoryIsImported() throws IOException {
		for (Path file : javaFilesIn(ORCHESTRATION)) {
			List<String> repositoryImports = importsContaining(file, ".repository.");
			if (fileName(file).equals("PlanInputAssembler.java")) {
				assertThat(repositoryImports).containsExactly(USER_PROFILE_REPOSITORY_IMPORT);
			}
			else {
				assertThat(repositoryImports).as("%s", fileName(file)).isEmpty();
			}
		}
	}

	@Test
	@DisplayName("AC-G2 .entity. import 는 허용 목록(SessionCondition, Journey, JourneyItem)뿐이고 user.entity 는 없다")
	void entityImportsAreLimited() throws IOException {
		for (Path file : javaFilesIn(ORCHESTRATION)) {
			assertThat(importsContaining(file, ".entity.")).as("%s", fileName(file)).isSubsetOf(ALLOWED_ENTITY_IMPORTS);
			assertThat(importsContaining(file, "user.entity")).as("%s", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-G2 common.embeddable import 는 JourneyAssembler 에만 있고 GeoPoint·PlaceRef·SourceInfo 뿐이다")
	void embeddableImportsAreLimitedToJourneyAssembler() throws IOException {
		for (Path file : javaFilesIn(ORCHESTRATION)) {
			List<String> embeddableImports = importsContaining(file, "common.embeddable");
			if (fileName(file).equals("JourneyAssembler.java")) {
				assertThat(embeddableImports).isSubsetOf(ALLOWED_EMBEDDABLE_IMPORTS);
			}
			else {
				assertThat(embeddableImports).as("%s", fileName(file)).isEmpty();
			}
		}
	}

	// ---- AC-G3 ----

	@Test
	@DisplayName("AC-G3 pipeline/orchestration 아래 하위 디렉터리가 없다 (dto/ JaCoCo 제외 회피 방지)")
	void orchestrationHasNoSubdirectories() throws IOException {
		try (Stream<Path> children = Files.list(ORCHESTRATION)) {
			assertThat(children.filter(Files::isDirectory).toList()).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-G3 pipeline/dto 는 11개, pipeline/port 는 8개 그대로다")
	void dtoAndPortCountsAreUnchanged() throws IOException {
		assertThat(javaFilesDirectlyIn(MAIN.resolve("pipeline/dto"))).hasSize(11);
		assertThat(javaFilesDirectlyIn(MAIN.resolve("pipeline/port"))).hasSize(8);
	}

	// ---- AC-G4 ----

	@ParameterizedTest(name = "AC-G4: journey/controller 소스에 \"{0}\" import 가 없다")
	@ValueSource(strings = {".repository.", ".entity.", "jakarta.persistence", "org.springframework.data"})
	void controllerDoesNotImportPersistenceTypes(String forbidden) throws IOException {
		List<Path> files = javaFilesIn(MAIN.resolve("journey/controller"));

		assertThat(files).isNotEmpty();
		for (Path file : files) {
			assertThat(importsContaining(file, forbidden)).as("%s", fileName(file)).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-G4 JourneyController 의 주입 필드는 JourneyOrchestrator 하나이고 메서드 반환 타입에 엔티티가 없다")
	void controllerHasOnlyOrchestratorAndReturnsNoEntity() {
		List<Field> instanceFields = Arrays.stream(JourneyController.class.getDeclaredFields())
				.filter(field -> !Modifier.isStatic(field.getModifiers()))
				.toList();

		assertThat(instanceFields).hasSize(1);
		assertThat(instanceFields.get(0).getType()).isEqualTo(JourneyOrchestrator.class);
		for (Method method : JourneyController.class.getDeclaredMethods()) {
			assertThat(method.toGenericString()).as(method.getName()).doesNotContain(".entity.");
		}
	}

	@Test
	@DisplayName("AC-G4 JourneyController 는 pipeline.orchestration.JourneyOrchestrator 만 pipeline 에서 import 하고, 그 외 컨트롤러(JourneyManageController)는 pipeline import 가 없다")
	void controllerImportsOnlyOrchestratorFromPipeline() throws IOException {
		for (Path file : javaFilesIn(MAIN.resolve("journey/controller"))) {
			if (fileName(file).equals("JourneyController.java")) {
				assertThat(importsContaining(file, "com.npjourney.pipeline"))
						.as("%s", fileName(file))
						.containsOnly("import com.npjourney.pipeline.orchestration.JourneyOrchestrator;");
			}
			else {
				assertThat(importsContaining(file, "com.npjourney.pipeline")).as("%s", fileName(file)).isEmpty();
			}
		}
	}

	// ---- AC-G5 / G6 ----

	@Test
	@DisplayName("AC-G5 journey/dto 중 journey.entity·common.embeddable 을 import 하는 파일은 JourneyResponseDto, JourneyItemResponseDto 둘뿐이다")
	void onlyResponseDtosImportEntities() throws IOException {
		List<String> importing = javaFilesIn(MAIN.resolve("journey/dto")).stream()
				.filter(file -> hasAnyImport(file, "journey.entity", "common.embeddable"))
				.map(OrchestrationDependencyRulesTest::fileName)
				.toList();

		assertThat(importing).containsExactlyInAnyOrder("JourneyResponseDto.java", "JourneyItemResponseDto.java");
	}

	private static boolean hasAnyImport(Path file, String... fragments) {
		try {
			for (String fragment : fragments) {
				if (!importsContaining(file, fragment).isEmpty()) {
					return true;
				}
			}
			return false;
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	@ParameterizedTest(name = "AC-G6: journey/{0} 소스에 com.npjourney.pipeline import 가 없다")
	@ValueSource(strings = {"service", "entity", "dto"})
	void journeyLayersDoNotImportPipeline(String layer) throws IOException {
		List<Path> files = javaFilesIn(MAIN.resolve("journey").resolve(layer));

		assertThat(files).isNotEmpty();
		for (Path file : files) {
			assertThat(importsContaining(file, "com.npjourney.pipeline")).as("%s", fileName(file)).isEmpty();
		}
	}

	// ---- AC-G7 ----

	@Test
	@DisplayName("AC-G7 스텁 서비스·팩토리 파일과 스텁 테스트 3종이 삭제됐다")
	void stubFilesAreDeleted() {
		Path service = MAIN.resolve("journey/service");
		Path testRoot = Path.of("src/test/java/com/npjourney/journey");

		assertThat(service.resolve(LEGACY_STUB_TOKEN + "Service.java")).doesNotExist();
		assertThat(service.resolve(LEGACY_STUB_TOKEN + "Factory.java")).doesNotExist();
		assertThat(testRoot.resolve("service/" + LEGACY_STUB_TOKEN + "FactoryTest.java")).doesNotExist();
		assertThat(testRoot.resolve("service/" + LEGACY_STUB_TOKEN + "ServiceTest.java")).doesNotExist();
		assertThat(testRoot.resolve("integration/Journey" + "Stub" + "IntegrationTest.java")).doesNotExist();
	}

	@Test
	@DisplayName("AC-G7 server/src 아래 어떤 .java 에도 스텁 클래스 이름이 남아 있지 않다")
	void noSourceMentionsStubClassNames() throws IOException {
		for (Path file : javaFilesIn(Path.of("src"))) {
			assertThat(Files.readString(file)).as("%s", file).doesNotContain(LEGACY_STUB_TOKEN);
		}
	}

	// ---- AC-T3 ----

	@ParameterizedTest(name = "AC-T3: {0} 의 클래스와 메서드에 @Transactional 이 없다")
	@ValueSource(classes = {JourneyOrchestrator.class, PlanInputAssembler.class, JourneyAssembler.class})
	void orchestrationClassesAreNotTransactional(Class<?> type) {
		assertThat(transactionalAnnotationNames(type.getDeclaredAnnotations())).as("class %s", type).isEmpty();
		for (Method method : type.getDeclaredMethods()) {
			assertThat(transactionalAnnotationNames(method.getDeclaredAnnotations())).as("%s", method).isEmpty();
		}
	}

	/** Spring·jakarta 양쪽을 이름으로 잡는다(jakarta.transaction 은 컴파일 클래스패스에 없을 수 있다). */
	private static List<String> transactionalAnnotationNames(Annotation[] annotations) {
		return Arrays.stream(annotations)
				.map(annotation -> annotation.annotationType().getName())
				.filter(name -> name.endsWith(".Transactional"))
				.toList();
	}

	@Test
	@DisplayName("AC-T3 JourneyService 클래스는 readOnly=true, save 에는 쓰기 @Transactional (readOnly=false)")
	void journeyServiceTransactionAnnotations() {
		Transactional onClass = JourneyService.class.getAnnotation(Transactional.class);
		Method save = Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("save"))
				.findFirst().orElseThrow();
		Transactional onSave = save.getAnnotation(Transactional.class);

		assertThat(onClass).isNotNull();
		assertThat(onClass.readOnly()).isTrue();
		assertThat(onSave).isNotNull();
		assertThat(onSave.readOnly()).isFalse();
	}
}
