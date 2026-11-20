package com.npjourney.common.security;

import static com.npjourney.common.security.EndpointPermissionTable.ROWS;
import static com.npjourney.common.security.EndpointPermissionTable.TABLE;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.EndpointGuard.Difference;
import com.npjourney.common.security.EndpointPermissionTable.Access;
import com.npjourney.common.security.EndpointPermissionTable.Ctx;
import com.npjourney.common.security.EndpointPermissionTable.Expect;
import com.npjourney.common.security.EndpointPermissionTable.Row;
import com.npjourney.common.security.EndpointPermissionTable.Shape;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;

/**
 * 권한 표 자체의 무결성(AC-MG-W8)과 열거 가드의 비교 로직(AC-MG-W1 가드 동작 증명). Spring 컨텍스트 없이 돈다.
 * 표의 요청 팩토리가 키와 같은 메서드·경로로 요청을 만드는지도 여기서 확인한다.
 */
@DisplayName("권한 표 무결성·열거 가드 비교 (Spring 없음)")
class EndpointPermissionTableTest {

	private static final Set<String> PUBLIC_KEYS = Set.of("POST /api/v1/auth/signup", "POST /api/v1/auth/login",
			"POST /api/v1/users/guest", "GET /api/v1/themes", "GET /api/v1/themes/{themeId}",
			"GET /api/v1/places/{placeType}/{placeRefId}");
	private static final Set<Integer> SUCCESS_STATUSES = Set.of(200, 201);
	private static final Ctx SAMPLE = new Ctx("user-1", "session-1", "session-2", "journey-1", "77", "88", 5L, 6L, "login1",
			"Passw0rd!");

	static Stream<Row> rows() {
		return ROWS.stream();
	}

	static Stream<String> keys() {
		return TABLE.keySet().stream();
	}

	private static List<Expect> cellsOf(Row row) {
		return List.of(row.noToken(), row.forgedToken(), row.otherUser(), row.missingTarget(), row.missingItem(),
				row.self());
	}

	// ---- W8 표 무결성 ----

	@Test
	@DisplayName("AC-MG-W8 키 중복이 없다")
	void keysAreUnique() {
		Set<String> seen = new HashSet<>();
		List<String> duplicates = ROWS.stream().map(Row::key).filter(key -> !seen.add(key)).toList();

		assertThat(duplicates).isEmpty();
		assertThat(TABLE).hasSameSizeAs(ROWS);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("rows")
	@DisplayName("AC-MG-W8 행의 모든 칸이 채워져 있고 \"해당 없음\" 칸은 사유 문자열이 있다")
	void everyCellIsFilled(Row row) {
		assertThat(row.access()).isNotNull();
		assertThat(row.otherActors()).isNotNull();
		assertThat(row.missingActor()).isNotNull();
		assertThat(row.request()).isNotNull();
		for (Expect cell : cellsOf(row)) {
			assertThat(cell).as("%s 의 빈 칸", row.key()).isNotNull();
			if (cell.applicable()) {
				assertThat(cell.status()).as("%s 상태", row.key()).isPositive();
				assertThat(cell.isSuccess() ? SUCCESS_STATUSES.contains(cell.status()) : cell.code() != null).isTrue();
			}
			else {
				assertThat(cell.notApplicableReason()).as("%s 의 해당 없음 사유", row.key()).isNotBlank();
			}
		}
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("rows")
	@DisplayName("AC-MG-W8 오류 칸의 상태는 ErrorCode 상수의 HTTP 상태와 같고, 401/403/404 칸은 각각 UNAUTHORIZED/FORBIDDEN/*_NOT_FOUND 상수다")
	void errorCellsUseErrorCodeConstants(Row row) {
		for (Expect cell : cellsOf(row)) {
			if (cell.applicable() && !cell.isSuccess()) {
				assertThat(cell.status()).as(row.key()).isEqualTo(cell.code().status().value());
			}
		}
		assertThat(row.forgedToken().isSuccess() || row.forgedToken().code() == ErrorCode.UNAUTHORIZED).isTrue();
		if (!row.isPublic()) {
			assertThat(row.noToken().code()).isEqualTo(ErrorCode.UNAUTHORIZED);
			assertThat(row.forgedToken().code()).isEqualTo(ErrorCode.UNAUTHORIZED);
		}
		if (row.otherUser().applicable()) {
			assertThat(row.otherUser().code()).isEqualTo(ErrorCode.FORBIDDEN);
		}
		for (Expect notFound : List.of(row.missingTarget(), row.missingItem())) {
			if (notFound.applicable()) {
				assertThat(notFound.status()).as(row.key()).isEqualTo(404);
				assertThat(notFound.code().name()).endsWith("_NOT_FOUND");
			}
		}
		assertThat(SUCCESS_STATUSES).contains(row.self().status());
	}

	@Test
	@DisplayName("AC-MG-W8 공개 행은 정확히 signup·login·guest 세 개와 THM-01·02 테마 조회 두 개, 장소 상세 한 개이고, 공개 행의 무토큰 칸은 성공이다")
	void publicRowsAreExactlyTheThreeAuthEntryPoints() {
		Set<String> publicKeys = ROWS.stream().filter(Row::isPublic).map(Row::key).collect(Collectors.toSet());

		assertThat(publicKeys).isEqualTo(PUBLIC_KEYS);
		ROWS.stream().filter(Row::isPublic).forEach(row -> assertThat(row.noToken().isSuccess()).as(row.key()).isTrue());
		assertThat(TABLE.get("POST /api/v1/auth/signup").access()).isEqualTo(Access.PUBLIC_TOKEN_OPTIONAL);
		assertThat(TABLE.get("POST /api/v1/auth/login").access()).isEqualTo(Access.PUBLIC_TOKEN_IGNORED);
		assertThat(TABLE.get("POST /api/v1/users/guest").access()).isEqualTo(Access.PUBLIC_TOKEN_IGNORED);
	}

	@Test
	@DisplayName("AC-MG-W8 토큰을 무시하는 공개 행은 위조 토큰에도 성공이고, signup 은 위조 토큰이면 401 이다")
	void forgedTokenRulesForPublicRows() {
		assertThat(TABLE.get("POST /api/v1/auth/login").forgedToken().isSuccess()).isTrue();
		assertThat(TABLE.get("POST /api/v1/users/guest").forgedToken().isSuccess()).isTrue();
		assertThat(TABLE.get("POST /api/v1/auth/signup").forgedToken().code()).isEqualTo(ErrorCode.UNAUTHORIZED);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("rows")
	@DisplayName("AC-MG-W8 요청 팩토리가 키와 같은 HTTP 메서드·경로로 요청을 만든다(정상·형식 오류 모두)")
	void requestFactoryMatchesTheKey(Row row) {
		String pathRegex = row.path().replaceAll("\\{[^/}]+}", "[^/]+");

		for (Shape shape : Shape.values()) {
			MockHttpServletRequest request = row.request().build(SAMPLE, shape).buildRequest(new MockServletContext());

			assertThat(request.getMethod()).as("%s %s", row.key(), shape).isEqualTo(row.method());
			assertThat(request.getRequestURI()).as("%s %s", row.key(), shape).matches(pathRegex);
		}
	}

	@Test
	@DisplayName("AC-MG-W8 키는 \"METHOD /api/v1/…\" 형식이다")
	void keysFollowTheMethodAndPathFormat() {
		assertThat(TABLE.keySet()).allMatch(key -> key.matches("^(GET|POST|PUT|PATCH|DELETE) /api/v1/\\S+$"));
	}

	// ---- W1 가드 비교 로직 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("keys")
	@DisplayName("AC-MG-W1 가드 동작 증명: 표에서 한 행을 빼면 비교가 그 키를 \"표에 없는 엔드포인트\"로 보고한다(23행 각각)")
	void removingAnyRowIsDetected(String removedKey) {
		Set<String> enumerated = TABLE.keySet();
		Set<String> tableWithoutOne = TABLE.keySet().stream().filter(key -> !key.equals(removedKey))
				.collect(Collectors.toSet());

		Difference difference = EndpointGuard.compare(enumerated, tableWithoutOne);

		assertThat(difference.isEmpty()).isFalse();
		assertThat(difference.notInTable()).containsExactly(removedKey);
		assertThat(difference.notInCode()).isEmpty();
	}

	@Test
	@DisplayName("AC-MG-W1 가드 동작 증명: 코드에 없는 행이 표에 있으면 \"코드에 없는 표 행\"으로 보고한다")
	void extraTableRowIsDetected() {
		Set<String> tableWithGhost = new HashSet<>(TABLE.keySet());
		tableWithGhost.add("GET /api/v1/ghost");

		Difference difference = EndpointGuard.compare(TABLE.keySet(), tableWithGhost);

		assertThat(difference.notInCode()).containsExactly("GET /api/v1/ghost");
		assertThat(difference.notInTable()).isEmpty();
	}

	@Test
	@DisplayName("AC-MG-W1 가드 동작 증명: 코드에 새 엔드포인트가 생기면 표에 없는 엔드포인트로 보고한다")
	void newEndpointInCodeIsDetected() {
		Set<String> enumerated = new HashSet<>(TABLE.keySet());
		enumerated.add("DELETE /api/v1/journeys/{journeyId}");

		Difference difference = EndpointGuard.compare(enumerated, TABLE.keySet());

		assertThat(difference.notInTable()).containsExactly("DELETE /api/v1/journeys/{journeyId}");
	}

	@Test
	@DisplayName("AC-MG-W1 같은 경로라도 HTTP 메서드가 다르면 다른 키다(GET 만 있는 표에 PATCH 가 생기면 보고)")
	void sameLabelWithAnotherMethodIsADifferentKey() {
		Difference difference = EndpointGuard.compare(Set.of("PATCH /api/v1/x", "GET /api/v1/x"),
				Set.of("GET /api/v1/x"));

		assertThat(difference.notInTable()).containsExactly("PATCH /api/v1/x");
	}

	@Test
	@DisplayName("AC-MG-W1 집합이 정확히 같으면 차이가 없다")
	void identicalSetsHaveNoDifference() {
		assertThat(EndpointGuard.compare(TABLE.keySet(), new HashSet<>(TABLE.keySet())).isEmpty()).isTrue();
	}
}
