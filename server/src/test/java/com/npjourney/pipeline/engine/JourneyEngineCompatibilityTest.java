package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.mealCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.staminaCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.fake.FakeCandidateSearch;
import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import com.npjourney.pipeline.fake.FakeTravelTimeService;
import com.npjourney.pipeline.port.RatingWeightProvider;
import com.npjourney.pipeline.support.SessionConditionFixtures;
import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("JourneyEngine 호환 경계 — 2인자 생성자·공개 시그니처·OrchestrationConfig 호출 (AC-CP1~CP4)")
class JourneyEngineCompatibilityTest {

	private static final String SPRING_PACKAGE = "org.springframework";

	record Scenario(String name, PlanInputDto input, TravelTimeMatrix matrix) {
	}

	private static List<Scenario> scenarios() {
		List<PlaceCandidateDto> stamina = staminaCandidates();
		List<PlaceCandidateDto> meal = mealCandidates();
		return List.of(
				new Scenario("AC-ST1", inputWith(stamina, END_LATE, StaminaLevel.LIGHT, null),
						uniformMatrix(stamina)),
				new Scenario("AC-ME2", inputWith(meal, END_LATE, null, null), uniformMatrix(meal)),
				new Scenario("AC-RE2", inputWith(b0Candidates(), END, null, 30), b0Matrix()));
	}

	private static List<Method> publicDeclaredMethods(Class<?> type) {
		return Arrays.stream(type.getDeclaredMethods())
				.filter(method -> Modifier.isPublic(method.getModifiers()) && !method.isSynthetic())
				.toList();
	}

	// ---- AC-CP1 ----

	@Test
	@DisplayName("AC-CP1: 2인자 생성자 결과는 3인자(defaults()) 결과와 equals (AC-ST1·AC-ME2·AC-RE2 Given)")
	void acCp1_twoArgConstructorEqualsThreeArgWithDefaults() {
		RatingWeightProvider weights = new FakeRatingWeightProvider();
		StayTimePolicy policy = new StayTimePolicy(StayTimeProperties.defaults());
		JourneyEngine twoArg = new JourneyEngine(weights, policy);
		JourneyEngine threeArg = new JourneyEngine(weights, policy, EngineRuleProperties.defaults());

		for (Scenario scenario : scenarios()) {
			TimelineDto expected = threeArg.plan(scenario.input(), scenario.matrix());

			assertThat(expected.slots()).as(scenario.name()).isNotEmpty();
			assertThat(twoArg.plan(scenario.input(), scenario.matrix())).as(scenario.name()).isEqualTo(expected);
		}
	}

	// ---- AC-CP2 ----

	@Test
	@DisplayName("AC-CP2: public 생성자는 (RatingWeightProvider, StayTimePolicy) 와 (…, EngineRuleProperties) 정확히 2개")
	void acCp2_publicConstructorsAreExactlyTwo() {
		List<List<Class<?>>> parameterTypes = Arrays.stream(JourneyEngine.class.getConstructors())
				.<List<Class<?>>>map(constructor -> List.of(constructor.getParameterTypes()))
				.toList();

		assertThat(parameterTypes).containsExactlyInAnyOrder(
				List.of(RatingWeightProvider.class, StayTimePolicy.class),
				List.of(RatingWeightProvider.class, StayTimePolicy.class, EngineRuleProperties.class));
	}

	@Test
	@DisplayName("AC-CP2: public 메서드는 plan(PlanInputDto, TravelTimeMatrix) → TimelineDto 하나뿐")
	void acCp2_onlyPlanIsPublic() {
		List<Method> methods = publicDeclaredMethods(JourneyEngine.class);

		assertThat(methods).hasSize(1);
		Method plan = methods.get(0);
		assertThat(plan.getName()).isEqualTo("plan");
		assertThat(plan.getParameterTypes()).containsExactly(PlanInputDto.class, TravelTimeMatrix.class);
		assertThat(plan.getReturnType()).isEqualTo(TimelineDto.class);
	}

	@Test
	@DisplayName("AC-CP2: 클래스·생성자에 Spring 어노테이션이 없다")
	void acCp2_noSpringAnnotations() {
		List<Annotation> annotations = new ArrayList<>(Arrays.asList(JourneyEngine.class.getAnnotations()));
		for (Constructor<?> constructor : JourneyEngine.class.getConstructors()) {
			annotations.addAll(Arrays.asList(constructor.getAnnotations()));
		}

		assertThat(annotations).extracting(annotation -> annotation.annotationType().getName())
				.noneMatch(name -> name.startsWith(SPRING_PACKAGE));
	}

	// ---- AC-CP3 ----

	@ParameterizedTest(name = "AC-CP3: OrchestrationConfig 와 같은 2인자 생성으로 Fake {0} 후보를 계획하면 3슬롯")
	@EnumSource(ParkName.class)
	void acCp3_fakeCandidatesPlanThreeSlotsWithTwoArgConstructor(ParkName park) {
		List<PlaceCandidateDto> candidates = new FakeCandidateSearch()
				.search(SessionConditionFixtures.withRegion(park))
				.candidates();
		TravelTimeMatrix matrix = new FakeTravelTimeService().buildMatrix(O, candidates, TransportType.PRIVATE_CAR);
		JourneyEngine engine = new JourneyEngine(
				new FakeRatingWeightProvider(), new StayTimePolicy(StayTimeProperties.defaults()));

		TimelineDto timeline = engine.plan(inputWith(candidates, START, at("20:00"), null, null), matrix);

		assertThat(timeline.slots()).hasSize(3);
		assertThat(timeline.slots()).extracting(slot -> slot.category()).containsExactly(
				PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING);
	}

	// ---- AC-CP4 ----

	@Test
	@DisplayName("AC-CP4: StayTimePolicy 의 공개 시그니처가 그대로다 (생성자·stayMinOf·minimumStayMinOf)")
	void acCp4_stayTimePolicySignatureIsUnchanged() throws NoSuchMethodException {
		assertThat(StayTimePolicy.class.getConstructors()).hasSize(1);
		assertThat(StayTimePolicy.class.getConstructor(StayTimeProperties.class)).isNotNull();
		assertThat(publicDeclaredMethods(StayTimePolicy.class))
				.extracting(Method::getName, method -> List.of(method.getParameterTypes()), Method::getReturnType)
				.containsExactlyInAnyOrder(
						tuple("stayMinOf", List.of(PlaceCandidateDto.class), int.class),
						tuple("minimumStayMinOf", List.of(PlaceCategory.class), int.class));
	}

	@Test
	@DisplayName("AC-CP4: StayTimeProperties 의 공개 시그니처가 그대로다 (정식 생성자·접근자 2개·defaults())")
	void acCp4_stayTimePropertiesSignatureIsUnchanged() throws NoSuchMethodException {
		assertThat(StayTimeProperties.class.getConstructor(Map.class, Map.class)).isNotNull();
		assertThat(StayTimeProperties.class.getMethod("defaultMinutes").getReturnType()).isEqualTo(Map.class);
		assertThat(StayTimeProperties.class.getMethod("minimumMinutes").getReturnType()).isEqualTo(Map.class);
		Method defaults = StayTimeProperties.class.getMethod("defaults");
		assertThat(Modifier.isStatic(defaults.getModifiers())).isTrue();
		assertThat(defaults.getReturnType()).isEqualTo(StayTimeProperties.class);
	}

	@Test
	@DisplayName("AC-CP4: JourneyEngineConfig 는 본문이 없는 public 클래스다 (선언된 public 메서드 없음)")
	void acCp4_journeyEngineConfigHasNoPublicMethods() {
		assertThat(Modifier.isPublic(JourneyEngineConfig.class.getModifiers())).isTrue();
		assertThat(publicDeclaredMethods(JourneyEngineConfig.class)).isEmpty();
	}
}
