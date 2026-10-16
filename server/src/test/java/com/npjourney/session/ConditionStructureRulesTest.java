package com.npjourney.session;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.session.controller.SessionController;
import com.npjourney.session.dto.ConditionExtractRequestDto;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.policy.ConditionMergePolicy;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.session.service.SessionRefineService;
import com.npjourney.user.controller.UserController;
import com.npjourney.user.service.UserProfileService;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.annotation.Transactional;

/** condition 슬라이스 구조·경계(AC-M1·M2·M4·M5, AC-H4). 소스 텍스트 스캔과 리플렉션만 쓰고 Spring 을 띄우지 않는다. */
@DisplayName("condition 구조·경계 규칙 (소스 스캔, 리플렉션)")
class ConditionStructureRulesTest {

	private static final Path MAIN_SOURCE = Path.of("src/main/java");
	private static final Path POLICY_SOURCE = MAIN_SOURCE.resolve("com/npjourney/session/policy");
	private static final int POLICY_SOURCE_COUNT = 4;
	private static final Pattern CONDITION_EXTRACTION_AS_DEPENDENCY = Pattern
			.compile("\\bConditionExtraction\\s+\\w+\\s*[;,)]");

	private static List<Path> javaFilesIn(Path directory) throws IOException {
		try (Stream<Path> files = Files.walk(directory)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	private static List<String> importsContaining(Path file, String fragment) throws IOException {
		return Files.readAllLines(file).stream().map(String::strip).filter(line -> line.startsWith("import "))
				.filter(line -> line.contains(fragment)).toList();
	}

	// ---- AC-M1

	@Test
	@DisplayName("AC-M1 session/policy 소스는 4개다 (빈 스캔으로 통과하지 않도록)")
	void policySourcesAreFound() throws IOException {
		assertThat(javaFilesIn(POLICY_SOURCE)).extracting(path -> path.getFileName().toString()).containsExactly(
				"ConditionConflict.java", "ConditionMergePolicy.java", "ConditionMergeResult.java", "QuickAnswer.java")
				.hasSize(POLICY_SOURCE_COUNT);
	}

	@ParameterizedTest(name = "AC-M1 policy 소스에 \"{0}\" import 가 없다")
	@ValueSource(strings = {"jakarta.persistence", "org.springframework", ".entity.", ".repository.",
			"common.embeddable"})
	void policyDoesNotDependOnPersistenceOrSpring(String forbidden) throws IOException {
		for (Path file : javaFilesIn(POLICY_SOURCE)) {
			assertThat(importsContaining(file, forbidden)).as("%s", file.getFileName()).isEmpty();
		}
	}

	@Test
	@DisplayName("AC-M1 ConditionMergePolicy 는 final 이고 인스턴스를 만들 수 없다(생성자 private)")
	void mergePolicyIsFinalUtility() {
		assertThat(Modifier.isFinal(ConditionMergePolicy.class.getModifiers())).isTrue();
		for (Constructor<?> constructor : ConditionMergePolicy.class.getDeclaredConstructors()) {
			assertThat(Modifier.isPrivate(constructor.getModifiers())).isTrue();
		}
	}

	// ---- AC-M2

	@Test
	@DisplayName("AC-M2 getOwnedSession(String) 은 public 이고 SessionCondition 을 돌려준다")
	void getOwnedSessionSignatureUnchanged() throws NoSuchMethodException {
		Method method = SessionConditionService.class.getDeclaredMethod("getOwnedSession", String.class);

		assertThat(Modifier.isPublic(method.getModifiers())).isTrue();
		assertThat(method.getReturnType()).isEqualTo(SessionCondition.class);
	}

	@Test
	@DisplayName("AC-M2 saveForm·get 시그니처가 그대로다")
	void saveFormAndGetSignaturesUnchanged() throws NoSuchMethodException {
		Method saveForm = SessionConditionService.class.getDeclaredMethod("saveForm", SessionConditionRequestDto.class);
		Method get = SessionConditionService.class.getDeclaredMethod("get", String.class);

		assertThat(saveForm.getReturnType()).isEqualTo(SessionConditionResponseDto.class);
		assertThat(get.getReturnType()).isEqualTo(SessionConditionResponseDto.class);
		assertThat(Modifier.isPublic(saveForm.getModifiers())).isTrue();
		assertThat(Modifier.isPublic(get.getModifiers())).isTrue();
	}

	// ---- AC-M4

	@ParameterizedTest(name = "AC-M4 {0} 는 Repository·CurrentUserProvider·ConditionExtraction 필드를 갖지 않는다")
	@ValueSource(classes = {SessionController.class, UserController.class})
	void controllersDependOnServicesOnly(Class<?> controller) {
		for (Field field : controller.getDeclaredFields()) {
			assertThat(field.getType().getSimpleName()).as(field.getName()).doesNotEndWith("Repository");
			assertThat(field.getType()).as(field.getName()).isNotEqualTo(CurrentUserProvider.class)
					.isNotEqualTo(ConditionExtraction.class);
		}
		assertThat(controller.getDeclaredFields()).isNotEmpty();
	}

	// ---- AC-M5

	@Test
	@DisplayName("AC-M5 ConditionExtraction 을 필드·생성자 인자로 받는 main 클래스는 SessionRefineService 와 ReplanOrchestrator 둘뿐이다")
	void onlyRefineServiceInjectsConditionExtraction() throws IOException {
		List<String> holders;
		try (Stream<Path> files = Files.walk(MAIN_SOURCE)) {
			holders = files.filter(path -> path.toString().endsWith(".java"))
					.filter(path -> {
						try {
							return CONDITION_EXTRACTION_AS_DEPENDENCY.matcher(Files.readString(path)).find();
						}
						catch (IOException e) {
							throw new IllegalStateException(e);
						}
					}).map(path -> path.getFileName().toString()).sorted().toList();
		}

		assertThat(holders).containsExactly("ReplanOrchestrator.java", "SessionRefineService.java");
	}

	@Test
	@DisplayName("SessionRefineService 의 의존은 SessionConditionService 와 ConditionExtraction 둘뿐이다")
	void refineServiceDependencies() {
		Constructor<?>[] constructors = SessionRefineService.class.getDeclaredConstructors();

		assertThat(constructors).hasSize(1);
		assertThat(constructors[0].getParameterTypes()).containsExactly(SessionConditionService.class,
				ConditionExtraction.class);
	}

	// ---- AC-H4

	@Test
	@DisplayName("AC-H4 SessionRefineService 는 클래스·모든 메서드에 @Transactional 이 없다")
	void refineServiceIsNotTransactional() {
		assertThat(SessionRefineService.class.isAnnotationPresent(Transactional.class)).isFalse();
		for (Method method : SessionRefineService.class.getDeclaredMethods()) {
			assertThat(method.isAnnotationPresent(Transactional.class)).as(method.getName()).isFalse();
		}
	}

	@ParameterizedTest(name = "AC-H4 {0} 는 클래스·메서드에 @Transactional 이 없다")
	@ValueSource(classes = {SessionController.class, UserController.class})
	void controllersAreNotTransactional(Class<?> controller) {
		assertThat(controller.isAnnotationPresent(Transactional.class)).isFalse();
		for (Method method : controller.getDeclaredMethods()) {
			assertThat(method.isAnnotationPresent(Transactional.class)).as(method.getName()).isFalse();
		}
	}

	@Test
	@DisplayName("AC-H4 applyRefineInput·applyExtractionResult 에는 읽기 전용이 아닌 @Transactional 이 있다")
	void txMethodsAreWriteTransactional() {
		List<Method> txMethods = Arrays.stream(SessionConditionService.class.getDeclaredMethods())
				.filter(m -> m.getName().equals("applyRefineInput") || m.getName().equals("applyExtractionResult"))
				.toList();

		assertThat(txMethods).hasSize(2);
		for (Method method : txMethods) {
			Transactional transactional = method.getAnnotation(Transactional.class);
			assertThat(transactional).as(method.getName()).isNotNull();
			assertThat(transactional.readOnly()).as(method.getName()).isFalse();
		}
	}

	@Test
	@DisplayName("SessionConditionService 클래스 기본은 읽기 전용 트랜잭션이고 prefill 에는 별도 쓰기 트랜잭션이 없다")
	void prefillIsReadOnlyByClassDefault() throws NoSuchMethodException {
		Transactional classLevel = SessionConditionService.class.getAnnotation(Transactional.class);
		Method prefill = SessionConditionService.class.getDeclaredMethod("prefill", String.class);

		assertThat(classLevel).isNotNull();
		assertThat(classLevel.readOnly()).isTrue();
		assertThat(prefill.isAnnotationPresent(Transactional.class)).isFalse();
	}

	@Test
	@DisplayName("UserProfileService: 클래스 기본은 읽기 전용, upsert 만 쓰기 @Transactional")
	void userProfileServiceTransactions() throws NoSuchMethodException {
		Transactional classLevel = UserProfileService.class.getAnnotation(Transactional.class);
		Method get = UserProfileService.class.getDeclaredMethod("get", String.class);
		Method upsert = UserProfileService.class.getDeclaredMethod("upsert", String.class,
				com.npjourney.user.dto.UserProfileRequestDto.class);

		assertThat(classLevel.readOnly()).isTrue();
		assertThat(get.isAnnotationPresent(Transactional.class)).isFalse();
		assertThat(upsert.getAnnotation(Transactional.class)).isNotNull();
		assertThat(upsert.getAnnotation(Transactional.class).readOnly()).isFalse();
	}

	@Test
	@DisplayName("요청 DTO 는 userId·themeId 컴포넌트가 없다(토큰이 사용자를 정한다)")
	void requestDtoHasNoUserIdOrThemeId() {
		assertThat(Arrays.stream(ConditionExtractRequestDto.class.getRecordComponents()).map(c -> c.getName()))
				.containsExactly("sessionId", "userText", "quickAnswers");
	}
}
