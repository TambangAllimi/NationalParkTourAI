# Handoff Spec: auth (게스트·회원가입·로그인·JWT 인증)

- **슬라이스:** `auth` (TODO-01 4.5절, 2장 D3) · **작성일:** 2026-10-05 · **작성:** Architect (S1 DESIGN)
- **범위:** USR-01 게스트 발급(토큰 포함), AUTH-01 회원가입·게스트 승격, AUTH-02 로그인, AUTH-03 내 정보, JWT 발급·검증, `SecurityConfig` 교체, `JwtCurrentUserProvider`, `StubCurrentUserProvider` 삭제
- **재설계 아님:** 클래스설계서 v3(CSD), API 설계서 v1.2, `db_schema_v6.sql`, TODO-01 2장의 결정을 발췌하고 v6 차이와 인수 조건을 더했다.
- **문서 우선순위:** v6 결정(TODO-01 2장) > 최신 문서 > 이전 문서. 충돌과 채택 결과는 7.3에 있다.
- **Flyway:** 불필요 (7.4 근거). **ErrorCode 추가:** 불필요 (2.5 확인). **새 의존성:** 없음.

---

## 1. 도메인 용어집

| 용어 | 정의 |
|---|---|
| 게스트 | `app_user.is_guest=true`, `login_id`·`password_hash`가 NULL인 사용자. USR-01이 만든다. `userId`는 UUID 문자열 |
| 회원 | `is_guest=false`이고 `login_id`·`password_hash`가 있는 사용자(DB CHECK `chk_app_user_member_login`). `userId`도 UUID 문자열이고 `loginId`와 별개다 |
| 승격 | 게스트 토큰으로 AUTH-01을 호출해 **같은 `user_id`** 행에 `login_id`·`password_hash`를 채우고 `is_guest=false`로 바꾸는 것(`AppUser.upgradeToMember`). `user_id`가 유지되므로 기존 Journey·세션이 그대로 이어진다 |
| accessToken | 서버가 서명한 JWT(HS256). `Authorization: Bearer {accessToken}` 헤더로 보낸다. 별도 refresh token은 없다 |
| JWT claims | `sub`=userId, `guest`=boolean, `iat`, `exp`. 그 밖의 claim은 넣지 않는다 |
| 공개 경로 | 토큰 없이 호출할 수 있는 경로(2.3 표) |
| 선택적 토큰 경로 | 공개 경로이지만 토큰이 있으면 해석하는 경로. AUTH-01 하나뿐이다 |
| 소유권 검사 | `CurrentUserProvider.assertOwner(ownerUserId)`. 토큰의 `sub`와 리소스 소유자가 다르면 403 `FORBIDDEN` |
| loginId 정규화 | 저장·조회 전에 `toLowerCase(Locale.ROOT)`로 소문자화. UNIQUE 제약이 대소문자를 구분하므로 서비스가 맞춘다 |
| 사용자 열거 | 로그인 응답 차이로 아이디 존재 여부를 알아내는 공격. AUTH-02가 응답·타이밍 모두 같게 만들어 막는다 |

---

## 2. API

공통: Base Path `/api/v1`, JSON UTF-8, 응답은 `ApiResultDto<T>` (`{success, data, error}`), 검증 실패는 400 `INVALID_REQUEST`(422 사용 안 함). 컨트롤러는 엔티티를 반환하지 않고 `XxxResponseDto`(record)만 반환한다.

### 2.1 엔드포인트 요약

| API-ID | Method | Path | 인가 | 요청 | 성공 응답 | 에러 |
|---|---|---|---|---|---|---|
| USR-01 | POST | `/api/v1/users/guest` | 공개(토큰 무시) | 없음(body 없음) | **201** `GuestSessionResponseDto` | (DB 장애 외 없음) |
| AUTH-01 | POST | `/api/v1/auth/signup` | 공개(선택적 토큰) | `AuthSignupRequestDto` | **201** `AuthResponseDto` | 400 `INVALID_REQUEST`, 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `USER_NOT_FOUND`, 409 `DUPLICATE_LOGIN_ID` |
| AUTH-02 | POST | `/api/v1/auth/login` | 공개(토큰 무시) | `AuthLoginRequestDto` | **200** `AuthResponseDto` | 400 `INVALID_REQUEST`, 401 `INVALID_CREDENTIALS` |
| AUTH-03 | GET | `/api/v1/auth/me` | 세션(게스트 허용) = 유효한 토큰 필요 | 없음 | **200** `AuthMeResponseDto` | 401 `UNAUTHORIZED`, 404 `USER_NOT_FOUND` |

경로를 `/auth/*`로 정한 근거: TODO-01 4.5 "신규 API는 `/me` 형태", 사용자 지시(AUTH-01/02/03). 동사형 경로(`signup`, `login`)는 api-design 스킬이 허용하는 "CRUD로 표현되지 않는 동작"에 해당한다. API 설계서 갱신은 8장(통합 요청).

### 2.2 DTO

모두 `record`, JSON 필드명 camelCase, 값이 없는 필드도 `null`로 내려준다(생략 금지).

| DTO | 패키지 | 필드 | 비고 |
|---|---|---|---|
| `GuestSessionResponseDto` | `user/dto` | `userId: String`, `guest: boolean`, `accessToken: String` | CSD 8.1의 `userId` 단일 필드에서 확장(v6) |
| `AuthSignupRequestDto` | `auth/dto` | `loginId: String`, `password: String` | 검증은 2.4. `toString()`에서 `password`를 가린다 |
| `AuthLoginRequestDto` | `auth/dto` | `loginId: String`, `password: String` | `toString()`에서 `password`를 가린다 |
| `AuthResponseDto` | `auth/dto` | `userId: String`, `guest: boolean`, `loginId: String`, `accessToken: String` | AUTH-01·02 공용. `guest`는 항상 false |
| `AuthMeResponseDto` | `auth/dto` | `userId: String`, `guest: boolean`, `loginId: String(게스트는 null)` | `from(AppUser)`. 키 집합이 정확히 이 3개여야 한다 |

응답 어디에도 `password`, `passwordHash` 필드를 만들지 않는다. `AppUser` 엔티티를 직렬화하지 않는다.

### 2.3 인가 등급과 SecurityConfig 규칙

| 인가 등급(API 설계서) | Security 규칙 | 해당 API |
|---|---|---|
| 공개 | `permitAll`. `Authorization` 헤더가 있어도 **읽지 않는다**(만료·위조 토큰이 붙어도 정상 처리) | USR-01(POST `/api/v1/users/guest`), AUTH-02, THM-01·02(GET `/api/v1/themes`, `/api/v1/themes/*`), PLC-02(GET `/api/v1/places/*/*`), `/actuator/health`, `/actuator/health/**` |
| 공개(선택적 토큰) | `permitAll`. 토큰이 있으면 검증한다. **검증 실패면 401** | AUTH-01 |
| 세션(게스트 허용) | `authenticated`. 게스트·회원 토큰 모두 허용 | SES-01·02, EVT-01, AUTH-03 |
| 세션·본인 소유 | `authenticated` + 서비스에서 `assertOwner` | USR-02~04, SES-03, JRN-*, EDT-*, PHO-*, STY-*, PLC-01(GET `/api/v1/places/local`) |
| 관리자 | **`denyAll`**(임시, 인증돼도 403). 관리자 식별 수단이 아직 없다(7.5 미해결) | ADM-01(`/api/v1/admin/**`) |

- 위 표에 없는 모든 경로는 `anyRequest().authenticated()`다. 매칭은 HTTP 메서드까지 포함한다(예: GET `/users/guest`는 공개 규칙에 걸리지 않아 401).
- `PLC-02`는 `/places/*/*`(세그먼트 2개), `PLC-01`은 `/places/local`(1개)이므로 서로 구분된다. 두 경로를 모두 테스트한다.
- 공개 경로 목록은 **한 곳(상수)**에서 정의하고 `permitAll`과 "토큰 무시 목록"이 같은 상수를 쓴다(어긋나면 보안 구멍이 된다).
- 세션은 `STATELESS`, CSRF 비활성(쿠키 인증이 없다), `formLogin`·`httpBasic`·`logout`은 켜지 않는다.
- 401(`AuthenticationEntryPoint`)·403(`AccessDeniedHandler`)은 Spring 기본 본문이 아니라 `ApiResultDto` JSON으로 쓴다. 401 응답에는 `WWW-Authenticate: Bearer` 헤더를 유지한다.
- 만료·위조·형식 오류·헤더 누락은 모두 같은 401 `UNAUTHORIZED`다(원인을 구분해 알려주지 않는다).

### 2.4 엔드포인트 상세

#### USR-01 게스트 발급 `POST /api/v1/users/guest`

- 동작: UUID 문자열로 `AppUser.createGuest(uuid)` 저장 → `JwtTokenProvider.issue(userId, true)` → 반환.
- 성공 201:
```json
{ "success": true,
  "data": { "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3", "guest": true, "accessToken": "<JWT>" },
  "error": null }
```
- 호출마다 새 사용자를 만든다(멱등 아님). 요청 body·`Authorization` 헤더는 사용하지 않는다.

#### AUTH-01 회원가입·게스트 승격 `POST /api/v1/auth/signup`

- 요청: `{ "loginId": "alice01", "password": "Passw0rd!" }`
- 입력 검증(필드별, Bean Validation. 값을 메시지에 되풀이하지 않는다):

| 필드 | 규칙 | 위반 시 |
|---|---|---|
| `loginId` | 필수. 정규식 `^[A-Za-z0-9_]{4,20}$`(영문·숫자·밑줄 4~20자). 앞뒤 공백은 trim하지 않고 거부한다 | 400 `INVALID_REQUEST` |
| `password` | 필수. 정규식 `^(?=.*[A-Za-z])(?=.*\d)[\x21-\x7E]{8,64}$`(공백 없는 ASCII 출력 문자 8~64자, 영문·숫자 각 1자 이상) | 400 `INVALID_REQUEST` |

- 분기(토큰은 `Authorization` 헤더, 서비스는 `sub`만 받고 **DB 상태로 판단**한다. 토큰의 `guest` claim은 판단에 쓰지 않는다):

| 토큰 | DB 상태 | 결과 |
|---|---|---|
| 없음 | - | 새 `userId`(UUID)로 `AppUser.createMember` 저장. 201 |
| 유효 | 사용자 있음, 게스트 | **승격**: 같은 `userId`에 `upgradeToMember(loginId, hash)`. 201, `userId` 동일 |
| 유효 | 사용자 있음, 이미 회원 | 403 `FORBIDDEN`, 메시지 "이미 회원으로 로그인된 상태입니다." 아무것도 바꾸지 않는다 |
| 유효 | 사용자 없음(DB 초기화 등) | 404 `USER_NOT_FOUND`. 신규 회원을 만들지 않는다 |
| 만료·위조·형식 오류 | - | 401 `UNAUTHORIZED`(필터 단계). 신규 회원을 만들지 않는다 |

- 처리 순서: 토큰 검증(401) → 요청 검증(400) → 토큰 사용자 조회(404) → 이미 회원(403) → loginId 중복(409) → BCrypt 해시 → 저장·flush → 토큰 발급.
- 중복: `existsByLoginId(정규화된 loginId)`가 true면 409 `DUPLICATE_LOGIN_ID`. 동시 가입 경쟁으로 UNIQUE 위반(`DataIntegrityViolationException`)이 나면 같은 409로 바꾼다(flush를 서비스 메서드 안에서 해 예외를 잡는다). 승격 실패 시 게스트 상태가 그대로여야 한다.
- 저장: `login_id`는 소문자 정규화 값, `password_hash`는 `BCryptPasswordEncoder`(기본 strength 10) 결과만 저장한다(`{bcrypt}` 접두어 없이 `$2a$10$...`).
- 성공 201: `AuthResponseDto` — `guest=false`, **새로 발급한 토큰**(`guest` claim=false), `loginId`는 정규화된 값.
```json
{ "success": true,
  "data": { "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3", "guest": false, "loginId": "alice01", "accessToken": "<JWT>" },
  "error": null }
```
- 승격 전에 발급된 게스트 토큰은 만료 전까지 유효하다(같은 `userId`라서 소유권이 그대로다). 단, `/auth/me`는 DB 기준이라 `guest=false`를 돌려준다.

#### AUTH-02 로그인 `POST /api/v1/auth/login`

- 요청: `{ "loginId": "Alice01", "password": "Passw0rd!" }`
- 입력 검증: `loginId` 필수·공백 아님·최대 20자, `password` 필수·공백 아님·최대 64자. 형식 규칙(2.4 AUTH-01)은 적용하지 않는다(가입 규칙이 바뀌어도 기존 계정이 로그인할 수 있게, 정책을 노출하지 않게). 위반 시 400.
- 동작: `loginId`를 소문자 정규화 → `findByLoginId` → 비밀번호 `matches`. 일치하면 `issue(userId, false)`로 토큰 발급, 200 `AuthResponseDto`.
- **실패는 구분하지 않는다:** 아이디 없음, 비밀번호 틀림 모두 401 `INVALID_CREDENTIALS`, 같은 메시지·같은 본문. 게스트(`login_id` NULL)는 로그인할 수 없다(아이디 없음과 같다).
- **타이밍 완화:** 아이디가 없을 때도 기동 시 미리 만든 더미 BCrypt 해시에 `matches`를 한 번 수행한 뒤 같은 예외를 던진다.
- 요청에 `Authorization`(게스트 토큰 포함)이 있어도 무시한다. 게스트 데이터를 회원 계정으로 합치지 않는다(새 토큰의 `sub`는 회원의 `userId`).

#### AUTH-03 내 정보 `GET /api/v1/auth/me`

- 동작: `CurrentUserProvider.require().userId()`로 `AppUser`를 조회해 `AuthMeResponseDto.from`. 게스트 토큰도 허용한다.
- 성공 200: 회원 `{ "userId": "...", "guest": false, "loginId": "alice01" }`, 게스트 `{ "userId": "...", "guest": true, "loginId": null }`.
- 토큰은 유효한데 사용자가 DB에 없으면 404 `USER_NOT_FOUND`(프론트: USR-01부터 재시작. API 설계서 05시트의 처리 가이드와 같다).

### 2.5 오류 응답 형식과 ErrorCode 확인

형식: `{ "success": false, "data": null, "error": { "code": "...", "message": "..." } }`

```json
{ "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요합니다." } }
{ "success": false, "data": null, "error": { "code": "FORBIDDEN", "message": "접근 권한이 없습니다." } }
```

| ErrorCode | HTTP | 이 슬라이스에서의 용도 | `ErrorCode.java` 등록 |
|---|---|---|---|
| `INVALID_REQUEST` | 400 | 요청 검증 실패(`GlobalExceptionHandler`가 처리) | 이미 있음 |
| `UNAUTHORIZED` | 401 | 토큰 없음·만료·위조, `require()` 실패 | 이미 있음 |
| `INVALID_CREDENTIALS` | 401 | AUTH-02 실패 | 이미 있음 |
| `FORBIDDEN` | 403 | 남의 리소스, 이미 회원인 토큰의 signup, 관리자 경로 | 이미 있음 |
| `USER_NOT_FOUND` | 404 | 토큰 사용자가 DB에 없음 | 이미 있음 |
| `DUPLICATE_LOGIN_ID` | 409 | loginId 중복 | 이미 있음 |

**결론: `ErrorCode` 추가 불필요.** "이미 회원" 전용 코드(`ALREADY_MEMBER` 등)는 만들지 않고 `FORBIDDEN`+사용자 정의 메시지를 쓴다(핫스팟 파일 변경을 피하고, 7.2 A8에 근거를 적었다).

### 2.6 클라이언트 규약 (①과 합의할 내용)

- 보호 경로는 모두 `Authorization: Bearer {accessToken}`을 보낸다. `userId`를 헤더로 보내는 방식(`X-User-Id`)은 폐지한다.
- path·query의 `userId`는 **토큰의 `sub`와 같아야 한다.** 다르면 403 `FORBIDDEN`(AT-16 해소). 요청 body에 `userId`가 있어도 서버는 토큰 사용자를 쓴다(DTO에서 제거를 권장).
- 첫 실행 → USR-01로 게스트 토큰을 받는다. 가입할 때는 **게스트 토큰을 붙여** AUTH-01을 호출해야 기존 Journey가 유지된다. 토큰 없이 호출하면 새 회원이 생기고 게스트 데이터는 이어지지 않는다.
- 401을 받으면 저장된 토큰을 버리고 USR-01 또는 로그인으로 돌아간다. AUTH-01에서 401이 나면(만료된 게스트 토큰) 토큰을 지우고 가입을 다시 시도하게 한다(기존 게스트 데이터는 복구할 수 없다, 7.5).
- 로그아웃 API는 없다. 클라이언트가 토큰을 폐기한다(서버는 무상태).

---

## 3. ERD / 스키마

**변경 없음. 마이그레이션을 추가하지 않는다.** 실체는 `server/src/main/resources/db/migration/V1__init_schema_v6.sql`이다.

```
app_user
  user_id        TEXT PRIMARY KEY            -- 게스트·회원 모두 UUID 문자열
  is_guest       BOOLEAN NOT NULL DEFAULT TRUE
  login_id       TEXT UNIQUE                 -- 회원만. 서비스가 소문자로 정규화해 저장
  password_hash  TEXT                        -- BCrypt 해시만
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
  CONSTRAINT chk_app_user_member_login CHECK (is_guest OR (login_id IS NOT NULL AND password_hash IS NOT NULL))
```

- UNIQUE(`login_id`)가 중복 방지와 로그인 조회용 인덱스를 겸한다. PostgreSQL의 UNIQUE는 NULL을 여러 개 허용하므로 게스트가 많아도 충돌하지 않는다.
- `chk_app_user_member_login`: 회원은 `login_id`·`password_hash`가 모두 있어야 한다. 승격은 세 컬럼(`is_guest`, `login_id`, `password_hash`)을 한 UPDATE로 바꾸므로 제약을 지킨다.
- 이 슬라이스는 다른 테이블을 읽고 쓰지 않는다(승격 후 Journey 접근 검증은 테스트가 `journey`를 삽입한다).
- **Flyway 불필요 근거:** 필요한 컬럼·UNIQUE·CHECK가 모두 V1에 있다. 대소문자 정규화는 서비스에서 처리하며, `CHECK (login_id = lower(login_id))` 같은 보강은 YAGNI로 채택하지 않는다(필요해지면 `V10~V19`).

---

## 4. Repository 요구사항 · 클래스 구조

### 4.1 Repository (시그니처 초안)

새 메서드나 엔티티 변경은 없다. 기존 `AppUserRepository`(`JpaRepository<AppUser, String>`)를 그대로 쓴다.

- `Optional<AppUser> findById(String userId)` — 용도: signup 토큰 사용자 조회, `/auth/me`
- `Optional<AppUser> findByLoginId(String loginId)` — 용도: 로그인(정규화된 값으로 호출)
- `boolean existsByLoginId(String loginId)` — 용도: 가입 중복 사전 검사
- `AppUser save(AppUser)` / `flush()` — 용도: 가입 저장, UNIQUE 위반을 서비스 안에서 잡기 위해 flush
- 성능 요구: 로그인·`/me`·가입 모두 PK 또는 UNIQUE 인덱스 조회 1~2회. 캐시 대상 아님. BCrypt 해시(strength 10)가 로그인·가입의 주된 비용이다.
- 도메인 메서드: `AppUser.createGuest`, `createMember`, `upgradeToMember`가 이미 있다. 이미 회원인지는 서비스가 `isGuest()`로 검사한다(엔티티 수정 없음).

### 4.2 패키지·클래스 목록 (구현 코드 없음, 시그니처와 책임만)

패키지 기준: TODO-01 1장 소유 패키지 표. `common/`, `auth/`, `user/` 모두 ② 소유다. **AUTH-\*는 `auth/`, USR-01은 `user/`**(CSD 9.1 `UserController`→`UserService.createGuest`, 9.2). JWT 발급·검증기·필터 역할 클래스는 `auth/security/`에 둔다.

`server/src/main/java/com/npjourney/` 아래:

| 패키지 | 클래스 | 책임 |
|---|---|---|
| `auth/controller` | `AuthController` | `POST /api/v1/auth/signup`(201), `POST /auth/login`(200), `GET /auth/me`(200). 요청 변환·응답 조립만. signup은 `@AuthenticationPrincipal Jwt jwt`(없으면 null)에서 `sub`만 꺼내 서비스에 넘긴다. me는 `CurrentUserProvider.require().userId()` 사용 |
| `auth/service` | `AuthService` | `AuthResponseDto signup(AuthSignupRequestDto request, String callerUserId /*nullable*/)`, `AuthResponseDto login(AuthLoginRequestDto request)`, `AuthMeResponseDto me(String userId)`. 클래스 기본 `@Transactional(readOnly = true)`, signup만 `@Transactional`. loginId 정규화, 승격/신규 분기, 중복 처리, BCrypt, 더미 해시 비교 |
| `auth/dto` | `AuthSignupRequestDto`, `AuthLoginRequestDto`, `AuthResponseDto`, `AuthMeResponseDto` | 2.2 표. 요청 DTO는 `toString()`에서 password를 가린다 |
| `auth/security` | `JwtProperties` | `@ConfigurationProperties("app.jwt")` record(`secret`, `accessTokenTtlMinutes`). **기동 시 검증:** secret이 비었거나 UTF-8 바이트 32 미만이면, TTL이 1 미만이면 기동 실패. 오류 메시지에 `app.jwt.secret`과 요구 조건·현재 바이트 수만 담고 secret 값은 담지 않는다 |
| | `JwtConfig` | `@EnableConfigurationProperties(JwtProperties)`, `JwtEncoder`(Nimbus HS256, 키=`SecretKeySpec(secret UTF-8 바이트, "HmacSHA256")`, 헤더 alg를 HS256으로 명시), `JwtDecoder`(`NimbusJwtDecoder.withSecretKey(key).macAlgorithm(HS256)`, 만료 시계 오차 0초), `Clock`(`@ConditionalOnMissingBean`), `BearerTokenResolver`, 401·403 핸들러 빈 |
| | `JwtTokenProvider` | `String issue(String userId, boolean guest)` — claims `sub`, `guest`, `iat`, `exp`(= `Clock` 기준 now + TTL분). 생성자에 `JwtEncoder`, `JwtProperties`, `Clock` 주입(테스트가 과거 시각 `Clock`으로 만료 토큰을 만들 수 있게) |
| | `JwtCurrentUserProvider` | `CurrentUserProvider` 구현(`@Component`). `require()`: `SecurityContextHolder`의 `JwtAuthenticationToken`에서 `sub`·`guest`를 읽어 `CurrentUser`. 인증 없음/익명/`sub` 없음/`guest` 없음이면 `BusinessException(UNAUTHORIZED)`. `assertOwner(owner)`: `require()` 후 `sub != owner`(owner가 null이어도)이면 `BusinessException(FORBIDDEN)`. DB 조회는 하지 않는다 |
| | `PublicPathBearerTokenResolver` | `BearerTokenResolver` 구현. 요청이 "토큰 무시 공개 경로"(2.3의 공개 등급)면 null을 돌려 토큰을 읽지 않고, 아니면 `DefaultBearerTokenResolver`에 위임. AUTH-01은 위임 쪽이다 |
| | `JsonAuthenticationEntryPoint` | 401 `UNAUTHORIZED`를 `ApiResultDto` JSON으로 쓰고 `WWW-Authenticate: Bearer` 설정. JSON 변환은 Boot 4의 **Jackson 3** `tools.jackson.databind.ObjectMapper`를 주입해 사용 |
| | `JsonAccessDeniedHandler` | 403 `FORBIDDEN`을 `ApiResultDto` JSON으로 쓴다 |
| | `PublicEndpoints` | 공개 경로·메서드 상수 한 곳(permitAll과 토큰 무시 목록의 단일 출처) |
| `user/controller` | `UserController` | `POST /api/v1/users/guest`(201)만 담당. (USR-02~04 슬라이스가 같은 클래스에 메서드를 추가한다 — 7.5 참고) |
| `user/service` | `UserService` | `GuestSessionResponseDto createGuest()` — 게스트 저장 후 `JwtTokenProvider.issue(userId, true)`. `@Transactional` |
| `user/dto` | `GuestSessionResponseDto` | `userId`, `guest`, `accessToken`. `static of(AppUser, String accessToken)` |
| `common/config` | `SecurityConfig` (**교체**) | 2.3 규칙대로 `SecurityFilterChain` 구성, `oauth2ResourceServer(jwt)`에 `bearerTokenResolver`·`authenticationEntryPoint`·`accessDeniedHandler` 지정, `@Import(JwtConfig.class)`, `PasswordEncoder` 빈(`BCryptPasswordEncoder`). 클래스 경로·이름은 유지(기존 테스트가 import) |

삭제: `common/security/StubCurrentUserProvider.java`, 테스트 `common/security/StubCurrentUserProviderTest.java`. `CurrentUser`, `CurrentUserProvider`는 그대로 둔다.

규칙:
- 필터 클래스를 직접 만들지 않는다. 토큰 파싱·검증·`SecurityContext` 설정은 `oauth2ResourceServer`(`BearerTokenAuthenticationFilter`)가 한다. (TODO-01 4.5의 `JwtAuthenticationFilter`를 대체, 7.3 C6)
- `UserService`→`JwtTokenProvider`(user→auth) 의존은 허용한다. 반대 방향(auth→user 서비스)은 만들지 않는다. auth는 `user/entity`·`user/repository`만 쓴다.
- 새 enum·embeddable·converter는 없다. Phase B(엔티티·Repository·Flyway) 작업은 없다.
- `@Async`·`@TransactionalEventListener` 같은 다른 스레드에서는 `SecurityContext`가 전파되지 않으므로 `CurrentUserProvider`를 호출하지 말고 `userId`를 인자로 넘긴다(다른 슬라이스 유의사항).

---

## 5. 보안 / 입력 검증

### 5.1 인증·인가 방식

- **방식:** 무상태 JWT. `spring-boot-starter-security-oauth2-resource-server`(Nimbus)로 HS256 발급·검증. jjwt 등 새 라이브러리를 추가하지 않는다.
- **발급:** `NimbusJwtEncoder`(Spring Security 7.1.1은 `NimbusJwtEncoder.withSecretKey`를 제공). claims는 `sub`, `guest`, `iat`, `exp`뿐이다. `iss`/`aud`/`jti`는 쓰지 않는다(단일 서버, YAGNI).
- **검증:** 서명 HS256만 허용(`alg=none`, 다른 알고리즘, 다른 키로 서명한 토큰은 거부), `exp` 검사는 시계 오차 0초.
- **TTL:** `app.jwt.access-token-ttl-minutes`(현재 120). 게스트·회원 동일. refresh token 없음.
- **서명키:** `app.jwt.secret`(환경변수 `JWT_SECRET`), UTF-8 문자열 그대로(Base64 디코딩하지 않음), **32바이트 이상**. 비어 있거나 짧으면 기동을 거부한다. 코드·`application.yml`에 값을 두지 않는다(`application-local.example.yml`의 값은 로컬 전용). 운영 값은 무작위 48바이트 이상을 권장한다.
- **현재 사용자:** 보호 경로에서 `SecurityContext`의 `Jwt`가 `JwtCurrentUserProvider`로 `CurrentUser`가 된다. 요청마다 DB를 조회하지 않는다(삭제된 사용자의 토큰은 만료 전까지 통과하며, `userId`를 쓰는 API가 `USER_NOT_FOUND`를 처리한다).
- **소유권:** 인증 방식과 무관하게 서비스가 `assertOwner`를 호출한다. 남의 리소스는 **403**(404로 존재를 숨기지 않는다. TODO-01 4.5 "남의 Journey 조회 시 403").

### 5.2 비밀 정보 처리

| 항목 | 규칙 |
|---|---|
| 비밀번호 | BCrypt 해시만 저장. 평문은 메모리에서만 쓰고 로그·응답·예외 메시지에 넣지 않는다 |
| `password_hash` | 응답 DTO에 필드를 만들지 않고, 로그에 남기지 않는다. `AppUser`에 `toString` 노출 금지(Lombok `@ToString` 금지) |
| 요청 DTO | record 기본 `toString()`이 password를 출력하므로 두 요청 DTO는 `toString()`을 재정의해 가린다 |
| 토큰 | `Authorization` 헤더·토큰 값을 로그에 남기지 않는다 |
| 로그인 실패 로그 | 원인을 구분하지 않고, `loginId`·비밀번호를 기록하지 않는다(비밀번호를 아이디 칸에 입력하는 사고 방지) |
| 오류 메시지 | 401·403 메시지는 `ErrorCode.defaultMessage()` 수준. 검증 실패 메시지는 필드명+고정 문구이며 입력값을 되풀이하지 않는다 |
| 같은 비밀번호 | BCrypt 솔트로 계정마다 해시가 달라진다 |

### 5.3 입력 검증 경계

- 시스템 경계(컨트롤러 DTO)에서 Bean Validation(`@Valid`)으로 검증하고 실패는 400 `INVALID_REQUEST`로 통일한다(기존 `GlobalExceptionHandler`가 처리: 검증 실패, 깨진 JSON 400, 비JSON `Content-Type` 415).
- 규칙은 2.4의 필드별 표다. 서비스는 검증된 값을 받는다고 가정하되 loginId 정규화와 DB 제약(UNIQUE)은 서비스·DB가 책임진다.
- 로그인 요청은 형식 규칙 없이 길이 상한만 둔다(2.4).

### 5.4 위협과 대응

| 위협 | 대응 | 남는 위험 |
|---|---|---|
| 토큰 위조·변조·`alg=none` | HS256 고정 + 키 검증 | 키 유출 시 전부 무효화 필요(키 교체 = 기존 토큰 전체 만료) |
| 사용자 열거 | 로그인 실패 응답 동일 + 더미 해시 비교 | 응답 시간의 미세한 차이는 완전히 같지 않다(완화 수준) |
| 헤더 사칭(`X-User-Id`) | Stub 삭제, 헤더를 읽는 코드가 없다 | - |
| 게스트 하이재킹 | 토큰 없이는 `userId`로 접근 불가. `userId`만 알면 접근되는 경로 없음 | 토큰 탈취(XSS) 방어는 프론트 저장 방식에 달림 |
| 로그인 무차별 대입 | **이 슬라이스는 속도 제한을 두지 않는다**(api-design: 속도 제한 미정) | 7.5 미해결. 파일럿 전에 결정 필요 |
| 만료된 게스트 데이터 고아화 | 해소하지 않음(7.5) | 아래 참고 |
| CORS | 이 슬라이스는 설정하지 않는다 | 7.5 미해결 |

### 5.5 기동 검증과 테스트 설정 영향

- `JwtProperties` 검증 때문에 `JWT_SECRET`이 비어 있으면(현재 `application.yml` 기본값 `${JWT_SECRET:}`) **애플리케이션이 기동하지 않는다.** 로컬은 `application-local.yml`(예시 파일에 35자 값이 있음), 운영은 환경변수로 주입한다.
- **`@SpringBootTest`(contextLoads 포함)와 `@WebMvcTest`가 모두 영향을 받는다.** `application.yml`은 수정하지 않는다. 권장 처리(우선순위):
  1. `server/src/test/resources/config/application.yml`에 `app.jwt.secret: <테스트 전용 더미 32바이트 이상>`을 둔다. Boot는 `classpath:/config/` 위치의 설정을 `classpath:/application.yml`에 **병합**하며 더 높은 우선순위로 읽는다. 메인 `application.yml`을 가리지 않고 모든 테스트에 적용돼 테스트 클래스를 고칠 필요가 없다. (같은 이름 `src/test/resources/application.yml`은 메인 파일을 가리므로 만들지 않는다.)
  2. 위 방법이 맞지 않으면 각 `@SpringBootTest(properties = "app.jwt.secret=...")` 또는 `@TestPropertySource`로 주입한다.
  - 짧은 secret·빈 secret 거부 테스트는 `ApplicationContextRunner`의 `withPropertyValues`로 직접 덮어쓴다.
- **기존 `GlobalExceptionHandlerTest`(@WebMvcTest, `SecurityConfig` import)가 깨진다.** 새 `SecurityConfig`는 `JwtDecoder` 빈이 필요하고, `/test/*` 경로가 `authenticated`이므로 토큰 없는 요청이 모두 401이 된다(기대값 404/400/500이 맞지 않음). 권장: 이 테스트의 `@Import`에서 `SecurityConfig`를 빼고, 모든 요청을 허용하는 **테스트 전용 `SecurityFilterChain`**(`@TestConfiguration`)으로 바꾼다. 이 테스트의 목적은 오류 형식이고, 인증 응답 형식은 이 슬라이스의 새 테스트가 검증한다. 대안: `JwtConfig` import + secret 주입 + 클래스 단위 `@WithMockUser`. 어느 쪽이든 기존 10개 케이스의 기대 결과는 바꾸지 않는다. 테스트 파일 수정은 QA 소유다.
- 다른 슬라이스의 기존·신규 테스트가 `X-User-Id` 헤더에 의존하고 있으면 Stub 삭제와 함께 깨진다(8장).

---

## 6. 인수 조건 (사용자 여정)

ID는 QA가 테스트 이름에 붙일 수 있게 부여했다. 별도 지시가 없으면 응답은 `ApiResultDto` 형식이고, 성공은 `success=true, error=null`, 실패는 `success=false, data=null`이다.

### 6.0 테스트 구성 (제안)

| 계층 | 도구 | 대상 |
|---|---|---|
| 단위 | JUnit5, Mockito, `ApplicationContextRunner`, `OutputCaptureExtension` | `JwtTokenProvider`, `JwtProperties`/`JwtConfig` 기동 검증, `JwtCurrentUserProvider`, `AuthService`(Repository·PasswordEncoder mock), DTO 검증·`toString` |
| 웹 슬라이스 | `@WebMvcTest` + `SecurityConfig` import + `AuthService`/`UserService` mock | 401·403 형식, 공개·보호 경로, 입력 검증 400 |
| 통합 | `@SpringBootTest` + `@AutoConfigureMockMvc` + `TestcontainersConfiguration`(PostgreSQL 16) | 가입·승격·로그인·`/me` 전체 흐름, 승격 후 Journey. Boot 4 패키지는 기존 `WebMvcTest`와 같은 `org.springframework.boot.webmvc.test.autoconfigure` |

- 테스트 도우미(QA): 토큰을 만드는 헬퍼(예: `Bearer` 헤더 생성 — 정상은 `JwtTokenProvider`, 만료는 과거 `Clock`, 위조는 다른 키·`alg=none`·payload 변조), 소유권 확인용 **probe 컨트롤러**.
- **probe 컨트롤러는 테스트 클래스의 static 중첩 클래스로 만들고 `@Import`로 등록한다.** 테스트 소스에 최상위 `@RestController`를 두면 모든 `@SpringBootTest`의 컴포넌트 스캔에 잡힌다. 경로는 `/api/v1/test/...`(보호 경로). 예: `GET /api/v1/test/protected`(인증만 확인), `GET /api/v1/test/owned/{ownerUserId}`(`assertOwner(ownerUserId)` 호출 후 200).
- 통합 테스트는 `@Transactional` 롤백에 의존하지 않고 테스트마다 고유한 `loginId`(예: `u` + 무작위 hex 8자, 20자 이하)를 쓴다.
- Journey 픽스처(기존 `SchemaMappingTest`와 동일): `Journey.create(user, null, ParkName.NAEJANGSAN, "t", DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, LocalDate.now())`를 `JourneyRepository.save`. 조회는 `findByUser_UserIdOrderByUpdatedAtDesc(userId)`.
- 커버리지: `auth/security/**`, `auth/service`, `user/service`는 제외 목록에 없으므로 라인·분기 80% 기준을 충족해야 한다(`common/config/**`, `dto/**`는 제외).

### 6.1 "남의 리소스 403"을 이 슬라이스에서 검증하는 방법

Journey 등은 다른 슬라이스 소유이므로 이 슬라이스는 인증 기반의 **메커니즘**을 검증하고, 실제 리소스의 403은 각 소유 슬라이스가 같은 메커니즘으로 검증한다.

1. 단위: `JwtCurrentUserProvider.assertOwner`(같은 사용자 통과, 다른 사용자·null 소유자 `FORBIDDEN`) — AC-F9.
2. 통합: 사용자 A·B 두 명을 USR-01로 만들고, probe 컨트롤러에서 A 토큰으로 `owned/{B의 userId}` → 403 `FORBIDDEN` 본문, `owned/{A의 userId}` → 200 — AC-F8, AC-F10.
3. 이관: JRN·SES·USR-02~04 슬라이스는 "다른 사용자의 토큰으로 접근 → 403, 본인 → 200"을 실제 엔드포인트에서 테스트한다(8.2 #5).

### 6.2 인수 조건 목록

**A. 사용자로서, 나는 로그인 없이 서비스를 체험할 수 있는 게스트 토큰을 받길 원한다. (USR-01) 그 이유는 가입 없이도 일정을 만들고 이어 쓰기 위해서다.**

- AC-A1 (정상) 토큰 없이 `POST /users/guest` → 201, `data`의 키는 `userId`, `guest`, `accessToken`뿐이고 `guest=true`, `userId`는 UUID 형식. DB에 `is_guest=true`, `login_id`·`password_hash`가 NULL인 행이 생긴다.
- AC-A2 (토큰 내용) `accessToken`을 디코드하면 `alg=HS256`, `sub=userId`, `guest=true`, `exp - iat = 설정 TTL(분)`.
- AC-A3 (엣지) 두 번 호출하면 서로 다른 `userId`와 토큰이 나온다.
- AC-A4 (엣지) 만료·위조 토큰이 `Authorization`에 붙어 있어도 201(공개 경로는 토큰을 무시).
- AC-A5 (보안) 응답 본문에 `password`, `passwordHash`, `loginId` 문자열이 없다.

**B. 사용자로서, 나는 아이디와 비밀번호로 회원가입을 하길 원한다. (AUTH-01, 신규) 그 이유는 다른 기기에서도 내 일정을 보기 위해서다.**

- AC-B1 (정상) 토큰 없이 유효한 `loginId`/`password` → 201, `guest=false`, `loginId`=소문자 값, `userId`=새 UUID, `accessToken`의 `guest=false`·`sub=userId`. DB `is_guest=false`, `password_hash`가 `^\$2[aby]\$10\$` BCrypt 형식이고 평문과 다르다.
- AC-B2 (정규화) `"Alice01"`로 가입하면 DB와 응답의 `loginId`는 `"alice01"`.
- AC-B3 (엣지, loginId 경계) 3자 400, 4자 201, 20자 201, 21자 400. 허용 외 문자(공백, 한글, `-`, `@`, `.`) 400. 앞뒤 공백 포함 400.
- AC-B4 (엣지, password 경계) 7자 400, 8자(영문+숫자) 201, 64자 201, 65자 400. 숫자만·영문만 400. 공백·한글 포함 400.
- AC-B5 (에러, 입력 검증) `loginId`/`password` 누락·null·빈 문자열·공백만, body 없음, 깨진 JSON → 400 `INVALID_REQUEST`. `Content-Type`이 JSON이 아니면 415 `UNSUPPORTED_MEDIA_TYPE`. 400 메시지에 입력한 비밀번호 값이 없다.
- AC-B6 (에러, 중복) 같은 `loginId`로 두 번째 가입 → 409 `DUPLICATE_LOGIN_ID`. 대소문자만 다른 `loginId`(`Alice01`/`alice01`)도 409. 실패한 요청은 DB 행을 만들지 않는다.
- AC-B7 (에러, 경쟁) `existsByLoginId`는 false였으나 저장 시 `DataIntegrityViolationException`이 나는 경우 → 409 `DUPLICATE_LOGIN_ID`(서비스 단위 테스트, Repository mock).
- AC-B8 (보안) 성공·실패(400, 409) 모든 응답 본문에 평문 비밀번호, `passwordHash`, `$2a$` 문자열이 없다. 응답 JSON에 `password*` 키가 없다.
- AC-B9 (보안, 로그) `OutputCaptureExtension`으로 가입·로그인 성공/실패 흐름의 콘솔 출력을 모았을 때 평문 비밀번호, 해시, 토큰 값이 없다. 요청 DTO `toString()`에 비밀번호가 없다.
- AC-B10 (보안) 같은 비밀번호로 가입한 두 계정의 `password_hash`가 서로 다르다.

**C. 게스트로서, 나는 가입해도 만들어 둔 일정이 그대로 있길 원한다. (AUTH-01 승격) 그 이유는 가입 때문에 데이터를 잃지 않기 위해서다.**

- AC-C1 (정상) USR-01 토큰으로 `signup` → 201, 응답 `userId`가 게스트 `userId`와 같고 `guest=false`. `app_user` 행 수 불변, 같은 행의 `is_guest=false`, `login_id`·`password_hash`가 채워짐.
- AC-C2 (승격 후 Journey 접근, 필수) 게스트 `userId`로 `JourneyRepository`에 Journey를 저장 → 게스트 토큰으로 signup → `findByUser_UserIdOrderByUpdatedAtDesc(userId)`가 그 Journey를 그대로 돌려주고(개수·`journeyId` 불변), 새 토큰으로 probe `owned/{userId}`가 200이며 `/auth/me`가 같은 `userId`·`guest=false`.
- AC-C3 (토큰 갱신) 승격 응답의 새 토큰은 `guest=false`·`sub` 동일. 승격 **전** 게스트 토큰도 만료 전에는 유효하고(보호 경로 200), `/auth/me`는 DB 기준 `guest=false`를 돌려준다.
- AC-C4 (에러, 승격 중 중복) 이미 있는 `loginId`로 게스트가 signup → 409 `DUPLICATE_LOGIN_ID`, 게스트 행은 `is_guest=true`·`login_id=NULL` 그대로. 같은 게스트 토큰으로 다른 `loginId` 재시도는 201.
- AC-C5 (에러, 이미 회원) 회원 토큰(또는 승격 후의 이전 게스트 토큰)으로 signup → 403 `FORBIDDEN`, 메시지 "이미 회원으로 로그인된 상태입니다.", DB 불변, 새 계정 미생성.
- AC-C6 (에러, 사용자 없음) 서명은 유효하지만 DB에 없는 `sub`의 토큰으로 signup → 404 `USER_NOT_FOUND`, 새 계정 미생성.
- AC-C7 (에러, 잘못된 토큰) 만료·위조 토큰으로 signup → **401 `UNAUTHORIZED`**, 새 회원이 생기지 않는다(조용히 신규 가입으로 처리하지 않는다).
- AC-C8 (엣지) 토큰이 있어도 body 검증 실패가 있으면 400이고 승격하지 않는다.

**D. 회원으로서, 나는 아이디와 비밀번호로 로그인하길 원한다. (AUTH-02) 그 이유는 저장된 일정에 다시 접근하기 위해서다.**

- AC-D1 (정상) 올바른 자격 → 200, `userId`=가입한 `userId`, `guest=false`, `loginId`, 새 `accessToken`(`sub`, `guest=false`, `exp-iat`=TTL).
- AC-D2 (엣지) 대소문자 다른 `loginId`(`ALICE01`)로도 로그인된다. 비밀번호는 대소문자를 구분한다(`Passw0rd!` vs `passw0rd!` → 401).
- AC-D3 (에러, 필수) 비밀번호가 틀리면 401 `INVALID_CREDENTIALS`.
- AC-D4 (에러, 필수) 없는 아이디도 401 `INVALID_CREDENTIALS`이며 **응답 본문(코드·메시지)이 AC-D3과 같다**.
- AC-D5 (타이밍 완화) 서비스 단위 테스트: 아이디가 없어도 `PasswordEncoder.matches`가 1회 호출된다(Mockito `verify`). 시간 측정 단언은 하지 않는다(불안정).
- AC-D6 (엣지) 게스트 `userId`나 `loginId`가 NULL인 계정으로는 로그인할 수 없다(401).
- AC-D7 (에러, 입력 검증) 필드 누락·공백·`loginId` 21자 이상·`password` 65자 이상 → 400 `INVALID_REQUEST`.
- AC-D8 (엣지) 만료·위조 토큰이 헤더에 붙어 있어도 로그인은 정상 처리된다(토큰 무시).
- AC-D9 (엣지) 유효한 게스트 토큰을 붙여 로그인해도 게스트 데이터는 합쳐지지 않고, 새 토큰의 `sub`는 회원의 `userId`(게스트 `userId`와 다름).
- AC-D10 (보안) 응답에 `password`/`passwordHash`가 없다.

**E. 사용자로서, 나는 내가 누구로 로그인했는지 확인하길 원한다. (AUTH-03) 그 이유는 앱이 게스트/회원 상태를 표시하기 위해서다.**

- AC-E1 (정상) 회원 토큰 → 200 `{userId, guest:false, loginId}`.
- AC-E2 (정상) 게스트 토큰 → 200 `{userId, guest:true, loginId:null}`(`loginId` 키는 존재하고 값이 null).
- AC-E3 (보안) 응답 키 집합이 정확히 `userId`, `guest`, `loginId`다(`password`, `passwordHash` 없음).
- AC-E4 (에러, 필수) 토큰 없음 → 401 `UNAUTHORIZED`.
- AC-E5 (에러, 필수) 만료 토큰, 위조 토큰 → 401 `UNAUTHORIZED`.
- AC-E6 (에러) 서명은 유효하나 DB에 없는 `sub` → 404 `USER_NOT_FOUND`.

**F. 서버 운영자로서, 나는 인증이 필요한 API가 토큰 없이는 열리지 않고 남의 리소스는 막히길 원한다. (SecurityConfig, JwtCurrentUserProvider) 그 이유는 userId 사칭을 막기 위해서다.**

- AC-F1 (401 형식) 토큰 없이 보호 경로(`/auth/me`, probe, 매핑이 없는 `/api/v1/**` 경로) 호출 → 401, `Content-Type`은 JSON, 본문 `{success:false, data:null, error:{code:"UNAUTHORIZED"}}`, `WWW-Authenticate: Bearer` 헤더. 매핑이 없는 보호 경로도 404가 아니라 401이다.
- AC-F2 (만료) 만료된 토큰(`exp`가 1초 전) → 401 `UNAUTHORIZED`(시계 오차 허용 0초).
- AC-F3 (위조) 서명 일부 변조, 다른 키로 서명, `alg=none`, HS512로 서명, payload(`sub`) 변조, 형식이 깨진 문자열 → 모두 401 `UNAUTHORIZED`.
- AC-F4 (헤더 형식) `Authorization: Bearer`(값 없음) → 401. `Authorization: Basic ...`(보호 경로) → 401.
- AC-F5 (사칭 방지) `X-User-Id: <임의 값>` 헤더만 보내도 보호 경로는 401이다. `CurrentUserProvider` 빈은 `JwtCurrentUserProvider` 하나뿐이며 `StubCurrentUserProvider`는 코드·테스트에서 사라졌다.
- AC-F6 (공개 경로) 토큰 없이: `POST /users/guest` 201, `POST /auth/login`·`/auth/signup`은 빈 body에서 400(401 아님), `GET /themes`·`/themes/1`은 401·403이 아니다(테마 슬라이스 전이면 404 가능), `GET /places/PARK_COURSE/1`은 401이 아니다, `GET /actuator/health` 200.
- AC-F7 (보호 경로) 토큰 없이: `GET /places/local` 401, `GET /actuator/info` 401, `POST /admin/places/import` 401. 유효한 회원 토큰으로 `POST /admin/places/import` → 403 `FORBIDDEN` JSON(`denyAll`, AccessDeniedHandler 경로).
- AC-F8 (남의 리소스 403, 필수) 사용자 A의 토큰으로 probe `owned/{B의 userId}` → 403 `FORBIDDEN` 본문(2.5 형식), `owned/{A의 userId}` → 200. path의 `userId`가 토큰과 다르면 403이라는 AT-16 규약의 검증이다.
- AC-F9 (단위) `JwtCurrentUserProvider`: `JwtAuthenticationToken`의 `sub`·`guest`를 `CurrentUser`로 돌려준다. 인증 없음·익명·`sub` 없음·`guest` claim 없음 → `UNAUTHORIZED`. `assertOwner`는 같은 사용자 통과, 다른 사용자·null 소유자 `FORBIDDEN`.
- AC-F10 (엣지) 두 사용자 토큰을 바꿔 쓰면(A 토큰으로 B 경로, B 토큰으로 A 경로) 각각 403이다. 게스트 토큰도 같은 규칙을 따른다.
- AC-F11 (잘못된 토큰 + 공개 경로) 만료·위조 토큰이 붙은 `POST /users/guest`, `POST /auth/login`, `GET /themes`, `GET /places/PARK_COURSE/1`, `GET /actuator/health`는 401이 아니라 정상 처리된다. 같은 토큰이 붙은 `POST /auth/signup`은 401이다.
- AC-F12 (유효 토큰) 유효한 게스트 토큰과 회원 토큰 모두 `/auth/me`, probe(`protected`)에서 200이다.
- AC-F13 (500 비노출) 인증 단계에서 나는 오류가 스택트레이스·내부 메시지를 응답에 노출하지 않는다(본문은 고정 메시지).

**G. 개발자·운영자로서, 나는 서명키가 약하면 서버가 기동하지 않길 원한다. (JwtProperties) 그 이유는 취약한 키로 운영되는 사고를 막기 위해서다.**

- AC-G1 (에러) `ApplicationContextRunner`로 `app.jwt.secret`이 빈 문자열·공백이면 컨텍스트 기동 실패, 원인 메시지에 `app.jwt.secret`과 32바이트 요건이 있고 **secret 값 자체는 없다**.
- AC-G2 (경계) ASCII 31바이트 실패, 32바이트 성공. 바이트 기준 확인: `"가"`×10 + `"a"`(31바이트) 실패, `"가"`×10 + `"ab"`(32바이트) 성공.
- AC-G3 (에러) `access-token-ttl-minutes`가 0 이하이면 기동 실패.
- AC-G4 (정상) 유효한 설정이면 `JwtEncoder`, `JwtDecoder`, `JwtTokenProvider`, `CurrentUserProvider`(`JwtCurrentUserProvider`)가 등록된다. `JwtTokenProvider`로 발급한 토큰은 `JwtDecoder`로 검증되고, 다른 secret의 디코더로는 거부된다.
- AC-G5 (엣지) 과거 시각의 `Clock`으로 발급한 토큰은 실제 시각의 `JwtDecoder`에서 만료로 거부된다.
- AC-G6 (회귀) 테스트용 secret을 주입한 상태에서 기존 `NationalParkTourAiApplicationTests.contextLoads`, `SchemaMappingTest`, `DbValueEnumConverterTest`가 통과한다. `GlobalExceptionHandlerTest`는 5.5에 따라 조정 후 기존 10개 케이스가 같은 결과로 통과한다. 기본 `UserDetailsService`의 "Using generated security password" 로그가 나오지 않는다(`JwtDecoder` 빈이 있어 자동 구성이 물러남).

---

## 7. 근거 및 가정

### 7.1 조사 결과 (Research & Reuse)

- 프로젝트 내부: 이미 있는 것을 재사용한다 — `AppUser`(`createGuest`/`createMember`/`upgradeToMember`), `AppUserRepository`(`findByLoginId`/`existsByLoginId`), `CurrentUser`·`CurrentUserProvider`, `ErrorCode`(필요 코드 전부), `ApiResultDto`, `GlobalExceptionHandler`, `application.yml`의 `app.jwt.*`, V1 마이그레이션. 신규로 만드는 것은 2.4·4.2의 클래스뿐이다.
- 의존성: `build.gradle`에 `spring-boot-starter-security`(BCrypt 포함 `spring-security-crypto`), `spring-boot-starter-security-oauth2-resource-server`(Nimbus JOSE 10.9.1, Spring Security 7.1.1), `spring-boot-starter-security-test`·`...resource-server-test`가 이미 있다. 새 라이브러리 추가 없음(jjwt 불필요).
- 로컬 Gradle 캐시의 jar 목록으로 확인한 것: `NimbusJwtEncoder`(`SecretKeyJwtEncoderBuilder` 포함), `NimbusJwtDecoder`, `JwtTimestampValidator`, `BearerTokenResolver`·`DefaultBearerTokenResolver`, `BearerTokenAuthenticationEntryPoint`, `JwtAuthenticationToken`, Nimbus `ImmutableSecret`. **Boot 4는 Jackson 3**(`tools.jackson.databind.ObjectMapper`·`json.JsonMapper`)이며 `com.fasterxml.jackson.databind`는 클래스패스에 없다(`jackson-annotations`만 `com.fasterxml`). 401·403 핸들러는 `tools.jackson.databind.ObjectMapper`를 쓴다. 테스트 어노테이션은 `org.springframework.boot.webmvc.test.autoconfigure.{WebMvcTest, AutoConfigureMockMvc}`.
- **웹·공식 문서는 조회하지 못했다.** 다음 동작은 일반 지식에 근거한 **가정**이며 구현 단계의 테스트(6장)가 확인한다: ① `BearerTokenAuthenticationFilter`는 `permitAll` 경로에서도 잘못된 토큰이면 401을 낸다(그래서 토큰 무시용 `BearerTokenResolver`를 둔다), ② `JwtTimestampValidator` 기본 시계 오차는 60초(0초로 줄인다), ③ `@AuthenticationPrincipal Jwt`는 익명일 때 null이다, ④ Boot가 `classpath:/config/application.yml`을 메인 설정에 병합한다, ⑤ `JwtDecoder` 빈이 있으면 기본 `UserDetailsService`가 생성되지 않는다. `gh search`는 사용하지 않았다.
- 코드 현황 확인: `ErrorCode`·`app.jwt.*`는 이미 있어 통합 요청이 필요 없다. `SecurityConfig`는 S0 임시(`permitAll`)다. `Journey.create(...)`, `JourneyRepository.findByUser_UserIdOrderByUpdatedAtDesc`가 승격 테스트 픽스처에 쓰인다.

### 7.2 채택한 가정

| # | 가정 | 이유 |
|---|---|---|
| A1 | `loginId`: 영문·숫자·밑줄 4~20자, 저장·조회 시 소문자 정규화 | 요구가 "최소 규칙"이다. `login_id` UNIQUE는 대소문자 구분이라 `Alice`/`alice` 중복 계정을 막으려면 정규화가 필요하다 |
| A2 | `password`: 공백 없는 ASCII 출력 문자 8~64자, 영문·숫자 각 1자 이상 | BCrypt는 입력을 72바이트까지만 쓴다. 한글(3바이트) 등을 허용하면 길이와 바이트가 어긋나므로 ASCII로 제한하고 64자 상한을 둔다. 복잡도 규칙은 최소한만 둔다 |
| A3 | 로그인 요청에는 형식 규칙 없이 길이 상한(20/64)만 적용 | 가입 정책을 노출하지 않고, 정책 변경 시 기존 계정 로그인이 막히지 않게 한다. 거대한 입력의 BCrypt 비용 증폭을 막는다 |
| A4 | 이미 회원인 토큰으로 signup → 403 `FORBIDDEN`(전용 코드 없음) | 새 계정을 조용히 만들면 데이터가 갈라지고, 무시하고 성공시키면 의도와 다르다. 새 `ErrorCode`를 만들면 핫스팟 파일 변경이 필요해, 기존 코드+고정 메시지로 처리한다. 선택지(대안): `ALREADY_MEMBER` 409 신설(통합 담당이 원하면 8장에서 반영) |
| A5 | 유효하지 않은 토큰이 붙은 요청: **공개 경로는 토큰을 무시**, **AUTH-01만 401** | 프론트가 토큰을 모든 요청에 붙이는 경우가 많아 만료 토큰 때문에 USR-01·로그인이 막히면 복구할 수 없다. 반면 AUTH-01은 토큰이 게스트 데이터 승계를 결정하므로, 무효 토큰을 무시하면 데이터가 갈라진 새 회원이 조용히 생긴다. 대안(전 경로 401)은 구현은 쉬우나 위 문제로 채택하지 않음 |
| A6 | 아이디 없음일 때도 더미 BCrypt 해시와 `matches`를 1회 수행(타이밍 완화), 로그인 실패 로그에 `loginId`를 남기지 않음 | 사용자 열거 완화. 완전한 정시성은 보장하지 않는다 |
| A7 | 회원 `userId`는 새 UUID 문자열(로그인 `loginId`와 분리) | DB·API 문서 "userId·sessionId = UUID 문자열". `loginId` 변경 가능성을 열어 둔다. CSD 6.1의 "회원은 계정 식별자"는 `loginId`로 해석하지 않는다 |
| A8 | signup의 분기 판단은 토큰 claim이 아니라 DB 상태 기준 | 승격 전 발급된 게스트 토큰의 `guest=true`가 승격 후에도 남아 있어 claim이 오래될 수 있다 |
| A9 | 게스트·회원 토큰 TTL 동일(`app.jwt.access-token-ttl-minutes`), refresh·로그아웃·토큰 폐기 목록 없음 | 요구에 단일 TTL 설정만 있고 YAGNI. 한계는 7.5 |
| A10 | AUTH-01·USR-01 성공은 201(승격도 201) | 승격도 "회원 자격을 만드는" 요청이고, 클라이언트가 분기 없이 같은 응답을 받는다 |
| A11 | `/api/v1/admin/**`은 `denyAll`(임시) | 토큰에 관리자 역할이 없어 `authenticated`로 두면 게스트도 ADM-01을 호출한다. 안전하게 막고 관리자 결정은 별도로 요청한다 |
| A12 | 게스트→회원 데이터 병합은 하지 않는다(로그인 시 게스트 토큰 무시) | 요구에 승격(같은 `user_id`)만 있다. 두 계정 병합은 범위 밖 |
| A13 | 비동기 스레드에서는 `CurrentUserProvider`를 쓰지 않는다 | `SecurityContext` 비전파. 호출 측이 `userId`를 인자로 넘긴다 |
| A14 | probe 컨트롤러·테스트 secret·`config/application.yml`은 테스트 소스에만 둔다 | 운영 코드에 테스트 전용 경로를 만들지 않는다 |

### 7.3 문서 간 충돌과 해소

| # | 충돌 | 채택 | 근거 |
|---|---|---|---|
| C1 | CSD 9.1 `/api/users/guest` ↔ API v1.2 `/api/v1/users/guest` | `/api/v1` | API 설계서 AT-18 해소(최신) |
| C2 | API 05시트 `UNAUTHORIZED`/`FORBIDDEN` "보완 제안" ↔ TODO-01 D3 "401·403 확정" | 확정 | v6 결정 우선 |
| C3 | api-design·backend-patterns 스킬의 "Bearer 토큰을 임의로 도입하지 않는다 / 인증 방식 확정 후 Spring Security" ↔ D3(JWT 확정) | JWT Bearer | D3가 AT-16을 해소한다. 스킬 문구는 갱신이 필요하다(8장) |
| C4 | CSD 6.1 `AppUser`에 `loginId`·`passwordHash` 없음, `createMember(accountId)` ↔ 코드·v6 | 코드·v6(3인자 팩토리) | v6 우선 |
| C5 | CSD 8.1 `GuestSessionResponseDto(userId)` ↔ D3 "게스트에게도 토큰 발급", 사용자 지시 `{userId, guest, accessToken}` | 3필드 | v6 결정 우선 |
| C6 | TODO-01 4.2 "jjwt 등", 4.5 `JwtAuthenticationFilter` ↔ 사용자 지시(oauth2-resource-server·Nimbus, 새 라이브러리 금지), `build.gradle`에 jjwt 없음 | Nimbus + `BearerTokenAuthenticationFilter`(자체 필터 클래스 없음) | 지시·현황 우선, 기능 동일 |
| C7 | TODO-01 4.5 "`CurrentUser` 리졸버" ↔ S0가 `CurrentUserProvider` 포트를 정의 | 포트 구현체(`JwtCurrentUserProvider`)만 만든다. `HandlerMethodArgumentResolver`는 만들지 않음 | 다른 슬라이스가 이미 포트에 의존. YAGNI |
| C8 | TODO-01 4.5 공개 목록(USR-01, AUTH-01/02, THM-*, PLC-02) ↔ API 인가 등급 "세션(게스트 허용)" SES-01/02·EVT-01 | SES-01/02·EVT-01은 **토큰 필수**(게스트 토큰 허용) | 공개 목록이 명시적으로 한정돼 있고 나머지는 인증 필요. 클라이언트는 USR-01을 먼저 호출 |
| C9 | API v1.2 USR-01 "클라이언트가 userId를 모든 요청에 사용" ↔ 토큰 인증 | 모든 요청에 토큰. `userId`는 path 일치 검증용 | AT-16 해소 |
| C10 | `db_schema_v6.sql` 주석 "회원: 계정 식별자" ↔ A7 | UUID | A7 |

### 7.4 구조 결정과 ADR 초안 (파일은 오케스트레이터가 `docs/adr/0001-jwt-authentication.md`로 작성)

```markdown
# ADR-0001: 무상태 JWT 인증 (HS256, Spring Security OAuth2 Resource Server)

**날짜**: 2026-10-05
**상태**: accepted (TODO-01 2장 결정 D3)
**결정자**: ② 백엔드 코어 담당(팀 결정 D3, 기업 자문 9/30 "로그인 추가, 사용자 key")

## 맥락 (Context)
API 설계서 v1.2는 `userId`를 path/query로 받아 누구나 다른 사용자를 사칭할 수 있다(AT-16 미결정, 401·403은 제안 상태).
기업 자문으로 로그인이 추가됐고, 게스트 체험(F12)은 유지해야 한다. 서버는 단일 인스턴스 모놀리스이고
새 라이브러리 추가를 피한다. 프로젝트에는 이미 `spring-boot-starter-security-oauth2-resource-server`가 있다.

## 결정 (Decision)
게스트와 회원 모두에게 HS256 JWT(claims: sub=userId, guest)를 발급하고, Spring Security
oauth2-resource-server(Nimbus)로 검증한다. 게스트→회원은 같은 user_id를 승격한다.
서명키는 환경변수 `JWT_SECRET`(32바이트 이상, 미달이면 기동 거부)로 주입한다.

## 검토한 대안 (Alternatives Considered)
### 대안 1: 서버 세션 + 쿠키
- 장점: 즉시 폐기 가능, 토큰 관리 불필요
- 단점: 상태 저장(세션 저장소), CSRF 대응, 프론트가 다른 origin이면 쿠키 설정이 복잡
- 채택하지 않은 이유: 무상태 API 방침과 맞지 않고 세션 저장소가 추가로 필요하다

### 대안 2: jjwt 등 별도 JWT 라이브러리
- 장점: 사용법이 단순
- 단점: 의존성 추가, Spring Security와 이중 검증 경로
- 채택하지 않은 이유: 이미 있는 Nimbus/Spring Security로 충분하다

### 대안 3: RS256 비대칭 서명 / 외부 IdP(OAuth2·소셜 로그인)
- 장점: 키 분리, 다중 서비스 검증에 유리
- 단점: 키 관리 복잡, 범위 초과
- 채택하지 않은 이유: 단일 서버이며 요구는 아이디·비밀번호 로그인이다

### 대안 4: 현행 userId path/query + X-User-Id 헤더 유지
- 장점: 구현 없음
- 단점: 사칭이 가능하다
- 채택하지 않은 이유: 인증 요구를 충족하지 못한다

## 결과 (Consequences)
### 긍정적 효과
- userId 사칭이 막히고 401·403이 확정된다(AT-16 해소).
- 추가 의존성과 서버 세션 저장소가 필요 없다. 게스트 승격 시 데이터가 유지된다.
### 부정적 효과
- 토큰을 서버에서 즉시 폐기할 수 없다(만료까지 유효). refresh token이 없어 TTL 후 재로그인이 필요하다.
- 모든 보호 API와 기존 테스트가 `Authorization: Bearer` 기준으로 바뀐다(`X-User-Id` 폐기).
### 리스크
- 키 유출 시 전체 토큰이 위조 가능 → 환경변수 주입, 키 교체 절차 필요.
- 게스트 토큰이 TTL로 만료되면 게스트 데이터에 접근할 수 없다(AT-14) → 게스트 TTL 분리 또는 refresh 도입을 별도 결정.
- 로그인 무차별 대입 대응(속도 제한) 없음 → 파일럿 전 결정.
```

### 7.5 미해결 사항 (범위를 바꾸지 않아 가정으로 진행, 결정 필요)

1. **게스트 데이터 고아화(AT-14):** 단일 TTL(120분)이면 게스트 토큰이 만료된 뒤 그 `userId`의 Journey에 접근할 방법이 없다(`userId`만으로 토큰을 재발급하면 사칭 경로가 된다). 가입을 하지 않은 게스트는 2시간 뒤 데이터를 잃는다. 선택지: ① 게스트 전용 TTL(`app.jwt.guest-token-ttl-minutes`), ② refresh token, ③ 현상 유지(체험은 일회성). 설정 키 추가가 필요하면 통합 요청이 된다. 이번 범위는 ③.
2. **로그인 속도 제한·계정 잠금:** 없음. api-design도 "속도 제한 미정"이다. 파일럿 전에 정한다.
3. **CORS:** `web/`에 프록시 설정이 없다. 브라우저가 다른 origin에서 `Authorization` 헤더를 보내려면 CORS(허용 origin, `Authorization` 허용, preflight `OPTIONS` 허용)가 필요하다. 이 슬라이스는 설정하지 않는다. 통합·프론트 연동 전에 결정한다.
4. **관리자 인가:** ADM-01은 `denyAll`이다. 관리자 식별(토큰 role claim, 별도 키 등)을 정하기 전까지 호출할 수 없다(`place` 슬라이스 담당 ④와 협의).
5. **`UserController`·`UserService` 공유:** USR-01(이 슬라이스)과 USR-02~04(프로필 슬라이스)가 같은 클래스를 쓴다. 이 슬라이스를 먼저 머지하면 메서드 추가로 충돌 없이 이어진다. 병렬 머지 시 충돌이 나면 나중 슬라이스가 합친다.
6. **`auth/security/**` 소유 구분:** 에이전트 매트릭스의 Implementation A 허용 경로는 `{d}/{controller,service,dto}`이고 `security/`는 없다. 영속성 코드가 없으므로 이 슬라이스에서는 Implementation A가 `auth/security/**`를 만들 수 있게 오케스트레이터가 지정해야 한다(8장).
7. **API 개수:** 34개 → AUTH 3개 추가로 37개. 문서 갱신 시 반영.

---

## 8. 통합 요청 (핫스팟 파일이라 슬라이스가 직접 수정하지 않는 것)

실제로 필요한 항목만 적었다.

### 8.1 필요 없음 (확인 결과)

| 대상 | 결론 |
|---|---|
| `common/exception/ErrorCode.java` | **추가 불필요.** 필요한 코드가 전부 등록됨(2.5). 다만 A4를 바꿔 `ALREADY_MEMBER`(409)를 원하면 그때 추가 |
| `application.yml`의 `app.jwt.*` | **변경 불필요.** `secret`(`${JWT_SECRET:}`)과 `access-token-ttl-minutes: 120`이 이미 있다. 주석("비어 있으면 인증 슬라이스가 기동을 거부")이 이 슬라이스에서 실현된다 |
| `build.gradle` 의존성 | **추가 불필요.** |
| Flyway | **추가 불필요.** (3장) |

### 8.2 필요한 변경

| # | 대상 | 변경 내용 | 담당 | 시점 |
|---|---|---|---|---|
| 1 | `common/config/SecurityConfig.java` | 이 슬라이스가 **예외적으로 직접 교체**한다(사용자 지시). 핫스팟 규칙의 예외로 기록 | auth 슬라이스 | 구현 |
| 2 | `build.gradle` jacoco `coverageExcludes` | `'**/common/security/StubCurrentUserProvider.class'` 항목 제거(클래스가 삭제돼 불필요). 남겨도 동작에는 영향 없다 | QA(jacoco 블록 소유) 또는 통합 | 머지 시 |
| 3 | 에이전트 매트릭스 | auth 슬라이스에 한해 `auth/security/**`를 Implementation A 허용 경로로 취급 | 오케스트레이터 | S2 전 |
| 4 | 기존 테스트 | `GlobalExceptionHandlerTest` 조정(5.5), `src/test/resources/config/application.yml`에 테스트 secret 추가, `StubCurrentUserProviderTest` 삭제 | QA | S3 |
| 5 | 다른 슬라이스 | `X-User-Id` 헤더 의존 코드·테스트를 `Authorization: Bearer`로 전환(`StubCurrentUserProvider` 삭제). 서비스는 `CurrentUserProvider`만 사용하고 path `userId`는 `assertOwner`로 검증. 실제 리소스의 "남의 것 403" 테스트는 각 슬라이스가 수행. `@WebMvcTest`는 `CurrentUserProvider`를 mock하고 허용형 테스트 보안 설정을 쓰거나 `jwt()` 후처리기를 쓴다 | session·journey·user(프로필) 슬라이스 | 머지 후 |
| 6 | 배포·환경 | `JWT_SECRET`을 운영 환경변수·`.env.example`(키 이름만, 값 없음)에 반영. 값은 무작위 48바이트 이상. `application-local.example.yml`의 0으로 채운 값은 로컬 전용 | DevOps | S8 |
| 7 | `docs/api/api설계문서.md` | 3.1·3.2에 AUTH-01~03 행·상세 추가(2장 발췌), USR-01 반환 DTO를 `GuestSessionResponseDto{userId,guest,accessToken}`로, 6장 에러코드: `UNAUTHORIZED`·`FORBIDDEN` "확정", `INVALID_CREDENTIALS`·`DUPLICATE_LOGIN_ID` 행 추가, 2장 "식별·인증" 행 교체, 11장 AT-14(전환 경로 = AUTH-01, 유지기간 = 토큰 TTL, 미결: 7.5-1)·AT-16 갱신, 15장 #6 해소 표기, 1.2의 API 개수 | 문서 PR(서버 PR과 분리) | 통합 |
| 8 | 〃 `AT-16 해소 문구(초안)` | "사용자 식별은 `Authorization: Bearer {JWT}`. 토큰 claim `sub`=userId. path·query의 `userId`는 토큰의 `sub`와 같아야 하며 다르면 403 `FORBIDDEN`. 토큰이 없거나 유효하지 않으면 401 `UNAUTHORIZED`. 신규 API는 `/me` 형태를 쓴다. 인가 등급 '세션(게스트 허용)'은 게스트 또는 회원 토큰이 필요하다." | 〃 | 〃 |
| 9 | `docs/architecture/CSD_클래스설계서v3.md` | 6.1 `AppUser`에 `loginId`, `passwordHash`와 `createMember(userId, loginId, passwordHash)`, `upgradeToMember`; 8.1 `GuestSessionResponseDto` 3필드와 `Auth*Dto`; 9.1·9.2에 `AuthController`·`AuthService`; 11.2에 401·403·409 코드; 3장 패키지에 `auth` | 문서 PR | 통합 |
| 10 | `.claude/skills/api-design`, `backend-patterns` | "Bearer 토큰을 임의로 도입하지 않는다 / 인증 방식 확정 후" 문구를 D3(JWT) 확정으로 갱신 | 오케스트레이터 | 통합 |
| 11 | `docs/progress/TODO-01-백엔드코어.plan.md` 4.2·4.5 | "jjwt", `JwtAuthenticationFilter` 문구를 "oauth2-resource-server(Nimbus), `BearerTokenAuthenticationFilter`"로 정정 | 오케스트레이터 | 통합 |
| 12 | `docs/contracts/*.json` | USR-01·AUTH-01·AUTH-02·AUTH-03의 요청·응답 샘플(2.4의 JSON), 401·403 오류 샘플(2.5)을 저장 | 오케스트레이터 | S1 직후 |
| 13 | `docs/adr/0001-jwt-authentication.md` | 7.4 초안으로 작성(번호대 auth `0001~0009`), 색인은 통합 담당이 반영 | 오케스트레이터 | 머지 시 |
| 14 | CORS·관리자 인가·속도 제한·게스트 TTL | 7.5의 결정 필요 항목. 구현이 필요해지면 `SecurityConfig`(핫스팟)·`application.yml` 변경으로 이어진다 | 통합·팀 | 파일럿 전 |
