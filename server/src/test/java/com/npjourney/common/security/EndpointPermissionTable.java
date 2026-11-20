package com.npjourney.common.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.common.exception.ErrorCode;
import com.npjourney.record.support.PhotoImages;
import com.npjourney.session.support.SessionFixtures;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 전 API 권한 표(AC-MG-W1~W8, Handoff 6.5·부록 B)의 단일 출처. 컨트롤러 엔드포인트 하나가 한 행이고 키는
 * {@code "METHOD /path"} 다. 행은 (a) 무토큰 (b) 위조·만료 토큰 (c) 타인 토큰 (d) 존재하지 않는 대상 (e) 본인 정상의
 * 기대와, 그 요청을 만드는 방법을 가진다. "해당 없음" 칸은 사유 문자열을 반드시 가진다(W8).
 *
 * <p>새 엔드포인트를 추가하면 {@link EndpointPermissionIntegrationTest} 의 열거 가드가 실패하고 여기에 행을 더해야 한다.
 */
final class EndpointPermissionTable {

	private static final String API = "/api/v1";
	private static final String JOURNEYS = API + "/journeys";
	private static final String USERS = API + "/users";
	private static final String SESSIONS = API + "/sessions";
	private static final String PHOTOS = API + "/photos";
	private static final String PLACES = API + "/places";
	/** 날씨(WTH) 행 키. W7 이 본인 정상 전에 예보 한 건을 준비한다(fake 날씨는 항상 비어 data=null 이 된다). */
	static final String WEATHER_KEY = "GET /api/v1/weather";
	private static final String MALFORMED_ID = "abc";
	/** 성공 응답 data 가 null 인 엔드포인트(EVT-01). W7 이 data 존재 대신 null 을 확인한다. */
	static final String EVENTS_KEY = "POST /api/v1/events";
	private static final long MISSING_THEME_ID = 999_999_999L;
	private static final long MISSING_POI_ID = 987_654_321_014L;
	private static final long MISSING_ITEM_ID = 987_654_321_012L;
	private static final long MISSING_PHOTO_ID = 987_654_321_013L;
	/** PHO-01 본인 정상(201)용 8×8 PNG. */
	private static final byte[] UPLOAD_PNG = PhotoImages.png();
	private static final String VALID_REPLAN_BODY = "{\"reasonCodes\":[\"DELAY\"],\"currentTime\":\"2026-10-17T09:00:00+09:00\","
			+ "\"currentLat\":35.8123,\"currentLng\":127.1456}";

	private EndpointPermissionTable() {
	}

	// ---- 타입 ----

	/** 공개 구분(PublicEndpoints 와 대조한다, W2). */
	enum Access {
		PUBLIC_TOKEN_IGNORED, PUBLIC_TOKEN_OPTIONAL, AUTHENTICATED;

		boolean isPublic() {
			return this != AUTHENTICATED;
		}
	}

	/** 요청에 붙일 토큰의 주인. */
	enum Actor {
		NONE, OWNER, STRANGER, STRANGER_MEMBER, GHOST
	}

	/** 요청 형태: 정상 / 형식 오류(경로 UUID 가 아님·본문 검증 실패). 형식 오류도 401 이 먼저여야 한다. */
	enum Shape {
		VALID, MALFORMED
	}

	/** 기대 응답 한 칸. status 는 HTTP 상태, code 가 null 이면 성공 응답이다. */
	record Expect(int status, ErrorCode code, boolean defaultMessage, String notApplicableReason) {

		static Expect ok(int status) {
			return new Expect(status, null, false, null);
		}

		/** 오류 응답. 401·403 은 내부 사유를 노출하지 않도록 ErrorCode 기본 메시지여야 한다. */
		static Expect error(ErrorCode code) {
			boolean fixedMessage = code == ErrorCode.UNAUTHORIZED || code == ErrorCode.FORBIDDEN;
			return new Expect(code.status().value(), code, fixedMessage, null);
		}

		/** 코드는 같지만 사람에게 보여 줄 전용 문구를 쓰는 오류(예: 이미 회원으로 로그인된 상태). */
		static Expect errorWithOwnMessage(ErrorCode code) {
			return new Expect(code.status().value(), code, false, null);
		}

		static Expect na(String reason) {
			return new Expect(0, null, false, reason);
		}

		boolean applicable() {
			return notApplicableReason == null;
		}

		boolean isSuccess() {
			return applicable() && code == null;
		}
	}

	/** 요청 한 건을 만들 때 쓰는 대상 값. 모두 문자열이라 경로·본문에 그대로 쓴다. */
	record Ctx(String userId, String sessionId, String createSessionId, String journeyId, String itemId,
			String photoId, long themeId, long poiId, String loginId, String password) {

		/** 존재하지 않는 userId·sessionId·journeyId·photoId·themeId·poiId 로 바꾼 값(항목 id 는 그대로). */
		Ctx withMissingPrimaryTarget() {
			return new Ctx(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString(),
					UUID.randomUUID().toString(), itemId, Long.toString(MISSING_PHOTO_ID), MISSING_THEME_ID, MISSING_POI_ID,
					loginId, password);
		}

		/** Journey 는 그대로, 항목 id 만 존재하지 않는 값으로 바꾼다. */
		Ctx withMissingItem() {
			return new Ctx(userId, sessionId, createSessionId, journeyId, Long.toString(MISSING_ITEM_ID), photoId,
					themeId, poiId, loginId, password);
		}

		/** 같은 값에서 항목 id 만 바꾼다(다른 Journey 의 항목을 끼워 넣는 용). */
		Ctx withItemId(String otherItemId) {
			return new Ctx(userId, sessionId, createSessionId, journeyId, otherItemId, photoId, themeId, poiId,
					loginId, password);
		}

		String freshLoginId() {
			return "p" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
		}

		String journey(Shape shape) {
			return shape == Shape.MALFORMED ? MALFORMED_ID : journeyId;
		}

		String item(Shape shape) {
			return shape == Shape.MALFORMED ? MALFORMED_ID : itemId;
		}

		String photo(Shape shape) {
			return shape == Shape.MALFORMED ? MALFORMED_ID : photoId;
		}

		String poi(Shape shape) {
			return shape == Shape.MALFORMED ? MALFORMED_ID : Long.toString(poiId);
		}
	}

	@FunctionalInterface
	interface RequestFactory {

		MockHttpServletRequestBuilder build(Ctx ctx, Shape shape);
	}

	/** 표의 한 행. toString 은 키라서 파라미터화 테스트 이름이 된다. */
	record Row(String key, Access access, Expect noToken, Expect forgedToken, Expect otherUser, List<Actor> otherActors,
			Expect missingTarget, Actor missingActor, Expect missingItem, Expect self, RequestFactory request) {

		@Override
		public String toString() {
			return key;
		}

		boolean isPublic() {
			return access.isPublic();
		}

		/** 타인 토큰 칸이 있으면 true(항상 본인이거나 토큰을 무시하는 엔드포인트는 false). */
		boolean hasOwnership() {
			return otherUser.applicable();
		}

		String method() {
			return key.substring(0, key.indexOf(' '));
		}

		String path() {
			return key.substring(key.indexOf(' ') + 1);
		}
	}

	// ---- 행 빌더 ----

	private static final class Builder {

		private final String key;
		private final Access access;
		private Expect noToken;
		private Expect forgedToken = Expect.error(ErrorCode.UNAUTHORIZED);
		private Expect otherUser;
		private List<Actor> otherActors = List.of(Actor.STRANGER, Actor.STRANGER_MEMBER);
		private Expect missingTarget;
		private Actor missingActor = Actor.OWNER;
		private Expect missingItem = Expect.na("항목 경로 변수가 없다");
		private Expect self;

		private Builder(String key, Access access) {
			this.key = key;
			this.access = access;
			this.noToken = access.isPublic() ? null : Expect.error(ErrorCode.UNAUTHORIZED);
		}

		Builder noToken(Expect value) {
			this.noToken = value;
			return this;
		}

		Builder forged(Expect value) {
			this.forgedToken = value;
			return this;
		}

		/** 타인 토큰(게스트·회원 모두) → 403. */
		Builder forbiddenForOthers() {
			this.otherUser = Expect.error(ErrorCode.FORBIDDEN);
			return this;
		}

		Builder other(Expect value, Actor... actors) {
			this.otherUser = value;
			if (actors.length > 0) {
				this.otherActors = List.of(actors);
			}
			return this;
		}

		Builder otherNotApplicable(String reason) {
			this.otherUser = Expect.na(reason);
			this.otherActors = List.of();
			return this;
		}

		Builder missing(ErrorCode code) {
			this.missingTarget = Expect.error(code);
			return this;
		}

		Builder missing(ErrorCode code, Actor actor) {
			this.missingTarget = Expect.error(code);
			this.missingActor = actor;
			return this;
		}

		Builder missingNotApplicable(String reason) {
			this.missingTarget = Expect.na(reason);
			return this;
		}

		Builder missingItem(ErrorCode code) {
			this.missingItem = Expect.error(code);
			return this;
		}

		Builder self(int status) {
			this.self = Expect.ok(status);
			return this;
		}

		Row build(RequestFactory request) {
			return new Row(key, access, noToken, forgedToken, otherUser, otherActors, missingTarget, missingActor,
					missingItem, self, request);
		}
	}

	private static Builder protectedRow(String key) {
		return new Builder(key, Access.AUTHENTICATED);
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
		return request.contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private static String editBody(Ctx ctx, Shape shape) {
		return shape == Shape.MALFORMED ? "{}"
				: "{\"operations\":[{\"type\":\"REMOVE\",\"itemId\":" + ctx.itemId() + "}]}";
	}

	private static String replanBody(Shape shape) {
		return shape == Shape.MALFORMED ? "{}" : VALID_REPLAN_BODY;
	}

	/** 본문의 sessionId·journeyId 가 소유권 대상이다(세션 → Journey 순으로 확인). 형식 오류는 eventType 누락. */
	private static String eventBody(Ctx ctx, Shape shape) {
		return shape == Shape.MALFORMED ? "{}"
				: "{\"eventType\":\"local_poi_viewed\",\"sessionId\":\"" + ctx.sessionId() + "\",\"journeyId\":\""
						+ ctx.journeyId() + "\",\"payload\":{\"poiId\":1234}}";
	}

	/**
	 * PHO-01 multipart. 표의 요청 타입(MockHttpServletRequestBuilder)에 맞추려고 multipart() 빌더 대신 POST 에 file 파트를
	 * 직접 붙인다(StandardServletMultipartResolver 가 getParts() 로 읽는다). 형식 오류는 경로가 UUID 가 아니고 파트도 없다.
	 */
	private static MockHttpServletRequestBuilder photoUpload(Ctx ctx, Shape shape) {
		MockHttpServletRequestBuilder request = post(JOURNEYS + "/" + ctx.journey(shape) + "/photos")
				.contentType(MediaType.MULTIPART_FORM_DATA);
		if (shape == Shape.MALFORMED) {
			return request;
		}
		return request.with(servletRequest -> {
			MockPart part = new MockPart("file", "permission.png", UPLOAD_PNG);
			part.getHeaders().setContentType(MediaType.IMAGE_PNG);
			servletRequest.addPart(part);
			return servletRequest;
		});
	}

	private static String credentials(Ctx ctx, String loginId) {
		return "{\"loginId\":\"" + loginId + "\",\"password\":\"" + ctx.password() + "\"}";
	}

	// ---- 표 (부록 B: 공개 3 + 보호 20 + 여행기 5 = 28행, 사진 4·EVT-01 1 추가, PHO-05 사진 목록 1 · 공개 테마 THM-01·02 2 · 장소 PLC 5 · 날씨 1 추가) ----

	/** 표의 모든 행(정의 순서). 키 중복 검사를 위해 목록으로 둔다. */
	static final List<Row> ROWS = buildRows();

	/** 키 → 행. */
	static final Map<String, Row> TABLE = index(ROWS);

	private static Map<String, Row> index(List<Row> rows) {
		Map<String, Row> byKey = new LinkedHashMap<>();
		rows.forEach(row -> byKey.putIfAbsent(row.key(), row));
		return byKey;
	}

	private static List<Row> buildRows() {
		List<Row> rows = new ArrayList<>();

		// -- 공개 3 (+ THM-01·02 는 아래에 이어서) --
		rows.add(new Builder("POST /api/v1/auth/signup", Access.PUBLIC_TOKEN_OPTIONAL)
				.noToken(Expect.ok(201))
				.other(Expect.errorWithOwnMessage(ErrorCode.FORBIDDEN), Actor.STRANGER_MEMBER)
				.missing(ErrorCode.USER_NOT_FOUND, Actor.GHOST)
				.self(201)
				.build((ctx, shape) -> json(post(API + "/auth/signup"),
						shape == Shape.MALFORMED ? "{}" : credentials(ctx, ctx.freshLoginId()))));
		rows.add(new Builder("POST /api/v1/auth/login", Access.PUBLIC_TOKEN_IGNORED)
				.noToken(Expect.ok(200)).forged(Expect.ok(200))
				.otherNotApplicable("토큰을 읽지 않는다(인가 검사 없음)")
				.missingNotApplicable("대상 리소스가 없다(잘못된 자격은 401 INVALID_CREDENTIALS)")
				.self(200)
				.build((ctx, shape) -> json(post(API + "/auth/login"),
						shape == Shape.MALFORMED ? "{}" : credentials(ctx, ctx.loginId()))));
		rows.add(new Builder("POST /api/v1/users/guest", Access.PUBLIC_TOKEN_IGNORED)
				.noToken(Expect.ok(201)).forged(Expect.ok(201))
				.otherNotApplicable("토큰·본문을 읽지 않는다(인가 검사 없음)")
				.missingNotApplicable("대상 리소스가 없다")
				.self(201)
				.build((ctx, shape) -> post(USERS + "/guest")));

		// -- 공개 테마 THM-01·02 (토큰 무시) --
		rows.add(new Builder("GET /api/v1/themes", Access.PUBLIC_TOKEN_IGNORED)
				.noToken(Expect.ok(200)).forged(Expect.ok(200))
				.otherNotApplicable("공개 목록이라 소유자가 없다")
				.missingNotApplicable("대상 리소스가 없다(테마가 없으면 빈 목록)")
				.self(200)
				.build((ctx, shape) -> shape == Shape.MALFORMED ? get(API + "/themes").param("region", "BOGUS")
						: get(API + "/themes")));
		rows.add(new Builder("GET /api/v1/themes/{themeId}", Access.PUBLIC_TOKEN_IGNORED)
				.noToken(Expect.ok(200)).forged(Expect.ok(200))
				.otherNotApplicable("공개 테마라 소유자가 없다")
				.missing(ErrorCode.THEME_NOT_FOUND)
				.self(200)
				.build((ctx, shape) -> get(API + "/themes/"
						+ (shape == Shape.MALFORMED ? MALFORMED_ID : Long.toString(ctx.themeId())))));

		// -- 공개 장소 상세 PLC (PublicEndpoints GET /api/v1/places/*/*, 토큰 무시) --
		rows.add(new Builder("GET /api/v1/places/{placeType}/{placeRefId}", Access.PUBLIC_TOKEN_IGNORED)
				.noToken(Expect.ok(200)).forged(Expect.ok(200))
				.otherNotApplicable("공개 장소 정보라 소유자가 없다")
				.missing(ErrorCode.PLACE_NOT_FOUND)
				.self(200)
				.build((ctx, shape) -> get(PLACES + "/LOCAL_POI/" + ctx.poi(shape))));

		// -- 인증 필요 20 --
		rows.add(protectedRow("GET /api/v1/auth/me")
				.otherNotApplicable("항상 토큰 사용자 본인의 정보")
				.missing(ErrorCode.USER_NOT_FOUND, Actor.GHOST)
				.self(200)
				.build((ctx, shape) -> get(API + "/auth/me")));
		rows.add(protectedRow("GET /api/v1/users/{userId}/profile")
				.forbiddenForOthers().missing(ErrorCode.USER_NOT_FOUND).self(200)
				.build((ctx, shape) -> get(USERS + "/" + ctx.userId() + "/profile")));
		rows.add(protectedRow("PUT /api/v1/users/{userId}/profile")
				.forbiddenForOthers().missing(ErrorCode.USER_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(put(USERS + "/" + ctx.userId() + "/profile"),
						shape == Shape.MALFORMED ? "{\"mobilityPref\":\"BOGUS\"}"
								: "{\"staminaLevel\":\"LIGHT\",\"travelStyle\":\"힐링\",\"foodPref\":\"한식\","
										+ "\"mobilityPref\":\"PUBLIC_TRANSPORT\",\"interests\":\"역사\"}")));
		rows.add(protectedRow("GET /api/v1/users/{userId}/prefill")
				.forbiddenForOthers().missing(ErrorCode.USER_NOT_FOUND).self(200)
				.build((ctx, shape) -> get(USERS + "/" + ctx.userId() + "/prefill")));
		rows.add(protectedRow("POST /api/v1/sessions")
				.otherNotApplicable("세션은 항상 토큰 사용자 소유로 만들어진다")
				.missing(ErrorCode.THEME_NOT_FOUND).self(201)
				.build((ctx, shape) -> json(post(SESSIONS),
						shape == Shape.MALFORMED ? "{}" : SessionFixtures.contractCreateBody(ctx.themeId()))));
		rows.add(protectedRow("POST /api/v1/sessions/extract")
				.forbiddenForOthers().missing(ErrorCode.SESSION_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(post(SESSIONS + "/extract"),
						shape == Shape.MALFORMED ? "{}"
								: "{\"sessionId\":\"" + ctx.sessionId() + "\",\"quickAnswers\":[\"PHOTO_FOCUS\"]}")));
		rows.add(protectedRow("GET /api/v1/sessions/{sessionId}")
				.forbiddenForOthers().missing(ErrorCode.SESSION_NOT_FOUND).self(200)
				.build((ctx, shape) -> get(SESSIONS + "/" + ctx.sessionId())));
		rows.add(protectedRow("POST /api/v1/journeys")
				.forbiddenForOthers().missing(ErrorCode.SESSION_NOT_FOUND).self(201)
				.build((ctx, shape) -> json(post(JOURNEYS),
						shape == Shape.MALFORMED ? "{}" : "{\"sessionId\":\"" + ctx.createSessionId() + "\"}")));
		rows.add(protectedRow("GET /api/v1/journeys/{journeyId}")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> get(JOURNEYS + "/" + ctx.journey(shape))));
		rows.add(protectedRow("GET /api/v1/journeys")
				.forbiddenForOthers()
				.missingNotApplicable("존재 검증이 없다(없는 userId 도 소유권 403, 별도 관찰 테스트가 고정한다)")
				.self(200)
				.build((ctx, shape) -> {
					MockHttpServletRequestBuilder request = get(JOURNEYS).param("userId", ctx.userId());
					return shape == Shape.MALFORMED ? request.param("status", "BOGUS") : request;
				}));
		rows.add(protectedRow("PATCH /api/v1/journeys/{journeyId}/status")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(patch(JOURNEYS + "/" + ctx.journey(shape) + "/status"),
						shape == Shape.MALFORMED ? "{\"status\":\"DONE\"}" : "{\"status\":\"IN_PROGRESS\"}")));
		rows.add(protectedRow("PUT /api/v1/journeys/{journeyId}/memo")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(put(JOURNEYS + "/" + ctx.journey(shape) + "/memo"),
						shape == Shape.MALFORMED ? "not-json" : "{\"memo\":\"권한 표 메모\"}")));
		rows.add(protectedRow("POST /api/v1/journeys/{journeyId}/edit/preview")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(post(JOURNEYS + "/" + ctx.journey(shape) + "/edit/preview"),
						editBody(ctx, shape))));
		rows.add(protectedRow("POST /api/v1/journeys/{journeyId}/edit/apply")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(post(JOURNEYS + "/" + ctx.journey(shape) + "/edit/apply"),
						editBody(ctx, shape))));
		rows.add(protectedRow("POST /api/v1/journeys/{journeyId}/replan")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(post(JOURNEYS + "/" + ctx.journey(shape) + "/replan"), replanBody(shape))));
		rows.add(protectedRow("POST /api/v1/journeys/{journeyId}/replan/confirm")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(post(JOURNEYS + "/" + ctx.journey(shape) + "/replan/confirm"),
						replanBody(shape))));
		rows.add(protectedRow("GET /api/v1/journeys/{journeyId}/items/{itemId}/candidates")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).missingItem(ErrorCode.JOURNEY_ITEM_NOT_FOUND)
				.self(200)
				.build((ctx, shape) -> get(JOURNEYS + "/" + ctx.journey(shape) + "/items/" + ctx.item(shape)
						+ "/candidates")));
		rows.add(protectedRow("PATCH /api/v1/journeys/{journeyId}/items/{itemId}/complete")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).missingItem(ErrorCode.JOURNEY_ITEM_NOT_FOUND)
				.self(200)
				.build((ctx, shape) -> patch(JOURNEYS + "/" + ctx.journey(shape) + "/items/" + ctx.item(shape)
						+ "/complete")));
		rows.add(protectedRow("PATCH /api/v1/journeys/{journeyId}/items/{itemId}/uncomplete")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).missingItem(ErrorCode.JOURNEY_ITEM_NOT_FOUND)
				.self(200)
				.build((ctx, shape) -> patch(JOURNEYS + "/" + ctx.journey(shape) + "/items/" + ctx.item(shape)
						+ "/uncomplete")));
		rows.add(protectedRow("GET /api/v1/journeys/{journeyId}/live")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> get(JOURNEYS + "/" + ctx.journey(shape) + "/live")));
		rows.add(protectedRow("POST /api/v1/journeys/{journeyId}/photos")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(201)
				.build(EndpointPermissionTable::photoUpload));
		rows.add(protectedRow("GET /api/v1/journeys/{journeyId}/photos")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> get(JOURNEYS + "/" + ctx.journey(shape) + "/photos")));
		rows.add(protectedRow("POST /api/v1/journeys/{journeyId}/photos/auto-match")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> post(JOURNEYS + "/" + ctx.journey(shape) + "/photos/auto-match")));
		rows.add(protectedRow("PUT /api/v1/photos/{photoId}/match")
				.forbiddenForOthers().missing(ErrorCode.PHOTO_NOT_FOUND).missingItem(ErrorCode.JOURNEY_ITEM_NOT_FOUND)
				.self(200)
				.build((ctx, shape) -> json(put(PHOTOS + "/" + ctx.photo(shape) + "/match"),
						shape == Shape.MALFORMED ? "{}" : "{\"journeyItemId\":" + ctx.itemId() + "}")));
		rows.add(protectedRow("PATCH /api/v1/photos/{photoId}/memo")
				.forbiddenForOthers().missing(ErrorCode.PHOTO_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(patch(PHOTOS + "/" + ctx.photo(shape) + "/memo"),
						shape == Shape.MALFORMED ? "not-json" : "{\"memo\":\"권한 표 메모\"}")));

		// -- 장소·날씨 (place·weather 컨트롤러, PublicEndpoints 에 없어서 인증 필요) --
		rows.add(protectedRow("GET /api/v1/places/search")
				.otherNotApplicable("검색어만 받고 사용자 소유 리소스가 없다")
				.missingNotApplicable("대상 리소스가 없다(외부 검색이 꺼져 있으면 NOT_CONFIGURED 빈 결과)")
				.self(200)
				.build((ctx, shape) -> shape == Shape.MALFORMED ? get(PLACES + "/search")
						: get(PLACES + "/search").param("query", "내장산")));
		rows.add(protectedRow("GET /api/v1/places/map")
				.otherNotApplicable("공개 장소 데이터라 소유자가 없다")
				.missingNotApplicable("대상 리소스가 없다(조건에 맞는 장소가 없으면 빈 페이지)")
				.self(200)
				.build((ctx, shape) -> shape == Shape.MALFORMED ? get(PLACES + "/map")
						: get(PLACES + "/map").param("region", "JEONGEUP").param("size", "5")));
		rows.add(protectedRow("GET /api/v1/places/local")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> get(PLACES + "/local").param("journeyId", ctx.journey(shape))));
		rows.add(protectedRow("GET /api/v1/places/LOCAL_POI/{poiId}/enrichment")
				.otherNotApplicable("공개 장소 정보라 소유자가 없다")
				.missing(ErrorCode.PLACE_NOT_FOUND)
				.self(200)
				.build((ctx, shape) -> get(PLACES + "/LOCAL_POI/" + ctx.poi(shape) + "/enrichment")));
		rows.add(protectedRow(WEATHER_KEY)
				.otherNotApplicable("좌표만 받고 사용자 소유 리소스가 없다")
				.missingNotApplicable("대상 리소스가 없다(예보가 없으면 data=null)")
				.self(200)
				.build((ctx, shape) -> shape == Shape.MALFORMED ? get(API + "/weather")
						: get(API + "/weather").param("lat", "35.49").param("lng", "126.88")));

		// -- 여행기 STY-01~05 (story Handoff 2.1·5장). GET /story/context 는 제거됐다(ADR-0309) — 행을 두지 않는다.
		rows.add(protectedRow("POST /api/v1/journeys/{journeyId}/story")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(201)
				.build((ctx, shape) -> post(JOURNEYS + "/" + ctx.journey(shape) + "/story")));
		rows.add(protectedRow("GET /api/v1/journeys/{journeyId}/story")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> get(JOURNEYS + "/" + ctx.journey(shape) + "/story")));
		rows.add(protectedRow("PUT /api/v1/journeys/{journeyId}/story")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(put(JOURNEYS + "/" + ctx.journey(shape) + "/story"),
						shape == Shape.MALFORMED ? "{}" : "{\"content\":\"권한 표 여행기 수정 본문\"}")));
		rows.add(protectedRow("PUT /api/v1/journeys/{journeyId}/story/rating")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(put(JOURNEYS + "/" + ctx.journey(shape) + "/story/rating"),
						shape == Shape.MALFORMED ? "{\"rating\":0}" : "{\"rating\":5,\"reuseIntent\":true}")));
		rows.add(protectedRow("PUT /api/v1/journeys/{journeyId}/story/diary")
				.forbiddenForOthers().missing(ErrorCode.JOURNEY_NOT_FOUND).self(200)
				.build((ctx, shape) -> json(put(JOURNEYS + "/" + ctx.journey(shape) + "/story/diary"),
						shape == Shape.MALFORMED ? "not-json" : "{\"diaryContent\":\"권한 표 일기\"}")));

		// -- 행동 로그 EVT-01 (event Handoff 5장)
		rows.add(protectedRow(EVENTS_KEY)
				.forbiddenForOthers().missing(ErrorCode.SESSION_NOT_FOUND).self(201)
				.build((ctx, shape) -> json(post(API + "/events"), eventBody(ctx, shape))));

		return List.copyOf(rows);
	}
}
