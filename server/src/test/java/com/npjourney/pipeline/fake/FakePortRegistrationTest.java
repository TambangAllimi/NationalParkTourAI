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
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@DisplayName("Fake 포트 구현 등록 규칙 (@Profile(\"fake\"))")
class FakePortRegistrationTest {

	private static final String FAKE_PROFILE = "fake";

	/**
	 * 기본은 {@code @Profile("fake")} 다. FakeWeatherClient 는 live-weather 프로필을 켜면 실제 기상청 클라이언트로 바뀌도록
	 * {@code "fake & !live-weather"} 를 쓴다.
	 */
	private static final Map<Class<?>, String> PROFILE_EXCEPTIONS = Map.of(FakeWeatherClient.class,
			"fake & !live-weather");

	/**
	 * 기본은 인자 없는 생성자다. FakePlaceResolver 는 샘플에 없는 LOCAL_POI 를 DB 에서 찾으려고 LocalPoiRepository 하나를
	 * 받는다(외부 API·LLM 의존은 여전히 없다).
	 */
	private static final Map<Class<?>, List<Class<?>>> CONSTRUCTOR_EXCEPTIONS = Map.of(FakePlaceResolver.class,
			List.of(LocalPoiRepository.class));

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

	@ParameterizedTest(name = "AC-E25: {0} 에는 @Profile(\"fake\") 가 붙어 있다(FakeWeatherClient 는 \"fake & !live-weather\")")
	@MethodSource("portFakes")
	void fakeHasFakeProfile(PortFake portFake) {
		Profile profile = portFake.fake().getAnnotation(Profile.class);

		assertThat(profile).isNotNull();
		assertThat(profile.value()).containsExactly(PROFILE_EXCEPTIONS.getOrDefault(portFake.fake(), FAKE_PROFILE));
	}

	@ParameterizedTest(name = "AC-E25: {0} 에는 @Component 가 붙어 있다")
	@MethodSource("portFakes")
	void fakeIsComponent(PortFake portFake) {
		assertThat(portFake.fake().isAnnotationPresent(Component.class)).isTrue();
	}

	@ParameterizedTest(name = "AC-E25: {0} 의 생성자는 인자가 없거나 DB 저장소만 받는다(FakePlaceResolver 는 LocalPoiRepository 하나)")
	@MethodSource("portFakes")
	void fakeConstructorsTakeNoArgumentsOrOnlyRepositories(PortFake portFake) {
		Constructor<?>[] constructors = portFake.fake().getDeclaredConstructors();
		List<Class<?>> expected = CONSTRUCTOR_EXCEPTIONS.getOrDefault(portFake.fake(), List.of());

		assertThat(constructors).isNotEmpty();
		assertThat(Arrays.stream(constructors).map(constructor -> List.of(constructor.getParameterTypes())))
				.containsOnly(expected);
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
