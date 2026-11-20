package com.npjourney.pipeline.route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.npjourney.pipeline.fake.FakePlaceResolver;
import com.npjourney.pipeline.fake.FakeTravelTimeService;
import com.npjourney.pipeline.port.PlaceResolver;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.pipeline.search.CourseCandidateRepository;
import com.npjourney.pipeline.search.DbPlaceResolver;
import com.npjourney.pipeline.search.PoiCandidateRepository;
import com.npjourney.place.repository.LocalPoiRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

/**
 * PlaceResolver·TravelTimeService 실구현 등록과 의존 경계(AC-PT-W1·W2). fake·search·route 패키지에서 두 포트 구현체만
 * 스캔하는 작은 컨텍스트로 프로필 규칙을 본다. 소스 스캔 기준 디렉터리는 Gradle 테스트 작업 디렉터리(server/)다.
 */
@DisplayName("PlaceResolver·TravelTimeService 실구현 등록 · 의존 경계")
class PlaceTravelRegistrationTest {

	private static final Path MAIN = Path.of("src/main/java/com/npjourney/pipeline");
	private static final Path ESTIMATOR = MAIN.resolve("route/TravelTimeEstimator.java");
	private static final List<String> FORBIDDEN_IN_ESTIMATOR = List.of("org.springframework", "jakarta.persistence",
			"org.hibernate");

	@Configuration(proxyBeanMethods = false)
	@ComponentScan(basePackageClasses = { FakePlaceResolver.class, DbPlaceResolver.class,
			EstimatedTravelTimeService.class }, useDefaultFilters = false,
			includeFilters = @Filter(type = FilterType.ASSIGNABLE_TYPE,
					classes = { PlaceResolver.class, TravelTimeService.class }))
	static class PortScan {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(PortScan.class)
			.withBean(CourseCandidateRepository.class, () -> mock(CourseCandidateRepository.class))
			.withBean(PoiCandidateRepository.class, () -> mock(PoiCandidateRepository.class))
			// FakePlaceResolver 는 샘플에 없는 LOCAL_POI 를 DB 에서 찾으려고 이 저장소를 받는다(fix/server-local-poi-edit).
			.withBean(LocalPoiRepository.class, () -> mock(LocalPoiRepository.class))
			.withBean(DrivingRoute.class, () -> mock(DrivingRoute.class));

	private static List<String> importsOf(Path file) throws IOException {
		return Files.readAllLines(file).stream().map(String::strip).filter(line -> line.startsWith("import ")).toList();
	}

	@Test
	@DisplayName("AC-PT-W1 프로필 없음 → PlaceResolver 는 DbPlaceResolver, TravelTimeService 는 EstimatedTravelTimeService 하나")
	void defaultProfileRegistersRealImplementations() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeansOfType(PlaceResolver.class)).hasSize(1)
					.allSatisfy((name, bean) -> assertThat(bean).isInstanceOf(DbPlaceResolver.class));
			assertThat(context.getBeansOfType(TravelTimeService.class)).hasSize(1)
					.allSatisfy((name, bean) -> assertThat(bean).isInstanceOf(EstimatedTravelTimeService.class));
		});
	}

	@Test
	@DisplayName("AC-PT-W1 fake 프로필 → 기존 Fake 하나씩이고 실구현은 없다")
	void fakeProfileRegistersFakesOnly() {
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("fake")).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeansOfType(PlaceResolver.class)).hasSize(1)
					.allSatisfy((name, bean) -> assertThat(bean).isInstanceOf(FakePlaceResolver.class));
			assertThat(context.getBeansOfType(TravelTimeService.class)).hasSize(1)
					.allSatisfy((name, bean) -> assertThat(bean).isInstanceOf(FakeTravelTimeService.class));
			assertThat(context.getBeanNamesForType(DbPlaceResolver.class)).isEmpty();
			assertThat(context.getBeanNamesForType(EstimatedTravelTimeService.class)).isEmpty();
		});
	}

	@Test
	@DisplayName("AC-PT-W2 TravelTimeEstimator 는 Spring·JPA import 가 없다")
	void estimatorIsPureJava() throws IOException {
		assertThat(importsOf(ESTIMATOR)).isNotEmpty()
				.noneMatch(line -> FORBIDDEN_IN_ESTIMATOR.stream().anyMatch(line::contains));
	}

	@ParameterizedTest(name = "AC-PT-W2 {0} 는 pipeline.engine 을 import 하지 않는다")
	@ValueSource(strings = { "search/DbPlaceResolver.java", "route/EstimatedTravelTimeService.java",
			"route/TravelTimeEstimator.java" })
	@DisplayName("AC-PT-W2 실구현은 pipeline.engine import 가 없다")
	void noEngineImport(String relativePath) throws IOException {
		assertThat(importsOf(MAIN.resolve(relativePath))).isNotEmpty()
				.noneMatch(line -> line.contains("pipeline.engine"));
	}
}
