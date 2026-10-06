# TDD Evidence: auth (게스트·회원가입·로그인·JWT 인증)

- 슬라이스: `auth` · 기준 문서: `docs/design/handoff/auth.handoff.md` (인수 조건 58개, 6.2절)
- 모드: **RED 완료** (VERIFY 단계에서 GREEN 열과 커버리지를 채운다)
- 실행: `cd server && ./gradlew test` (Testcontainers PostgreSQL 16, Docker Desktop)
- 테스트는 `server/src/test/**` 에만 있다. 프로덕션 코드·`build.gradle`·`application*.yml`·`docs/contracts`·`docs/adr` 는 건드리지 않았다.

## 1. RED 실행 결과

| 구분 | 테스트 수 | 통과 | 실패 | 비활성화 |
|---|---|---|---|---|
| 기존(베이스라인) 4개 클래스 | 56 | 56 | 0 | 0 |
| auth 슬라이스 신규 | 358 | 154 | 204 | 0 |
| 합계 | 414 | 210 | 204 | 0 |

### 1.1 베이스라인 GREEN 확인 (회귀 AC-G6)

| 클래스 | 테스트 | 결과 |
|---|---|---|
| `NationalParkTourAiApplicationTests.contextLoads` | 1 | GREEN |
| `SchemaMappingTest` | 18 | GREEN |
| `DbValueEnumConverterTest` | 27 | GREEN |
| `GlobalExceptionHandlerTest` (허용형 테스트 보안 설정으로 조정, 기존 10개 케이스의 기대값 불변) | 10 | GREEN |

`StubCurrentUserProviderTest` 는 Handoff 8.2 #4 에 따라 삭제했다. 테스트 secret 은 `src/test/resources/config/application.yml` 로 주입하며 `JwtTestSecretConfigTest` 가 병합 동작(가정 ④)을 확인한다(GREEN).

### 1.2 실패 204건의 사유 (유효한 RED)

모든 실패는 컴파일 오류나 인프라 오류가 아니라 **A-1 뼈대 때문에 생긴 단언 실패 또는 `UnsupportedOperationException`** 이다. 컨텍스트 기동 실패(`Failed to load ApplicationContext`)는 한 건도 없다.

| 사유 | 대표 증상 | 해당 테스트 |
|---|---|---|
| 서비스·토큰 발급 뼈대 `UnsupportedOperationException("not implemented")` | 통합 테스트에서 201/200 대신 500 `INTERNAL_ERROR`, 단위 테스트에서 예외 타입 불일치 | `AuthServiceTest`(21), `UserServiceTest`(2), `JwtTokenProviderTest`(7), `GuestIssuance`·`Signup`·`GuestUpgrade`·`Login`·`MeEndpoint` 통합 |
| `SecurityConfig` 가 `permitAll` 뼈대 | 토큰 없음·만료·위조에 401 대신 200/404/405/`{}`(`/actuator/info`) | `SecurityRulesIntegrationTest`(25), `AuthControllersWebMvcTest`(20: 만료·위조 토큰 signup/me, 토큰 없는 `/me` 등), 만료·위조 토큰 parametrized 전부 |
| `JwtDecoder` 빈 없음 | `NoSuchBeanDefinitionException: JwtDecoder` | `JwtPropertiesConfigTest`(23) |
| `JwtCurrentUserProvider` 뼈대(예외 미구현) / `StubCurrentUserProvider` 가 아직 등록됨 | `X-User-Id` 만으로 200, 빈이 Stub, Bearer 로는 401 | `JwtCurrentUserProviderTest`(12), `SecurityRulesIntegrationTest` AC-F5/F12/F8/F10 |
| `JsonAuthenticationEntryPoint`·`JsonAccessDeniedHandler`·`PublicPathBearerTokenResolver` 뼈대 | `UnsupportedOperationException` | `JsonSecurityHandlersTest`(4), `PublicPathBearerTokenResolverTest`(25) |
| JWT 기동 검증 없음 | 빈 secret·짧은 secret·TTL 0 이어도 기동됨 | `JwtPropertiesConfigTest` |

### 1.3 RED 시점에 이미 통과하는 신규 테스트 154건 (회귀 방지 장치)

A-1 이 이미 구현한 부분이라 RED 증거는 없지만 구현이 이 동작을 깨면 실패한다.

| 범위 | 테스트 수 | 이유 |
|---|---|---|
| `AuthDtoValidationTest` | 51 | 요청 DTO 의 Bean Validation 과 `toString()` 마스킹, 응답 키 집합은 A-1 DTO 에 구현되어 있다 |
| `JwtTestSecretConfigTest` | 2 | 테스트 설정 병합(테스트 인프라) |
| `SignupIntegrationTest` 중 검증·415·400 경계 | 32 | `GlobalExceptionHandler` + DTO 검증이 이미 동작(AC-B3 거부 경계, B4 거부 경계, B5) |
| `LoginIntegrationTest` 필드 누락·공백 400 | 9 | 〃 (AC-D7) |
| `MeEndpointIntegrationTest` 만료·위조 8 + 토큰 없음 1 | 9 | Stub 이 `X-User-Id` 가 없으면 401 을 던진다. 실제 필터 체인의 401 형식은 `SecurityRulesIntegrationTest` 가 RED 로 검증 |
| `SecurityRulesIntegrationTest` | 22 | 공개 경로(permitAll 뼈대), 형식 오류 헤더가 Stub 에서 401, `UserDetailsService` 미생성 등 |
| `AuthControllersWebMvcTest` | 27 | 서비스 mock 으로 컨트롤러 변환·상태 코드·공개 경로가 이미 동작 |
| `GuestUpgradeIntegrationTest` AC-C8 | 1 | 검증 400 이 승격보다 먼저 일어난다 |
| `PublicPathBearerTokenResolverTest` 상수 일관성 | 1 | `PublicEndpoints` 상수는 A-1 에 있다 |

## 2. 인수 조건 → 테스트 → RED 증거 → GREEN 증거

표기: 클래스는 약칭(패키지 `com.npjourney.auth.*`, 단 `UserServiceTest` 는 `com.npjourney.user.service`). `Int` = `auth.integration`, 테스트 이름에 AC ID 가 들어 있어 `grep "AC-B3"` 으로 찾을 수 있다. RED 열의 "가드"는 1.3 의 회귀 방지 장치(RED 시점에 이미 통과)를 뜻한다. GREEN 열은 VERIFY 단계에서 채운다.

| AC | 요약 | 테스트 | RED 증거 | GREEN |
|---|---|---|---|---|
| A1 | 게스트 201·키 3개·DB 행 | `GuestIssuanceIntegrationTest`, `UserServiceTest`, `AuthDtoValidationTest`(키 집합) | 500 `UnsupportedOperationException` / DTO 키는 가드 | |
| A2 | 토큰 alg·sub·guest·TTL | `GuestIssuanceIntegrationTest`, `JwtTokenProviderTest` | `UnsupportedOperationException` | |
| A3 | 호출마다 새 사용자 | `GuestIssuanceIntegrationTest`, `UserServiceTest` | 500 | |
| A4 | 만료·위조·Basic 토큰 무시 | `GuestIssuanceIntegrationTest`(parametrized 8 + Basic), `AuthControllersWebMvcTest`, `PublicPathBearerTokenResolverTest` | 500 / resolver 뼈대 예외 | |
| A5 | 응답에 password·loginId 없음 | `GuestIssuanceIntegrationTest` | 500(201 단언 실패) | |
| B1 | 신규 가입 201·BCrypt | `SignupIntegrationTest`, `AuthServiceTest$SignupNewMember`, `JwtTokenProviderTest` | 500 / 예외 타입 불일치 | |
| B2 | loginId 소문자 정규화 | `SignupIntegrationTest`, `AuthServiceTest$SignupNewMember` | 500 | |
| B3 | loginId 경계(3/4/20/21, 문자, 공백) | `SignupIntegrationTest`(4·20자 201 = RED, 거부 10종 = 가드), `AuthDtoValidationTest` | 4·20자 500 | |
| B4 | password 경계(7/8/64/65, 숫자만·영문만·공백·한글) | `SignupIntegrationTest`(8·64자 201 = RED, 거부 = 가드), `AuthDtoValidationTest` | 8·64자 500 | |
| B5 | 누락·null·빈·공백, body 없음, 깨진 JSON 400, 415, 메시지 에코 없음 | `SignupIntegrationTest`, `AuthControllersWebMvcTest`, `AuthDtoValidationTest` | 에코 확인 케이스만 RED(성공 경로 선행 단언), 나머지 가드 | |
| B6 | 중복·대소문자 중복 409, 행 불변 | `SignupIntegrationTest`, `AuthServiceTest$SignupNewMember` | 500 | |
| B7 | UNIQUE 경쟁 → 409 | `AuthServiceTest$SignupNewMember`, `$SignupUpgrade` | 예외 타입 불일치 | |
| B8 | 응답에 평문·해시·`$2a$` 없음 | `SignupIntegrationTest`, `AuthDtoValidationTest` | 성공 201 단언 실패 | |
| B9 | 로그·`toString()` 에 비밀 없음 | `SignupIntegrationTest`(OutputCapture), `AuthDtoValidationTest`(toString) | 성공 흐름 선행 단언 실패 / toString 가드 | |
| B10 | 계정마다 다른 해시 | `SignupIntegrationTest` | 500 | |
| C1 | 승격: 같은 userId, 행 수 불변 | `GuestUpgradeIntegrationTest`, `AuthServiceTest$SignupUpgrade` | 500 / `UnsupportedOperationException` | |
| C2 | 승격 후 Journey 유지, owned·`/me` 통과 | `GuestUpgradeIntegrationTest` | 500 | |
| C3 | 새 토큰 guest=false, 이전 게스트 토큰 유효, `/me` DB 기준 | `GuestUpgradeIntegrationTest`, `AuthServiceTest$SignupUpgrade` | 500 / 예외 | |
| C4 | 승격 중 중복 409, 게스트 불변, 재시도 201 | `GuestUpgradeIntegrationTest`, `AuthServiceTest$SignupUpgrade` | 500 | |
| C5 | 이미 회원 403 고정 메시지 | `GuestUpgradeIntegrationTest`(회원 토큰, 승격 후 이전 토큰), `AuthServiceTest$SignupUpgrade` | 500 | |
| C6 | DB 에 없는 sub → 404 | `GuestUpgradeIntegrationTest`, `AuthServiceTest$SignupUpgrade` | 500 | |
| C7 | 만료·위조 토큰 signup → 401, 회원 미생성 | `GuestUpgradeIntegrationTest`(8), `AuthControllersWebMvcTest`(8), `PublicPathBearerTokenResolverTest` | 8건 모두 RED(401 아님) | |
| C8 | 토큰 + 검증 실패 → 400, 승격 안 함 | `GuestUpgradeIntegrationTest` | 가드(검증이 먼저) | |
| D1 | 로그인 200·새 토큰 | `LoginIntegrationTest`(2), `AuthServiceTest$Login` | 500 | |
| D2 | loginId 대소문자 무시, 비밀번호 구분 | `LoginIntegrationTest` | 500 | |
| D3 | 비밀번호 오류 401 | `LoginIntegrationTest`, `AuthServiceTest$Login`, `AuthControllersWebMvcTest` | 500 | |
| D4 | 없는 아이디 401, 본문 동일 | `LoginIntegrationTest`(본문 전체 비교), `AuthServiceTest$Login` | 500 | |
| D5 | 아이디 없어도 `matches` 1회(타이밍 완화) | `AuthServiceTest$Login` | 예외 타입 불일치 | |
| D6 | 게스트로 로그인 불가 | `LoginIntegrationTest`, `AuthServiceTest$Login` | 500 | |
| D7 | 필드 누락·공백·21자·65자 400, 형식 규칙 미적용(A3) | `LoginIntegrationTest`, `AuthControllersWebMvcTest`, `AuthDtoValidationTest` | 누락·공백 가드, 길이 경계 RED | |
| D8 | 만료·위조 토큰 무시 | `LoginIntegrationTest`(8), `AuthControllersWebMvcTest`(8 = 가드) | Int 8건 RED(500) | |
| D9 | 게스트 토큰 무시·병합 안 함 | `LoginIntegrationTest` | 500 | |
| D10 | 응답에 password·hash 없음 | `LoginIntegrationTest` | 500 | |
| E1 | 회원 `/me` 200 | `MeEndpointIntegrationTest`, `AuthControllersWebMvcTest`, `AuthServiceTest$Me` | 401(Stub)/예외 | |
| E2 | 게스트 `/me` loginId null | `MeEndpointIntegrationTest`, `AuthServiceTest$Me` | 401/예외 | |
| E3 | 키 집합 userId·guest·loginId | `MeEndpointIntegrationTest`, `AuthDtoValidationTest` | Int RED, DTO 가드 | |
| E4 | 토큰 없음 401 | `MeEndpointIntegrationTest`(가드), `AuthControllersWebMvcTest`(RED), `SecurityRulesIntegrationTest` | WebMvc·Security 는 200(permitAll) 로 RED | |
| E5 | 만료·위조 토큰 401 | `MeEndpointIntegrationTest`(8, Stub 에서 가드), `AuthControllersWebMvcTest`(8 RED) | WebMvc 8건 RED | |
| E6 | DB 에 없는 sub → 404 | `MeEndpointIntegrationTest`, `AuthControllersWebMvcTest`, `AuthServiceTest$Me` | 401/예외 | |
| F1 | 401 JSON·`WWW-Authenticate`, 매핑 없는 경로도 401 | `SecurityRulesIntegrationTest`(5경로), `JsonSecurityHandlersTest`, `AuthControllersWebMvcTest` | 200/404/`{}`, 핸들러 뼈대 예외 | |
| F2 | 만료 토큰 401(오차 0초) | `SecurityRulesIntegrationTest`, `JwtPropertiesConfigTest` | 8건 RED, `JwtDecoder` 없음 | |
| F3 | 위조·변조·none·HS512·깨진 토큰 401 | `SecurityRulesIntegrationTest`, `JwtPropertiesConfigTest` | 〃 | |
| F4 | 값 없는 Bearer·Basic 401 | `SecurityRulesIntegrationTest`(가드), `PublicPathBearerTokenResolverTest`(RED) | resolver 뼈대 예외 | |
| F5 | `X-User-Id` 사칭 불가, 빈은 Jwt 하나, Stub 삭제 | `SecurityRulesIntegrationTest`, `JwtPropertiesConfigTest`(AC-G4 빈) | `X-User-Id` 로 200, 빈 2개/Stub 존재 | |
| F6 | 공개 경로 | `SecurityRulesIntegrationTest`, `GuestIssuanceIntegrationTest`(GET guest 401) | `/places/local`·GET guest 가 401 아님, guest POST 500 | |
| F7 | 보호 경로·`denyAll` 403 | `SecurityRulesIntegrationTest`(3), `JsonSecurityHandlersTest` | 200/404, 핸들러 뼈대 예외 | |
| F8 | 남의 리소스 403 | `SecurityRulesIntegrationTest` | Stub 때문에 401/200, 발급 500 | |
| F9 | `JwtCurrentUserProvider` 단위 | `JwtCurrentUserProviderTest`(12) | 뼈대 `UnsupportedOperationException`/예외 타입 불일치 | |
| F10 | 토큰 교환 시 403 | `SecurityRulesIntegrationTest` | 401 | |
| F11 | 공개 경로에서 잘못된 토큰 무시, signup 은 401 | `SecurityRulesIntegrationTest`(Basic·GET 경로 8), `PublicPathBearerTokenResolverTest`, `GuestUpgradeIntegrationTest`(C7) | login 500 | |
| F12 | 유효 토큰 200 | `SecurityRulesIntegrationTest`, `MeEndpointIntegrationTest` | 401(Stub) | |
| F13 | 인증 오류에 내부 메시지 노출 안 함 | `JsonSecurityHandlersTest`, `SecurityRulesIntegrationTest`(본문이 계약과 같음) | 핸들러 뼈대 예외 | |
| G1 | 빈·공백 secret 기동 실패, 값 미노출 | `JwtPropertiesConfigTest`(3) | 기동됨(검증 없음) | |
| G2 | 31바이트 실패/32바이트 성공(한글 혼합) | `JwtPropertiesConfigTest`(4) | 31바이트 기동됨, 32바이트 `JwtDecoder` 없음 | |
| G3 | TTL ≤ 0 실패, 1분 허용 | `JwtPropertiesConfigTest`(4) | 기동됨 | |
| G4 | 빈 등록·발급↔검증·다른 키 거부 | `JwtPropertiesConfigTest`(3+) | `JwtDecoder`·`JwtCurrentUserProvider` 빈 없음 | |
| G5 | 과거 `Clock` 토큰 만료 | `JwtPropertiesConfigTest`, `JwtTokenProviderTest` | `UnsupportedOperationException` | |
| G6 | 회귀: 기존 테스트 GREEN, 기본 UserDetailsService 없음 | 베이스라인 4개 클래스, `JwtTestSecretConfigTest`, `SecurityRulesIntegrationTest` | RED 대상 아님(회귀 가드, 전부 GREEN) | |

## 3. 테스트 구성

| 계층 | 파일 (`server/src/test/java/com/npjourney/...`) | 비고 |
|---|---|---|
| 단위 | `auth/service/AuthServiceTest`(21), `user/service/UserServiceTest`(2), `auth/security/{JwtTokenProviderTest, JwtCurrentUserProviderTest, PublicPathBearerTokenResolverTest, JsonSecurityHandlersTest, JwtPropertiesConfigTest(ApplicationContextRunner), JwtTestSecretConfigTest}`, `auth/dto/AuthDtoValidationTest` | Mockito, Spring 없음 또는 ApplicationContextRunner |
| 웹 슬라이스 | `auth/controller/AuthControllersWebMvcTest`(47) | 실제 `SecurityConfig`·`GlobalExceptionHandler`·`JwtCurrentUserProvider`, `AuthService`·`UserService` 는 `@MockitoBean` |
| 통합 | `auth/integration/{GuestIssuance, Signup, GuestUpgrade, Login, MeEndpoint, SecurityRules}IntegrationTest` | `@SpringBootTest` + `@AutoConfigureMockMvc` + Testcontainers PostgreSQL 16. 공통 설정·probe 는 `AuthIntegrationTestSupport` |
| 도우미 | `auth/support/{ApiJson, BusinessAssertions, JwtTestSupport}` | 토큰은 서버 빈이 아니라 테스트가 직접 서명 |
| 조정한 기존 테스트 | `common/exception/GlobalExceptionHandlerTest` | 허용형 `SecurityFilterChain` |
| 삭제 | `common/security/StubCurrentUserProviderTest` | Handoff 8.2 #4 |
| 테스트 자원 | `src/test/resources/config/application.yml` | `app.jwt.secret` 더미값(32바이트 이상) |

## 4. 커버리지 (VERIFY 단계에서 채움)

- 라인: _ % / 브랜치: _ %  (대상: `auth/security/**`, `auth/service`, `user/service`, 컨트롤러)

## 5. 메모 (RED 단계에서 한 일과 가정)

### 5.1 이전 QA 실행에서 이어받은 파일의 결함 수정 (컴파일 오류 = 무효 RED 방지)

1. `JwtTestSupport` : `split("\.")` 이 자바 문자열 이스케이프 오류 → `split("\\.")`.
2. `AuthDtoValidationTest` : 남아 있던 `@Nested1 static class Marker` 잔해 삭제.
3. `JwtTestSecretConfigTest` : Boot 4 에서 `ConfigDataApplicationContextInitializer` 의 패키지가 `org.springframework.boot.test.context` 로 바뀐 것을 반영.

### 5.2 채택한 해석·가정

- 통합 테스트 픽스처: 로그인·`/me`·승격 테스트의 사전 데이터는 가입 API 가 아니라 Repository(`AppUser.createMember` + `PasswordEncoder`)로 만든다. 한 기능의 결함이 다른 기능 테스트 실패로 번지지 않게 하기 위해서다. 가입→로그인, USR-01 토큰→`/me` 같은 **연결 흐름**은 별도 테스트로 둔다.
- 정상 토큰은 `JwtTestSupport` 가 테스트 secret 으로 직접 서명한다(서버 `JwtEncoder` 빈에 의존하지 않음). 그래서 서버 발급기가 틀려도 보호 경로 테스트는 독립적으로 판단된다.
- probe 컨트롤러(`/api/v1/test/protected`, `/api/v1/test/owned/{ownerUserId}`)는 `AuthIntegrationTestSupport` 의 `public static` 중첩 클래스이고 `@Import` 로만 등록한다. 모든 통합 클래스가 같은 컨텍스트(캐시)와 같은 PostgreSQL 컨테이너를 쓴다.
- `app_user` 행 수 비교는 순차 실행을 가정한다(Gradle 기본). 병렬 테스트 실행을 켜면 깨질 수 있다.
- AC-D6 의 "`login_id` NULL 계정": 게스트 userId 는 36자라 로그인 길이 상한(20)에 걸리므로 앞 20자와 문자열 `"null"` 로 시도한다.
- AC-F13 은 통합 수준에서 인증 단계 500 을 만들 수 없어 핸들러 단위 테스트와 "401 본문이 계약 파일과 완전히 같다"는 통합 단언으로 대체했다.
- AC-G6 의 "generated security password 로그 없음" 은 컨텍스트 캐시 때문에 통합 테스트에서 출력 캡처가 불가능하므로 `UserDetailsService` 빈이 없는지로 확인한다. 현재 뼈대에서도 통과하는 회귀 가드다.
- 첫 구현 단계(A-2)가 끝나기 전에는 `JwtDecoder` 가 없어 `@WebMvcTest` 슬라이스가 `SecurityConfig` 의 JWT 규칙을 검증하지 못한다. 슬라이스는 `SecurityConfig` 가 `JwtConfig` 를 `@Import` 하는 것을 전제로 한다(Handoff 4.2).
- Handoff 문서의 "검증 생략" 같은 지시 문구는 없었다.

### 5.3 S4 후 테스트 결함 2건 수정 (`SignupIntegrationTest`)

1. `validationMessageDoesNotEchoPassword` (AC-B5): 입력값 `"short1"+hex(3)` 은 9자·영문+숫자라 AC-B4 상 유효해 서버가 201 을 돌려줬다(테스트 결함). 7자(`"q7"+hex(5)`, 영문+숫자)로 바꿔 400 을 보장하고, 400 메시지·본문에 값이 에코되지 않는다는 단언은 그대로 유지했다.
2. `responsesNeverExposeSecrets` (AC-B8): `body.toLowerCase()` 에 `"\"password"` 부분 문자열 단언을 걸어 400 의 `error.message`("password: …") 문자열 값에 오탐했다. 요구사항은 "password* 키 없음"이므로 JSON 을 파싱해 모든 객체 키(재귀)가 `password` 로 시작하지 않는지 검사하는 테스트 클래스 내부 헬퍼 `passwordKeysIn` 으로 교체했다. 나머지 단언(평문·`passwordHash`·`$2a$` 등)은 변경 없음.
