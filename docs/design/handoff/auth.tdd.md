# TDD Evidence: auth (게스트·회원가입·로그인·JWT 인증)

- 슬라이스: `auth` · 기준 문서: `docs/design/handoff/auth.handoff.md` (인수 조건 58개, 6.2절)
- 모드: **RED 완료 → VERIFY 완료 (S7, QA Verdict PASS)**. GREEN 열·커버리지·Verdict 는 6절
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

표기: 클래스는 약칭(패키지 `com.npjourney.auth.*`, 단 `UserServiceTest` 는 `com.npjourney.user.service`). `Int` = `auth.integration`, 테스트 이름에 AC ID 가 들어 있어 `grep "AC-B3"` 으로 찾을 수 있다. RED 열의 "가드"는 1.3 의 회귀 방지 장치(RED 시점에 이미 통과)를 뜻한다. GREEN 열은 S7 VERIFY 에서 채웠다(PASS = 매핑된 테스트가 모두 존재하고 `./gradlew check --rerun-tasks` 에서 통과, 약함·대체는 괄호로 표시).

| AC | 요약 | 테스트 | RED 증거 | GREEN |
|---|---|---|---|---|
| A1 | 게스트 201·키 3개·DB 행 | `GuestIssuanceIntegrationTest`, `UserServiceTest`, `AuthDtoValidationTest`(키 집합) | 500 `UnsupportedOperationException` / DTO 키는 가드 | PASS |
| A2 | 토큰 alg·sub·guest·TTL | `GuestIssuanceIntegrationTest`, `JwtTokenProviderTest` | `UnsupportedOperationException` | PASS |
| A3 | 호출마다 새 사용자 | `GuestIssuanceIntegrationTest`, `UserServiceTest` | 500 | PASS |
| A4 | 만료·위조·Basic 토큰 무시 | `GuestIssuanceIntegrationTest`(parametrized 8 + Basic), `AuthControllersWebMvcTest`, `PublicPathBearerTokenResolverTest` | 500 / resolver 뼈대 예외 | PASS |
| A5 | 응답에 password·loginId 없음 | `GuestIssuanceIntegrationTest` | 500(201 단언 실패) | PASS |
| B1 | 신규 가입 201·BCrypt | `SignupIntegrationTest`, `AuthServiceTest$SignupNewMember`, `JwtTokenProviderTest` | 500 / 예외 타입 불일치 | PASS |
| B2 | loginId 소문자 정규화 | `SignupIntegrationTest`, `AuthServiceTest$SignupNewMember` | 500 | PASS |
| B3 | loginId 경계(3/4/20/21, 문자, 공백) | `SignupIntegrationTest`(4·20자 201 = RED, 거부 10종 = 가드), `AuthDtoValidationTest` | 4·20자 500 | PASS |
| B4 | password 경계(7/8/64/65, 숫자만·영문만·공백·한글) | `SignupIntegrationTest`(8·64자 201 = RED, 거부 = 가드), `AuthDtoValidationTest` | 8·64자 500 | PASS |
| B5 | 누락·null·빈·공백, body 없음, 깨진 JSON 400, 415, 메시지 에코 없음 | `SignupIntegrationTest`, `AuthControllersWebMvcTest`, `AuthDtoValidationTest` | 에코 확인 케이스만 RED(성공 경로 선행 단언), 나머지 가드 | PASS |
| B6 | 중복·대소문자 중복 409, 행 불변 | `SignupIntegrationTest`, `AuthServiceTest$SignupNewMember` | 500 | PASS |
| B7 | UNIQUE 경쟁 → 409 | `AuthServiceTest$SignupNewMember`, `$SignupUpgrade` | 예외 타입 불일치 | PASS |
| B8 | 응답에 평문·해시·`$2a$` 없음 | `SignupIntegrationTest`, `AuthDtoValidationTest` | 성공 201 단언 실패 | PASS |
| B9 | 로그·`toString()` 에 비밀 없음 | `SignupIntegrationTest`(OutputCapture), `AuthDtoValidationTest`(toString) | 성공 흐름 선행 단언 실패 / toString 가드 | PASS (약함: 콘솔 출력 캡처 부정 단언이라 로깅이 꺼져 있으면 항상 통과. toString 마스킹은 DTO 테스트가 직접 검증) |
| B10 | 계정마다 다른 해시 | `SignupIntegrationTest` | 500 | PASS |
| C1 | 승격: 같은 userId, 행 수 불변 | `GuestUpgradeIntegrationTest`, `AuthServiceTest$SignupUpgrade` | 500 / `UnsupportedOperationException` | PASS |
| C2 | 승격 후 Journey 유지, owned·`/me` 통과 | `GuestUpgradeIntegrationTest` | 500 | PASS |
| C3 | 새 토큰 guest=false, 이전 게스트 토큰 유효, `/me` DB 기준 | `GuestUpgradeIntegrationTest`, `AuthServiceTest$SignupUpgrade` | 500 / 예외 | PASS |
| C4 | 승격 중 중복 409, 게스트 불변, 재시도 201 | `GuestUpgradeIntegrationTest`, `AuthServiceTest$SignupUpgrade` | 500 | PASS |
| C5 | 이미 회원 403 고정 메시지 | `GuestUpgradeIntegrationTest`(회원 토큰, 승격 후 이전 토큰), `AuthServiceTest$SignupUpgrade` | 500 | PASS |
| C6 | DB 에 없는 sub → 404 | `GuestUpgradeIntegrationTest`, `AuthServiceTest$SignupUpgrade` | 500 | PASS |
| C7 | 만료·위조 토큰 signup → 401, 회원 미생성 | `GuestUpgradeIntegrationTest`(8), `AuthControllersWebMvcTest`(8), `PublicPathBearerTokenResolverTest` | 8건 모두 RED(401 아님) | PASS |
| C8 | 토큰 + 검증 실패 → 400, 승격 안 함 | `GuestUpgradeIntegrationTest` | 가드(검증이 먼저) | PASS |
| D1 | 로그인 200·새 토큰 | `LoginIntegrationTest`(2), `AuthServiceTest$Login` | 500 | PASS |
| D2 | loginId 대소문자 무시, 비밀번호 구분 | `LoginIntegrationTest` | 500 | PASS |
| D3 | 비밀번호 오류 401 | `LoginIntegrationTest`, `AuthServiceTest$Login`, `AuthControllersWebMvcTest` | 500 | PASS |
| D4 | 없는 아이디 401, 본문 동일 | `LoginIntegrationTest`(본문 전체 비교), `AuthServiceTest$Login` | 500 | PASS |
| D5 | 아이디 없어도 `matches` 1회(타이밍 완화) | `AuthServiceTest$Login` | 예외 타입 불일치 | PASS (약함: Mockito 로 `matches` 호출 여부만 확인, 실제 응답 시간은 검증하지 않음. AC 문구가 호출 1회라 충족) |
| D6 | 게스트로 로그인 불가 | `LoginIntegrationTest`, `AuthServiceTest$Login` | 500 | PASS |
| D7 | 필드 누락·공백·21자·65자 400, 형식 규칙 미적용(A3) | `LoginIntegrationTest`, `AuthControllersWebMvcTest`, `AuthDtoValidationTest` | 누락·공백 가드, 길이 경계 RED | PASS |
| D8 | 만료·위조 토큰 무시 | `LoginIntegrationTest`(8), `AuthControllersWebMvcTest`(8 = 가드) | Int 8건 RED(500) | PASS |
| D9 | 게스트 토큰 무시·병합 안 함 | `LoginIntegrationTest` | 500 | PASS |
| D10 | 응답에 password·hash 없음 | `LoginIntegrationTest` | 500 | PASS |
| E1 | 회원 `/me` 200 | `MeEndpointIntegrationTest`, `AuthControllersWebMvcTest`, `AuthServiceTest$Me` | 401(Stub)/예외 | PASS |
| E2 | 게스트 `/me` loginId null | `MeEndpointIntegrationTest`, `AuthServiceTest$Me` | 401/예외 | PASS |
| E3 | 키 집합 userId·guest·loginId | `MeEndpointIntegrationTest`, `AuthDtoValidationTest` | Int RED, DTO 가드 | PASS |
| E4 | 토큰 없음 401 | `MeEndpointIntegrationTest`(가드), `AuthControllersWebMvcTest`(RED), `SecurityRulesIntegrationTest` | WebMvc·Security 는 200(permitAll) 로 RED | PASS |
| E5 | 만료·위조 토큰 401 | `MeEndpointIntegrationTest`(8, Stub 에서 가드), `AuthControllersWebMvcTest`(8 RED) | WebMvc 8건 RED | PASS |
| E6 | DB 에 없는 sub → 404 | `MeEndpointIntegrationTest`, `AuthControllersWebMvcTest`, `AuthServiceTest$Me` | 401/예외 | PASS |
| F1 | 401 JSON·`WWW-Authenticate`, 매핑 없는 경로도 401 | `SecurityRulesIntegrationTest`(5경로), `JsonSecurityHandlersTest`, `AuthControllersWebMvcTest` | 200/404/`{}`, 핸들러 뼈대 예외 | PASS |
| F2 | 만료 토큰 401(오차 0초) | `SecurityRulesIntegrationTest`, `JwtPropertiesConfigTest` | 8건 RED, `JwtDecoder` 없음 | PASS |
| F3 | 위조·변조·none·HS512·깨진 토큰 401 | `SecurityRulesIntegrationTest`, `JwtPropertiesConfigTest` | 〃 | PASS |
| F4 | 값 없는 Bearer·Basic 401 | `SecurityRulesIntegrationTest`(가드), `PublicPathBearerTokenResolverTest`(RED) | resolver 뼈대 예외 | PASS |
| F5 | `X-User-Id` 사칭 불가, 빈은 Jwt 하나, Stub 삭제 | `SecurityRulesIntegrationTest`, `JwtPropertiesConfigTest`(AC-G4 빈) | `X-User-Id` 로 200, 빈 2개/Stub 존재 | PASS |
| F6 | 공개 경로 | `SecurityRulesIntegrationTest`, `GuestIssuanceIntegrationTest`(GET guest 401) | `/places/local`·GET guest 가 401 아님, guest POST 500 | PASS |
| F7 | 보호 경로·`denyAll` 403 | `SecurityRulesIntegrationTest`(3), `JsonSecurityHandlersTest` | 200/404, 핸들러 뼈대 예외 | PASS |
| F8 | 남의 리소스 403 | `SecurityRulesIntegrationTest` | Stub 때문에 401/200, 발급 500 | PASS |
| F9 | `JwtCurrentUserProvider` 단위 | `JwtCurrentUserProviderTest`(12) | 뼈대 `UnsupportedOperationException`/예외 타입 불일치 | PASS |
| F10 | 토큰 교환 시 403 | `SecurityRulesIntegrationTest` | 401 | PASS |
| F11 | 공개 경로에서 잘못된 토큰 무시, signup 은 401 | `SecurityRulesIntegrationTest`(Basic·GET 경로 8), `PublicPathBearerTokenResolverTest`, `GuestUpgradeIntegrationTest`(C7) | login 500 | PASS |
| F12 | 유효 토큰 200 | `SecurityRulesIntegrationTest`, `MeEndpointIntegrationTest` | 401(Stub) | PASS |
| F13 | 인증 오류에 내부 메시지 노출 안 함 | `JsonSecurityHandlersTest`, `SecurityRulesIntegrationTest`(본문이 계약과 같음) | 핸들러 뼈대 예외 | PASS (대체: 핸들러 단위 + 401 본문=계약 비교. 인증 단계 500 은 통합에서 재현 불가) |
| G1 | 빈·공백 secret 기동 실패, 값 미노출 | `JwtPropertiesConfigTest`(3) | 기동됨(검증 없음) | PASS |
| G2 | 31바이트 실패/32바이트 성공(한글 혼합) | `JwtPropertiesConfigTest`(4) | 31바이트 기동됨, 32바이트 `JwtDecoder` 없음 | PASS |
| G3 | TTL ≤ 0 실패, 1분 허용 | `JwtPropertiesConfigTest`(4) | 기동됨 | PASS |
| G4 | 빈 등록·발급↔검증·다른 키 거부 | `JwtPropertiesConfigTest`(3+) | `JwtDecoder`·`JwtCurrentUserProvider` 빈 없음 | PASS |
| G5 | 과거 `Clock` 토큰 만료 | `JwtPropertiesConfigTest`, `JwtTokenProviderTest` | `UnsupportedOperationException` | PASS |
| G6 | 회귀: 기존 테스트 GREEN, 기본 UserDetailsService 없음 | 베이스라인 4개 클래스, `JwtTestSecretConfigTest`, `SecurityRulesIntegrationTest` | RED 대상 아님(회귀 가드, 전부 GREEN) | PASS (대체: generated password 로그 대신 `UserDetailsService` 빈 부재로 확인) |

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

## 4. 커버리지

6절 참조. 라인 93.8%(510/544) / 브랜치 90.8%(69/76), jacoco 게이트(라인·브랜치 80%) 통과.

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

## 6. VERIFY 결과 (S7)

실행: `cd server && ./gradlew check --rerun-tasks` (BUILD SUCCESSFUL, 1m 30s, `jacocoTestCoverageVerification` 통과). 수치는 `build/test-results/test/*.xml` 23개 파일과 `build/reports/jacoco/test/jacocoTestReport.xml` 을 직접 합산했다.

### 6.1 테스트 실행

| 구분 | 총 | 통과 | 실패 | 에러 | 스킵·비활성화 |
|---|---|---|---|---|---|
| 합계 | 414 | 414 | 0 | 0 | 0 |
| 기존(베이스라인) 4개 클래스 | 56 | 56 | 0 | 0 | 0 |
| auth 슬라이스 신규 | 358 | 358 | 0 | 0 | 0 |

- `src/test/**` 에 `@Disabled`, `assumeTrue`, `assumeFalse`, `Assumptions`, `@EnabledIf`, `@DisabledIf`, `assumingThat` 은 없다(grep 0건).
- 기존 4개 클래스: `NationalParkTourAiApplicationTests` 1, `SchemaMappingTest` 18, `DbValueEnumConverterTest` 27, `GlobalExceptionHandlerTest` 10 모두 통과. `git diff 0088285 HEAD` 로 `GlobalExceptionHandlerTest` 변경은 `SecurityConfig` import 를 허용형 테스트 `SecurityFilterChain` 으로 바꾼 설정부뿐이고, 10개 `@Test` 본문과 기대값은 그대로임을 확인했다. 나머지 3개 클래스는 diff 없음. 삭제된 테스트는 Handoff 8.2 #4 에 따른 `StubCurrentUserProviderTest` 하나뿐이다.

### 6.2 커버리지 (jacoco, 분모는 build.gradle 의 coverageExcludes 적용)

| 대상 | 라인 | 브랜치 |
|---|---|---|
| 전체 | 510/544 (93.8%) | 69/76 (90.8%) |
| `auth/security` | 69/71 (97.2%) | 20/20 (100%) |
| `auth/service` | 31/31 (100%) | 16/16 (100%) |
| `auth/controller` | 5/5 (100%) | 2/2 (100%) |
| `user/service` | 2/2 (100%) | 해당 없음 |
| `user/controller` | 1/1 (100%) | 해당 없음 |
| `user/entity` | 22/22 (100%) | 해당 없음 |
| `common/exception` | 57/59 (96.6%) | 9/12 (75.0%) |

- 미커버 2줄: `JsonErrorResponses` 의 `IOException` catch(출력 스트림 쓰기 실패). 정상 경로에서 재현 불가이므로 허용한다.
- auth 대상 패키지는 모두 라인·브랜치 80% 이상이다. 80% 미만인 `journey/entity` 라인 77.8%(42/54), `common/exception` 브랜치 75.0%(9/12), `common/embeddable` 브랜치 50%(1/2), `common/enums` 브랜치 78.6% 는 auth 슬라이스 범위 밖의 기존 코드다(전체 게이트는 통과).

### 6.3 인수 조건 → 테스트 검증

- 58개 AC ID(A1~A5, B1~B10, C1~C8, D1~D10, E1~E6, F1~F13, G1~G6) 모두 `src/test/**` 에서 `AC-xx` 로 태깅된 테스트가 존재한다(grep 으로 확인, F3 은 `AC-F2·F3` 로 묶여 있음). 2절 GREEN 열은 58개 모두 PASS 다.
- 단언이 빈 껍데기이거나 항상 통과하는 테스트는 찾지 못했다. 표본으로 `AuthServiceTest`, `UserServiceTest`, `GuestUpgradeIntegrationTest`, `LoginIntegrationTest`, `SecurityRulesIntegrationTest`, `JwtPropertiesConfigTest`, `SignupIntegrationTest` 를 읽어 상태 코드, 오류 코드, 메시지, DB 행 불변, 토큰 claim 을 실제로 단언함을 확인했다.
- 약하거나 대체한 항목(Verdict 에는 영향 없음):

| AC | 내용 |
|---|---|
| B9 | 콘솔 출력 캡처 부정 단언이다. 로그가 안 찍히면 항상 통과한다. `toString()` 마스킹은 `AuthDtoValidationTest` 가 직접 검증한다. |
| D5 | 타이밍 완화를 `PasswordEncoder.matches` 호출(1회, 더미 해시)로만 확인한다. 실제 응답 시간은 검증하지 않는다. AC 문구와는 일치한다. |
| F13 | 인증 단계 500 을 통합에서 재현할 수 없어 핸들러 단위 테스트와 "401 본문 = 계약 JSON" 비교로 대체했다(5.2 에 기재된 해석). |
| G6 | "generated security password 로그 없음" 은 `UserDetailsService` 빈 부재 확인으로 대체했다(5.2 에 기재된 해석). |

### 6.4 계약 JSON 일치 확인

| 계약 | 비교 방식 | 사용 테스트 |
|---|---|---|
| `auth.guest.json` | 응답 `data` 키 집합 = 계약 `/responses/201/data` 키 집합 | `GuestIssuanceIntegrationTest`, `AuthControllersWebMvcTest`, `AuthDtoValidationTest` |
| `auth.signup.json` | 〃 `/responses/201/data` | `SignupIntegrationTest`, `AuthControllersWebMvcTest`, `AuthDtoValidationTest` |
| `auth.login.json` | 〃 `/responses/200/data` | `LoginIntegrationTest`, `AuthControllersWebMvcTest`, `AuthDtoValidationTest` |
| `auth.me.json` | 〃 `/responses/200/member/data`, `/guest/data` | `MeEndpointIntegrationTest`, `AuthDtoValidationTest` |
| `auth.error.json` | 401·403 응답 본문 전체를 계약 `/responses/401|403/body` 와 동일 비교, 401 의 `WWW-Authenticate: Bearer` 확인 | `SecurityRulesIntegrationTest`, `JsonSecurityHandlersTest` |

- 모든 성공·오류 응답은 `ApiJson.successData`/`error` 로 `ApiResultDto` 래퍼(`success`, `data`, `error{code,message}`)를 확인한다.
- 한계: 키 집합만 비교하므로 값 타입은 각 테스트의 개별 단언(`guest` boolean, `loginId` null 등)이 맡는다. 400·403·404·409 오류의 코드·메시지는 계약 파일을 직접 읽지 않고 `ErrorCode` 기본 메시지(및 C5 의 고정 메시지)와 비교한다. 계약 파일 값이 `ErrorCode` 와 일치함은 수동 대조로 확인했다(INVALID_REQUEST, UNAUTHORIZED, FORBIDDEN, USER_NOT_FOUND, DUPLICATE_LOGIN_ID, INVALID_CREDENTIALS 의 코드와 메시지). 제안: 이후 슬라이스에서 다른 계약 오류 항목도 파일에서 직접 비교하면 계약과 `ErrorCode` 의 괴리를 자동으로 잡을 수 있다(선택).

### 6.5 QA Verdict

**QA Verdict: PASS**

- 테스트 414/414 통과, 실패·에러·스킵·비활성화 0. 오케스트레이터 관측치(414건, 라인 93.8%, 브랜치 90.8%)를 `--rerun-tasks` 로 직접 재확인했다.
- 커버리지 라인 93.8% / 브랜치 90.8%, 대상 auth·user 패키지는 모두 80% 이상, jacoco 게이트 통과.
- 58개 AC 모두 매핑된 테스트가 존재하고 통과. 약함·대체 항목 4건(B9, D5, F13, G6)은 6.3 에 기록했고 AC 를 미검증으로 남기지 않는다.
- 회귀(AC-G6): 기존 4개 클래스 56건 통과, `GlobalExceptionHandlerTest` 10개 케이스 유지.
- 실패 항목 없음(귀속 Phase 해당 없음).
