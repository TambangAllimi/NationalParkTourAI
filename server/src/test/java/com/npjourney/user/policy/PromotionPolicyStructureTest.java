package com.npjourney.user.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * user/policy 패키지 구조(AC-MG-P9, D3). 순수 규칙이므로 프레임워크·영속성·다른 도메인 의존이 없어야 한다
 * (session 의 AC-M1 과 같은 규칙). 소스 텍스트와 리플렉션으로 확인한다. Gradle 테스트 작업 디렉터리는 server/ 이다.
 */
@DisplayName("user/policy 구조 (소스 텍스트 스캔 + 리플렉션)")
class PromotionPolicyStructureTest {

	private static final Path POLICY = Path.of("src/main/java/com/npjourney/user/policy");
	private static final List<String> FORBIDDEN_IMPORT_FRAGMENTS = List.of("jakarta.persistence", "org.springframework",
			".entity.", ".repository.", "common.embeddable", "com.npjourney.pipeline", "com.npjourney.journey");

	private static List<Path> sources() throws IOException {
		try (Stream<Path> files = Files.walk(POLICY)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	@Test
	@DisplayName("AC-MG-P9 user/policy 소스는 jakarta.persistence·org.springframework·.entity.·.repository.·common.embeddable·pipeline·journey 를 import 하지 않는다")
	void noFrameworkPersistenceOrOtherDomainImports() throws IOException {
		List<Path> sources = sources();

		assertThat(sources.stream().map(path -> path.getFileName().toString())).containsExactlyInAnyOrder(
				"ProfilePromotion.java", "ProfilePromotionPolicy.java", "SessionSignal.java");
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
	@DisplayName("AC-MG-P9 ProfilePromotionPolicy 는 final 이고 생성자는 private 하나이며 decide 는 public static 이다")
	void policyIsFinalWithPrivateConstructor() throws NoSuchMethodException {
		Class<?> policy = ProfilePromotionPolicy.class;

		assertThat(Modifier.isFinal(policy.getModifiers())).isTrue();
		Constructor<?>[] constructors = policy.getDeclaredConstructors();
		assertThat(constructors).hasSize(1);
		assertThat(Modifier.isPrivate(constructors[0].getModifiers())).isTrue();
		Method decide = policy.getMethod("decide", List.class);
		assertThat(Modifier.isStatic(decide.getModifiers())).isTrue();
		assertThat(decide.getReturnType()).isEqualTo(ProfilePromotion.class);
	}

	@Test
	@DisplayName("AC-MG-P9 PROMOTION_MIN_COUNT 는 public static final int 3 이다")
	void thresholdIsAPublicConstantOfThree() throws NoSuchFieldException {
		Field field = ProfilePromotionPolicy.class.getField("PROMOTION_MIN_COUNT");

		assertThat(Modifier.isStatic(field.getModifiers()) && Modifier.isFinal(field.getModifiers())).isTrue();
		assertThat(field.getType()).isEqualTo(int.class);
		assertThat(ProfilePromotionPolicy.PROMOTION_MIN_COUNT).isEqualTo(3);
	}

	@Test
	@DisplayName("AC-MG-P9 SessionSignal·ProfilePromotion 은 record 이고 구성요소는 계약대로다")
	void valueTypesAreRecordsWithContractComponents() {
		assertThat(SessionSignal.class.isRecord()).isTrue();
		assertThat(Arrays.stream(SessionSignal.class.getRecordComponents()).map(component -> component.getName()))
				.containsExactly("travelStyle", "transport");
		assertThat(ProfilePromotion.class.isRecord()).isTrue();
		assertThat(Arrays.stream(ProfilePromotion.class.getRecordComponents()).map(component -> component.getName()))
				.containsExactly("travelStyleTags", "mobilityPref");
	}
}
