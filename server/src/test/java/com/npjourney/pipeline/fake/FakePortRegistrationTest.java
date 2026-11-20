package com.npjourney.pipeline.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.pipeline.port.GeocodeClient;
import com.npjourney.pipeline.port.PlaceResolver;
import com.npjourney.pipeline.port.RatingWeightProvider;
import com.npjourney.pipeline.port.ReasonGeneration;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.pipeline.port.WeatherClient;
import com.npjourney.place.repository.LocalPoiRepository;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.repository.Repository;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@DisplayName("Fake 포트 구현 등록 규칙 (@Profile(\"fake\"))")
class FakePortRegistrationTest {

	private static final String FAKE_PROFILE = "fake";

	/** 테스트 전용 설정: 앱 전체 스캔 없이 fake 패키지만 컴포넌트 스캔한다. */
	@Configuration
	@ComponentScan("com.npjourney.pipeline.fake")
	static class FakeScanConfig {
	}

	record PortFake(Class<?> port, Class<?> fake) {
		@Override
		public String toString() {
			return fake.getSimpleName();
		}
	}

	static Stream<PortFake> portFakes() {
		return Stream.of(
				new PortFake(CandidateSearch.class, FakeCandidateSearch.class),
				new PortFake(RatingWeightProvider.class, FakeRatingWeightProvider.class),
				new PortFake(ConditionExtraction.class, FakeConditionExtraction.class),
				new PortFake(ReasonGeneration.class, FakeReasonGeneration.class),
				new PortFake(TravelTimeService.class, FakeTravelTimeService.class),
				new PortFake(PlaceResolver.class, FakePlaceResolver.class),
				new PortFake(WeatherClient.class, FakeWeatherClient.class),
				new PortFake(GeocodeClient.class, FakeGeocodeClient.class));
	}

	private static ApplicationContextRunner runner() {
		// FakePlaceResolver 는 샘플 밖 LOCAL_POI 를 DB 에서 찾는다(#23). 저장소는 mock 으로 제공한다.
		return new ApplicationContextRunner().withUserConfiguration(FakeScanConfig.class)
				.withBean(LocalPoiRepository.class, () -> mock(LocalPoiRepository.class));
	}

	// ---- AC-E25 ----

	@ParameterizedTest(name = "AC-E25: {0} 에는 @Profile(\"fake\") 가 붙어 있다")
	@MethodSource("portFakes")
	void fakeHasFakeProfile(PortFake portFake) {
		Profile profile = portFake.fake().getAnnotation(Profile.class);

		assertThat(profile).isNotNull();
		assertThat(profile.value()).containsExactly(FAKE_PROFILE);
	}

	@ParameterizedTest(name = "AC-E25: {0} 에는 @Component 가 붙어 있다")
	@MethodSource("portFakes")
	void fakeIsComponent(PortFake portFake) {
		assertThat(portFake.fake().isAnnotationPresent(Component.class)).isTrue();
	}

	@ParameterizedTest(name = "AC-E25: {0} 의 생성자는 인자가 없거나 DB 저장소(Repository)만 받는다")
	@MethodSource("portFakes")
	void fakeConstructorsTakeNoArgumentsOrOnlyRepositories(PortFake portFake) {
		Constructor<?>[] constructors = portFake.fake().getDeclaredConstructors();

		assertThat(constructors).isNotEmpty();
		assertThat(Arrays.stream(constructors).flatMap(constructor -> Arrays.stream(constructor.getParameterTypes())))
				.allSatisfy(type -> assertThat(Repository.class).isAssignableFrom(type));
	}

	@ParameterizedTest(name = "AC-E25: {0} 은 해당 포트를 구현한다")
	@MethodSource("portFakes")
	void fakeImplementsItsPort(PortFake portFake) {
		assertThat(portFake.port()).isAssignableFrom(portFake.fake());
	}

	// ---- AC-F1 ----

	@ParameterizedTest(name = "AC-F1: fake 프로필에서 {0} 의 포트 타입 빈은 정확히 1개다")
	@MethodSource("portFakes")
	void fakeProfileRegistersSingleBeanPerPort(PortFake portFake) {
		runner().withPropertyValues("spring.profiles.active=" + FAKE_PROFILE)
				.run(context -> assertThat(context).hasSingleBean(portFake.port()));
	}

	// ---- AC-F2 ----

	@ParameterizedTest(name = "AC-F2: 프로필 \"{0}\" 에서는 8개 포트 빈이 모두 없다")
	@ValueSource(strings = {"", "local", "prod"})
	void nonFakeProfileRegistersNoPortBeans(String profile) {
		withProfile(profile).run(context ->
				portFakes().forEach(portFake -> assertThat(context).doesNotHaveBean(portFake.port())));
	}

	@ParameterizedTest(name = "AC-F2: 프로필 \"{0}\" 에서는 Fake* 빈이 0개다")
	@ValueSource(strings = {"", "local", "prod"})
	void nonFakeProfileRegistersNoFakeBeans(String profile) {
		withProfile(profile).run(context ->
				portFakes().forEach(portFake -> assertThat(context.getBeansOfType(portFake.fake())).isEmpty()));
	}

	private static ApplicationContextRunner withProfile(String profile) {
		return profile.isEmpty() ? runner() : runner().withPropertyValues("spring.profiles.active=" + profile);
	}

	// ---- AC-F3 ----

	@ParameterizedTest(name = "AC-F3: fake+local 을 함께 켜도 {0} 의 포트 타입 빈은 1개다")
	@MethodSource("portFakes")
	void fakeWithLocalStillRegistersSingleBeanPerPort(PortFake portFake) {
		runner().withPropertyValues("spring.profiles.active=fake,local")
				.run(context -> assertThat(context).hasSingleBean(portFake.port()));
	}
}
