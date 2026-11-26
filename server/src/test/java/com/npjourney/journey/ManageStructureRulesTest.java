package com.npjourney.journey;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.journey.controller.JourneyManageController;
import com.npjourney.journey.dto.JourneyStatusUpdateRequestDto;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.dto.StalePendingJourneyDto;
import com.npjourney.journey.event.JourneyCreatedEventListener;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.service.JourneyCompletedEvent;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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
 * manage 슬라이스가 기존 구조 규칙을 깨지 않았음을 소스 텍스트와 리플렉션으로 고정한다(AC-MG-D2~D5). D1(기존 규칙 테스트
 * 수정 없이 통과)은 별도 테스트가 아니라 기존 DependencyRules 테스트 자체의 통과로 확인한다. Gradle 테스트 작업 디렉터리는
 * server/ 이다.
 */
@DisplayName("manage 구조 규칙 (소스 텍스트 스캔 + 리플렉션)")
class ManageStructureRulesTest {

	private static final Path MAIN = Path.of("src/main/java/com/npjourney");
	private static final Path JOURNEY = MAIN.resolve("journey");
	private static final int SERVICE_CONSTRUCTOR_ARGUMENTS = 6;
	/** 쓰기 트랜잭션(@Transactional readOnly=false) 메서드의 허용 집합. 이번 슬라이스가 새 이름을 더하지 않았다. */
	private static final Set<String> EXPECTED_WRITE_METHODS = Set.of("save", "changeStatus", "updateMemo",
			"updateReasons", "failReasons", "applyEditedReasons", "failEditedReasons");

	private static List<Path> javaFilesIn(Path directory) throws IOException {
		try (Stream<Path> files = Files.walk(directory)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	private static List<String> importLines(Path source) throws IOException {
		return Files.readAllLines(source).stream().map(String::strip).filter(line -> line.startsWith("import "))
				.toList();
	}

	// ---- D2 컨트롤러 불변 ----

	@Test
	@DisplayName("AC-MG-D2 JourneyManageController 의 필드는 JourneyService 하나이고 changeStatus 시그니처는 (UUID, JourneyStatusUpdateRequestDto) → ApiResultDto<JourneySummaryResponseDto> 그대로다")
	void manageControllerKeepsItsShape() throws NoSuchMethodException {
		List<Field> fields = Arrays.stream(JourneyManageController.class.getDeclaredFields())
				.filter(field -> !Modifier.isStatic(field.getModifiers())).toList();
		Method changeStatus = JourneyManageController.class.getMethod("changeStatus", UUID.class,
				JourneyStatusUpdateRequestDto.class);

		assertThat(fields).hasSize(1);
		assertThat(fields.get(0).getType()).isEqualTo(JourneyService.class);
		assertThat(changeStatus.getReturnType()).isEqualTo(ApiResultDto.class);
		assertThat(((ParameterizedType) changeStatus.getGenericReturnType()).getActualTypeArguments())
				.containsExactly(JourneySummaryResponseDto.class);
	}

	@ParameterizedTest(name = "AC-MG-D2: JourneyManageController 소스에 \"{0}\" 식별자가 없다")
	@ValueSource(strings = {"lockByUserId", "journey_completed", "promote", "ProfilePromotion", "JourneyCompletedEvent",
			"eventLogRepository"})
	void manageControllerDoesNotKnowTheNewMechanisms(String identifier) throws IOException {
		String source = Files.readString(JOURNEY.resolve("controller/JourneyManageController.java"));

		assertThat(source).doesNotContain(identifier);
	}

	// ---- D3 pipeline 의존 없음 ----

	@ParameterizedTest(name = "AC-MG-D3: {0} 소스에 com.npjourney.pipeline import 가 없다")
	@ValueSource(strings = {"journey/service", "journey/entity", "journey/dto", "user/policy"})
	void noPipelineImports(String directory) throws IOException {
		List<Path> sources = javaFilesIn(MAIN.resolve(directory));

		assertThat(sources).as("%s 소스가 있다", directory).isNotEmpty();
		for (Path source : sources) {
			assertThat(importLines(source)).as(source.getFileName().toString())
					.noneMatch(line -> line.contains("com.npjourney.pipeline"));
		}
	}

	@Test
	@DisplayName("AC-MG-D3 StalePendingJourneyDto 는 record 이고 journey.entity·common.embeddable·pipeline 을 import 하지 않는다")
	void stalePendingDtoIsAPlainRecord() throws IOException {
		Path source = JOURNEY.resolve("dto/StalePendingJourneyDto.java");

		assertThat(StalePendingJourneyDto.class.isRecord()).isTrue();
		assertThat(Arrays.stream(StalePendingJourneyDto.class.getRecordComponents()).map(RecordComponent::getName))
				.containsExactly("journeyId", "userIdOrNull", "sessionIdOrNull");
		assertThat(importLines(source)).noneMatch(line -> line.contains("journey.entity")
				|| line.contains("common.embeddable") || line.contains("com.npjourney.pipeline"));
	}

	@Test
	@DisplayName("AC-MG-D3 JourneyCompletedEvent 는 (UUID journeyId, String userId) record 뿐이다(엔티티·pipeline 타입 없음)")
	void completedEventIsASimpleRecord() {
		assertThat(JourneyCompletedEvent.class.isRecord()).isTrue();
		assertThat(Arrays.stream(JourneyCompletedEvent.class.getRecordComponents()).map(RecordComponent::getType))
				.containsExactly(UUID.class, String.class);
		assertThat(Arrays.stream(JourneyCompletedEvent.class.getRecordComponents()).map(RecordComponent::getName))
				.containsExactly("journeyId", "userId");
	}

	// ---- D4 JourneyService ----

	@Test
	@DisplayName("AC-MG-D4 JourneyService 의 생성자는 6인자 하나 그대로다(기존 테스트가 new JourneyService(…6개…) 로 만든다)")
	void serviceKeepsItsSixArgumentConstructor() {
		var constructors = JourneyService.class.getDeclaredConstructors();

		assertThat(constructors).hasSize(1);
		assertThat(constructors[0].getParameterCount()).isEqualTo(SERVICE_CONSTRUCTOR_ARGUMENTS);
	}

	@Test
	@DisplayName("AC-MG-D4 JourneyService 에 save 오버로드가 없다(save 이름 메서드가 정확히 1개)")
	void saveIsNotOverloaded() {
		assertThat(Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("save")).toList()).hasSize(1);
	}

	@Test
	@DisplayName("AC-MG-D4 쓰기 @Transactional 메서드는 기존 7개뿐이다 — 새 쓰기 트랜잭션 메서드를 만들지 않았다(changeStatus 본문 확장과 읽기 전용 findStalePendingReasons 만 추가)")
	void noNewWriteTransactionMethods() {
		Set<String> writeMethods = Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> {
					Transactional transactional = method.getAnnotation(Transactional.class);
					return transactional != null && !transactional.readOnly();
				}).map(Method::getName).collect(Collectors.toSet());

		assertThat(writeMethods).isEqualTo(EXPECTED_WRITE_METHODS);
	}

	@Test
	@DisplayName("AC-MG-D4 changeStatus 는 쓰기 @Transactional(REQUIRED) 이고 findStalePendingReasons 는 클래스 기본(readOnly)을 따른다")
	void changeStatusIsRequiredAndStaleLookupIsReadOnly() throws NoSuchMethodException {
		Method changeStatus = Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("changeStatus")).findFirst().orElseThrow();
		Method stale = Arrays.stream(JourneyService.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("findStalePendingReasons")).findFirst().orElseThrow();

		Transactional onChange = changeStatus.getAnnotation(Transactional.class);
		Transactional onStale = stale.getAnnotation(Transactional.class);

		assertThat(onChange).isNotNull();
		assertThat(onChange.readOnly()).isFalse();
		assertThat(onChange.propagation()).isEqualTo(Propagation.REQUIRED);
		assertThat(onStale == null || onStale.readOnly()).isTrue();
		assertThat(JourneyService.class.getAnnotation(Transactional.class).readOnly()).isTrue();
	}

	// ---- D5 이벤트 리스너·@Async ----

	@Test
	@DisplayName("AC-MG-D5 @TransactionalEventListener 는 소스 전체에서 JourneyCreatedEventListener.java 한 파일뿐이다")
	void transactionalEventListenerFileIsUnique() throws IOException {
		List<String> files = filesContaining("@TransactionalEventListener");

		assertThat(files).containsExactly("JourneyCreatedEventListener.java");
	}

	@Test
	@DisplayName("AC-MG-D5 onJourneyCompleted 는 @TransactionalEventListener(phase=AFTER_COMMIT, fallbackExecution=false) 다(롤백이면 승격 호출이 없다)")
	void completedListenerRunsAfterCommitOnly() throws NoSuchMethodException {
		Method method = JourneyCreatedEventListener.class.getMethod("onJourneyCompleted", JourneyCompletedEvent.class);
		TransactionalEventListener annotation = method.getAnnotation(TransactionalEventListener.class);

		assertThat(annotation).isNotNull();
		assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
		assertThat(annotation.fallbackExecution()).isFalse();
	}

	@Test
	@DisplayName("AC-MG-D5 @Async 는 여전히 소스 전체에서 ReasonGenerationRunner.java 한 파일뿐이다(정리기·승격은 @Async 를 쓰지 않는다)")
	void asyncFileIsUnique() throws IOException, NoSuchMethodException {
		List<String> files = filesContaining("@Async");
		Method run = ReasonGenerationRunner.class.getMethod("run", JourneyCreatedEvent.class);

		assertThat(files).containsExactly("ReasonGenerationRunner.java");
		assertThat(run.getAnnotation(Async.class)).isNotNull();
	}

	@Test
	@DisplayName("AC-MG-D5 journey/event 는 파일 2개 그대로다(새 리스너 파일 없음)")
	void eventPackageStillHasTwoFiles() throws IOException {
		assertThat(javaFilesIn(JOURNEY.resolve("event")).stream().map(path -> path.getFileName().toString()))
				.containsExactlyInAnyOrder("JourneyCreatedEventListener.java", "ReasonGenerationRunner.java");
	}

	/** 어노테이션 줄(주석이 아닌)로 쓰인 파일 이름들. */
	private static List<String> filesContaining(String annotation) throws IOException {
		List<String> names = new ArrayList<>();
		for (Path source : javaFilesIn(MAIN)) {
			boolean used = Files.readAllLines(source).stream().map(String::strip)
					.anyMatch(line -> line.startsWith(annotation));
			if (used) {
				names.add(source.getFileName().toString());
			}
		}
		return names.stream().sorted().toList();
	}
}
