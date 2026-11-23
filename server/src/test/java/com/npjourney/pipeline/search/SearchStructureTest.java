package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.session.entity.SessionCondition;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Profile;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * search 구조·빈 등록·의존 경계(AC-H1~H4). 리플렉션 + 소스 텍스트 스캔. Gradle 테스트 작업 디렉터리는 server/ 이다.
 */
@DisplayName("search 구조 · 의존 경계 (리플렉션 + 소스 스캔)")
class SearchStructureTest {

	private static final Path SEARCH = Path.of("src/main/java/com/npjourney/pipeline/search");
	private static final Set<String> SEARCH_FILES = Set.of("CandidateSearchService.java",
			"CourseCandidateRepository.java", "PoiCandidateRepository.java", "CandidateScorer.java",
			"CompanionMatcher.java", "TagTokens.java", "PlaceCandidateMapper.java", "BoundingBox.java",
			"SearchAnchors.java", "DbPlaceResolver.java", "PoiSuitability.java");
	private static final String PROJECT_PACKAGE = "com.npjourney.";
	private static final Set<String> ALLOWED_REPOSITORY_IMPORTS = Set.of(
			"import com.npjourney.theme.repository.ThemeCardRepository;");
	private static final Set<String> ALLOWED_ENTITY_IMPORTS = Set.of(
			"import com.npjourney.place.entity.NationalParkCourse;",
			"import com.npjourney.place.entity.LocalPoi;",
			"import com.npjourney.session.entity.SessionCondition;",
			"import com.npjourney.theme.entity.ThemeCard;");
	private static final List<String> FORBIDDEN_TEXT = List.of("getUser()", "getTheme()", "nativeQuery", "createQuery(");
	private static final Pattern QUERY_BLOCK = Pattern.compile("@Query\\(\\s*\"\"\"(.*?)\"\"\"", Pattern.DOTALL);
	private static final Pattern LIKE_KEYWORD = Pattern.compile("\\blike\\b");

	private static List<Path> sources() throws IOException {
		try (Stream<Path> files = Files.list(SEARCH)) {
			return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
		}
	}

	private static List<String> projectImports() throws IOException {
		List<String> imports = new ArrayList<>();
		for (Path file : sources()) {
			Files.readAllLines(file).stream()
					.map(String::strip)
					.filter(line -> line.startsWith("import ") && line.contains(PROJECT_PACKAGE))
					.forEach(imports::add);
		}
		return imports;
	}

	// ---- AC-H1 ----

	@Test
	@DisplayName("AC-H1 CandidateSearchService 는 @Service @Profile(\"!fake\") 이고 CandidateSearch 를 구현한다")
	void serviceIsNonFakeBean() {
		Profile profile = CandidateSearchService.class.getAnnotation(Profile.class);

		assertThat(CandidateSearchService.class.isAnnotationPresent(Service.class)).isTrue();
		assertThat(profile).isNotNull();
		assertThat(profile.value()).containsExactly("!fake");
		assertThat(CandidateSearch.class).isAssignableFrom(CandidateSearchService.class);
	}

	// ---- AC-H2 ----

	@Test
	@DisplayName("AC-H2 search 메서드만 @Transactional(readOnly = true) 이고 클래스 레벨 @Transactional 은 없다")
	void searchIsReadOnlyTransactional() throws NoSuchMethodException {
		Method search = CandidateSearchService.class.getMethod("search", SessionCondition.class);
		Transactional transactional = search.getAnnotation(Transactional.class);

		assertThat(transactional).isNotNull();
		assertThat(transactional.readOnly()).isTrue();
		assertThat(CandidateSearchService.class.isAnnotationPresent(Transactional.class)).isFalse();
	}

	// ---- AC-H3 ----

	@Test
	@DisplayName("AC-H3 pipeline/search 소스는 정확히 10개이고 하위 디렉터리가 없다")
	void exactlyTenSourcesWithoutSubpackages() throws IOException {
		List<String> names = sources().stream().map(path -> path.getFileName().toString()).toList();
		List<Path> directories;
		try (Stream<Path> entries = Files.list(SEARCH)) {
			directories = entries.filter(Files::isDirectory).toList();
		}

		assertThat(names).containsExactlyInAnyOrderElementsOf(SEARCH_FILES);
		assertThat(directories).isEmpty();
	}

	@ParameterizedTest(name = "AC-H3 금지 의존 없음: {0}")
	@ValueSource(strings = {"pipeline.fake", "pipeline.orchestration", "pipeline.engine", "place.repository",
			"com.npjourney.journey.", "com.npjourney.user."})
	@DisplayName("AC-H3 금지된 패키지를 import 하지 않는다")
	void noForbiddenImports(String forbidden) throws IOException {
		assertThat(projectImports()).noneMatch(line -> line.contains(forbidden));
	}

	@Test
	@DisplayName("AC-H3 프로젝트 .repository. import 는 ThemeCardRepository 하나뿐이다")
	void onlyThemeCardRepositoryImported() throws IOException {
		assertThat(projectImports()).filteredOn(line -> line.contains(".repository."))
				.allMatch(ALLOWED_REPOSITORY_IMPORTS::contains);
	}

	@Test
	@DisplayName("AC-H3 .entity. import 는 NationalParkCourse·LocalPoi·SessionCondition(·ThemeCard)만이다")
	void onlyAllowedEntityImports() throws IOException {
		assertThat(projectImports()).filteredOn(line -> line.contains(".entity."))
				.allMatch(ALLOWED_ENTITY_IMPORTS::contains);
	}

	@Test
	@DisplayName("AC-H3 소스에 getUser()·getTheme()·nativeQuery·createQuery( 가 없다")
	void noForbiddenText() throws IOException {
		for (Path file : sources()) {
			String text = Files.readString(file);
			assertThat(FORBIDDEN_TEXT).as(file.getFileName().toString()).noneMatch(text::contains);
		}
	}

	@ParameterizedTest(name = "AC-H3 {0} 의 @Query 는 LIKE·문자열 결합이 없다")
	@ValueSource(strings = {"CourseCandidateRepository.java", "PoiCandidateRepository.java"})
	@DisplayName("AC-H3 저장소 @Query 에 like 와 + 결합이 없다")
	void queriesUseOnlyNamedParameters(String fileName) throws IOException {
		Matcher matcher = QUERY_BLOCK.matcher(Files.readString(SEARCH.resolve(fileName)));
		List<String> queries = new ArrayList<>();
		while (matcher.find()) {
			queries.add(matcher.group(1));
		}

		assertThat(queries).as("@Query 텍스트 블록을 찾아야 한다(빈 스캔 방지)").isNotEmpty();
		assertThat(queries).allSatisfy(query -> {
			assertThat(LIKE_KEYWORD.matcher(query.toLowerCase(Locale.ROOT)).find()).isFalse();
			assertThat(query).doesNotContain("+");
		});
	}

	// ---- AC-H4 ----

	@ParameterizedTest(name = "AC-H4 {0} 는 읽기 전용 저장소다")
	@ValueSource(classes = {CourseCandidateRepository.class, PoiCandidateRepository.class})
	@DisplayName("AC-H4 신규 저장소는 Repository 를 상속하고 CrudRepository 가 아니다")
	void repositoriesAreReadOnly(Class<?> repository) {
		assertThat(Repository.class).isAssignableFrom(repository);
		assertThat(CrudRepository.class.isAssignableFrom(repository)).isFalse();
	}
}
