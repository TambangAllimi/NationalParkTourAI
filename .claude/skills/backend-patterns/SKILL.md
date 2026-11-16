---
name: backend-patterns
description: Spring Boot backend architecture patterns — layered/Clean Architecture (controller, service, domain, repository, entity), Spring Data JPA repositories with domain mapping, N+1 and query optimization, @Transactional boundaries, Spring Cache, centralized exception handling with @RestControllerAdvice, retry and fallback for external APIs, Spring Security, @Async and after-commit processing, ports and adapters for LLM/map/weather clients, and logging with MDC. Use when building or reviewing Spring Boot services, repositories, transactions, caching, async jobs, or external-API integrations — even when the request is phrased as "서비스 계층", "Repository 구현", "N+1", "트랜잭션", "캐싱", "비동기 처리", or "외부 API 연동".
---

# Backend Development Patterns (Spring Boot)

확장 가능하고 유지보수하기 쉬운 Spring Boot 서버를 만들기 위한 아키텍처 패턴과 모범 사례입니다. ECC의 Node.js/Express/Next.js 패턴을 Spring 스택으로 옮겼습니다.

## 기술 전제

| 항목 | 기본값 | 비고 |
|---|---|---|
| 언어 | Java 17+ | DTO는 `record`, 도메인 모델은 불변 |
| 프레임워크 | Spring Boot (Web MVC) | 프로젝트의 Boot 버전을 확인하세요 (재시도 방식이 다름, 아래 참고) |
| 데이터 접근 | Spring Data JPA (복잡한 조회는 QueryDSL/MyBatis 선택) | JPA는 `entity/`와 Repository 구현체에서만 사용 |
| DB | PostgreSQL | 스키마는 DDL 파일로 관리 → `ddl-auto: validate` |
| 외부 연동 | `RestClient`, Spring AI(`LlmClient` 인터페이스 뒤에 숨김) | 지도·날씨·LLM은 모두 포트로 분리 |
| 캐시 | Spring Cache + Caffeine | Redis는 다중 인스턴스가 필요해질 때 도입 |
| 보일러플레이트 | Lombok은 선택(미확정) | 예시는 명시적 생성자 사용. Lombok을 쓰면 `@RequiredArgsConstructor`로 대체 |

상세 코드 예시는 `references/`에 있습니다. 규칙과 판단 기준은 이 문서로 충분하고, **구현할 때 코드를 확인해야 하면** 해당 절 끝의 안내를 따라 읽으세요.

- `references/persistence-patterns.md` — Repository, Database(프로젝션·N+1·트랜잭션), Caching
- `references/integration-patterns.md` — Filter, 예외 처리, 재시도·폴백, Ports & Adapters, Security, Async, Logging

관련 문서: HTTP 계약(URL·상태 코드·응답 래퍼·에러 코드)은 `api-design`, 계층 경계 강제와 에이전트 분업은 `backend-agent-team`, 테스트는 `tdd-workflow`, 공통 코딩 규칙은 `rules/code-style.md`를 따릅니다. 이 문서는 **구현 구조와 서버 측 패턴**만 다룹니다.

## When to Activate

- REST API의 Controller·Service·Repository 계층을 구현할 때
- 데이터베이스 쿼리를 최적화할 때 (N+1, 프로젝션, 인덱스, 커넥션 풀)
- 트랜잭션 경계를 설계하거나 외부 호출(LLM·지도·날씨)과 DB 작업을 함께 다룰 때
- 캐싱(Spring Cache, Redis, HTTP 캐시 헤더)을 추가할 때
- 비동기·백그라운드 작업(`@Async`, `@Scheduled`, 이벤트 리스너)을 구성할 때
- 예외 처리·입력 검증·재시도·폴백을 구조화할 때
- Filter, Interceptor, Spring Security 등 횡단 관심사를 구성할 때

## 레이어 구조와 의존성 규칙

```
src/main/java/com/example/{feature}/
├── controller/       # HTTP 변환만. 비즈니스 로직 없음
├── service/          # 유스케이스·트랜잭션 경계·예외 발생
├── domain/           # 순수 Java 도메인 모델 (불변, 행위 포함)
├── repository/       # 인터페이스(도메인이 요구하는 What) + 구현체(How)
├── entity/           # @Entity (DB 매핑, 외부 노출 금지)
├── dto/              # Request/Response record
└── infrastructure/   # 외부 API 어댑터, 캐시, 파일 저장소
```

| 계층 | 의존해도 되는 것 | 금지 |
|---|---|---|
| controller | service, dto | Repository·Entity 직접 사용, 비즈니스 로직 |
| service | domain, Repository 인터페이스, Port 인터페이스 | `jakarta.persistence.*`, `org.springframework.data.*`, SQL |
| domain | 순수 Java | Spring·JPA 어노테이션 |
| Repository 구현체 / entity | domain, Spring Data JPA | 비즈니스 정책 판단 |
| infrastructure | domain, Port 인터페이스, `RestClient` 등 | 비즈니스 정책 판단 |

- 의존성 방향은 `Domain ← Persistence`입니다. Service는 Repository **인터페이스**만 알고, 구현체를 모릅니다.
- `@Entity`를 Service·Controller로 노출하지 않습니다. 영속성 계층을 벗어날 때 도메인 모델로 변환합니다.
- 단순한 CRUD만 있는 기능에서 인터페이스 이중 구조가 과하다면 YAGNI에 따라 줄일 수 있지만, 팀의 경계 규칙(`backend-agent-team`)이 있으면 그것을 따릅니다.

## API Layer Patterns

### Thin Controller

Controller는 요청 검증과 응답 조립만 합니다. 규칙은 Service에, 오류 변환은 예외 핸들러에 둡니다.

```java
@RestController
@RequestMapping("/api/v1/themes")
public class ThemeController {

    private final ThemeService themeService;

    public ThemeController(ThemeService themeService) {
        this.themeService = themeService;
    }

    @GetMapping
    public ApiResultDto<List<ThemeCardResponseDto>> list(
            @RequestParam(required = false) String region) {
        return ApiResultDto.ok(themeService.findCards(region));
    }

    @PostMapping("/{themeId}/start")
    public ResponseEntity<ApiResultDto<SessionResponseDto>> start(
            @PathVariable Long themeId,
            @Valid @RequestBody ThemeStartRequestDto request) {
        SessionResponseDto created = themeService.start(themeId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResultDto.ok(created));
    }
}
```

- 요청 DTO는 `record` + Bean Validation(`@NotBlank`, `@NotNull`)으로 검증합니다. 외부 입력은 신뢰하지 않으며 조기에 실패합니다.
- URL·상태 코드·응답 래퍼 규칙은 `api-design`을 따릅니다.

## Repository Pattern

도메인이 필요한 저장·조회를 **인터페이스**로 선언하고, JPA 구현은 별도 계층에서 합니다.

```java
// repository/ — 순수 Java 인터페이스 (JPA 의존 없음)
public interface JourneyRepository {
    Optional<Journey> findById(UUID journeyId);
    List<Journey> findByUserId(String userId, JourneyStatus status);
    Journey save(Journey journey);
}
```

구성: `JourneyEntity`(`@Entity`, `toDomain()`/`fromDomain()`) + `JourneyJpaRepository`(`JpaRepository` 확장, 패키지 외부 비공개) + `JourneyRepositoryImpl`(`@Repository`, 인터페이스 구현·엔티티↔도메인 변환).

- 구현체가 **엔티티를 도메인으로 변환해서 반환**합니다. 저장할 때는 도메인에서 새 엔티티를 만듭니다.
- 도메인 모델은 불변이고, `save`는 저장된 도메인(생성된 ID 포함)을 반환합니다.
- 쿼리 메서드 이름이 길어지면 `@Query`(JPQL) 또는 QueryDSL Custom Repository로 옮기되, 구현체 계층 안에서만 사용합니다.
- DB 저장값과 API 표기값이 다른 enum(예: DB `계획중` ↔ API `PLANNING`)은 `AttributeConverter`로 변환합니다.
- 동시 수정이 우려되는 엔티티에는 `@Version`(낙관적 락)을 둡니다.

> 전체 예시(Entity, Converter, Spring Data 인터페이스, 구현체): `references/persistence-patterns.md` → "Repository Pattern"

## Service Layer Pattern

비즈니스 로직은 Service·Domain에 두고, **외부 호출은 트랜잭션 밖**에서, **저장은 짧은 트랜잭션**으로 처리합니다. 아래는 외부 API(지도)와 후속 비동기 작업(추천 이유 생성)이 걸린 유스케이스 예시입니다.

```java
// 오케스트레이터: 트랜잭션 없음 → 느린 외부 호출이 DB 커넥션을 붙잡지 않는다
@Service
public class JourneyOrchestrator {

    private final SessionReader sessionReader;
    private final CandidateSearchService candidateSearch;
    private final RouteClient routeClient;          // Port (지도 API)
    private final JourneyEngine journeyEngine;      // 순수 도메인 로직
    private final JourneyService journeyService;    // 짧은 트랜잭션 담당 (별도 빈)

    // 생성자 생략

    public JourneyResponseDto create(String sessionId) {
        SessionCondition condition = sessionReader.get(sessionId);
        List<Candidate> candidates = candidateSearch.search(condition);
        RouteMatrix routes = routeClient.calculate(condition.origin(), candidates);   // 외부 호출
        Journey assembled = journeyEngine.assemble(condition, candidates, routes);    // 순수 로직
        Journey saved = journeyService.save(assembled);                               // 짧은 트랜잭션
        return JourneyResponseDto.from(saved);
    }
}

@Service
public class JourneyService {

    private final JourneyRepository journeyRepository;
    private final ApplicationEventPublisher events;

    // 생성자 생략

    @Transactional
    public Journey save(Journey journey) {
        Journey saved = journeyRepository.save(journey);
        events.publishEvent(new JourneyCreatedEvent(saved.journeyId()));   // 커밋 후 처리용
        return saved;
    }

    @Transactional(readOnly = true)
    public Journey getOwned(UUID journeyId, String userId) {
        Journey journey = journeyRepository.findById(journeyId)
                .orElseThrow(() -> new ApiException(ErrorCode.JOURNEY_NOT_FOUND, "Journey를 찾을 수 없습니다."));
        journey.assertOwnedBy(userId);     // 소유권 검사 (아래 인가 절 참고)
        return journey;
    }
}
```

- 오케스트레이터와 트랜잭션 서비스를 **같은 클래스에 두지 않습니다.** 같은 클래스 안의 메서드 호출(self-invocation)은 프록시를 거치지 않아 `@Transactional`이 적용되지 않습니다.
- 이벤트는 **트랜잭션 안에서** 발행해야 `AFTER_COMMIT` 리스너가 동작합니다(아래 비동기 절).
- Service는 `ResponseEntity`나 HTTP 상태를 다루지 않고, `ApiException(ErrorCode)`만 던집니다.

## Middleware Pattern → Filter · Interceptor · AOP

요청/응답 처리 파이프라인은 용도에 따라 위치를 나눕니다.

| 목적 | 위치 | 예시 |
|---|---|---|
| 요청 ID·MDC, CORS 등 서블릿 수준 처리 | `OncePerRequestFilter` | RequestIdFilter |
| 인증·인가 | Spring Security `SecurityFilterChain` | 아래 인증 절 |
| 컨트롤러 진입 전후 검사 | `HandlerInterceptor` | 공통 헤더 검사 |
| 메서드 단위 횡단 관심사 | AOP `@Aspect` | 실행 시간 측정 |
| 예외 → 응답 변환 | `@RestControllerAdvice` | 아래 에러 처리 절 |

- MDC에 넣은 값은 `finally`에서 반드시 `MDC.clear()`로 정리합니다. 스레드 풀 재사용 시 값이 새어 나갑니다.

> `RequestIdFilter` 전체 코드: `references/integration-patterns.md` → "Middleware Pattern"

## Database Patterns

### Query Optimization

- 필요한 컬럼만 **DTO 프로젝션**(`select new ...` 또는 interface/record 프로젝션)으로 조회하고, 엔티티 전체를 읽어 일부만 쓰지 않습니다.
- 조회 전용 서비스 메서드에는 `@Transactional(readOnly = true)`를 붙입니다.
- 목록이 커질 수 있으면 `Pageable`/`Slice`를 사용합니다. (API 계약에 페이지네이션이 없다면 계약 변경이 먼저입니다.)
- 자주 쓰는 `WHERE`·`ORDER BY` 컬럼에는 인덱스를 두고, 느린 쿼리는 `EXPLAIN (ANALYZE)`로 확인합니다.

### N+1 Query Prevention

```java
// BAD: 목록 1번 + 각 Journey의 items 지연 로딩 N번
journeys.forEach(j -> j.getItems().size());

// GOOD: 필요한 연관만 함께 로딩
@EntityGraph(attributePaths = "items")
List<JourneyEntity> findWithItemsByUserId(String userId);
```

- 컬렉션 연관을 둘 이상 동시에 fetch join하면 `MultipleBagFetchException`이 납니다. 하나만 fetch join하고 나머지는 `hibernate.default_batch_fetch_size`(예: 100)로 묶어서 가져옵니다.
- 컬렉션 fetch join과 페이징을 함께 쓰지 않습니다 (메모리 페이징 경고).
- 모든 연관을 `EAGER`로 두지 않고 필요한 곳에서만 로딩합니다.

### Transaction Pattern

- `@Transactional`은 **Service 계층**에 둡니다. Controller·Repository 구현체에는 두지 않습니다.
- 한 유스케이스의 변경(예: Journey 수정 + 편집 로그)은 **한 트랜잭션**으로 묶어 함께 성공·롤백합니다.
- 트랜잭션은 **짧게** 유지하고, LLM·지도·날씨 같은 외부 호출은 트랜잭션 밖에서 합니다.
- 기본적으로 **체크 예외는 롤백되지 않습니다.** 필요하면 `rollbackFor`를 지정합니다.
- 같은 클래스 내부 호출에는 프록시가 적용되지 않습니다. 트랜잭션이 다른 서비스가 필요하면 빈을 분리합니다.
- `spring.jpa.open-in-view=false`, `ddl-auto: validate`(스키마는 DDL 파일이 기준), `default_batch_fetch_size`, Hikari 풀·타임아웃을 설정합니다.
- 순서 컬럼처럼 트랜잭션 중간에 일시적 중복이 생기는 제약(`UNIQUE (journey_id, seq_no)`)은 DB에서 `DEFERRABLE INITIALLY DEFERRED`로 두고, JPA의 쓰기 실행 순서에 의존하지 않습니다.

> 프로젝션·fetch join 예시, 편집 트랜잭션 서비스, 권장 `application.yml`: `references/persistence-patterns.md` → "Database Patterns"

## Caching Strategies

변경이 드물고 모든 사용자가 같은 값을 보는 **참조 데이터**(테마 카드, 장소 상세 등)에 Spring Cache(Caffeine)를 적용합니다.

```java
@Cacheable(cacheNames = "themeCards", key = "#region ?: 'ALL'")
@Transactional(readOnly = true)
public List<ThemeCardResponseDto> findCards(String region) { /* ... */ }

@CacheEvict(cacheNames = "themeCards", allEntries = true)
public void evictThemeCards() { }        // 데이터 적재·갱신 후 호출
```

- **캐시 대상**: 참조 데이터 · **비대상**: 사용자별 데이터(Journey, 세션, 프로필). 불가피하면 키에 사용자 식별자를 포함합니다.
- 적재·수정 후에는 반드시 `@CacheEvict`로 무효화합니다. TTL만 믿지 않습니다.
- `@Cacheable`도 프록시 기반이라 같은 클래스 내부 호출에는 적용되지 않습니다.
- 캐시된 값은 불변 DTO(record)로 둡니다.
- 인스턴스가 여러 개가 되면 로컬 캐시는 인스턴스마다 달라지므로 Redis(`RedisCacheManager`)로 옮기고, 값은 직렬화 가능해야 합니다.
- HTTP 캐시 헤더(`Cache-Control`, ETag)는 변경이 드문 공개 조회 API에 선택적으로 적용합니다.

> `CacheManager` 설정(Caffeine, TTL, 최대 크기): `references/persistence-patterns.md` → "Caching Strategies"

## Error Handling Patterns

### Centralized Exception Handler

Service는 `ApiException(ErrorCode)`을 던지고, **HTTP 상태와 응답 형식은 `@RestControllerAdvice` 한 곳**에서만 결정합니다. (에러 코드 표와 응답 형식은 `api-design`)

```java
@ExceptionHandler(ApiException.class)
public ResponseEntity<ApiResultDto<Void>> handleApi(ApiException e) {
    ErrorCode code = e.errorCode();
    return ResponseEntity.status(code.httpStatus())
            .body(ApiResultDto.fail(code.name(), e.getMessage()));
}
```

- 처리할 예외: `ApiException` · 검증 실패(`MethodArgumentNotValidException`, `HttpMessageNotReadableException` → 400 `INVALID_REQUEST`) · 낙관적 락 충돌(→ 409) · 그 외(→ 500, 상세는 서버 로그에만).
- 스택트레이스·SQL 오류·내부 클래스명을 응답에 노출하지 않습니다.
- 에러를 조용히 삼키지 않습니다. 의도적으로 무시하는 경우(예: 추천 이유 생성 실패 → `reasonStatus=FAILED`)도 로그와 상태로 남깁니다.
- `CONFLICT`, `INTERNAL_ERROR`는 05_에러코드 시트에 없는 코드입니다. 쓰려면 시트에 먼저 등록합니다(제안).

### Retry with Backoff + Fallback

일시적 장애가 흔한 **외부 호출**에만 재시도를 적용합니다. 멱등하지 않은 쓰기 작업에는 적용하지 않습니다. 재시도가 모두 실패하면 **폴백 데코레이터**로 대체값을 돌려줍니다(예: 지도 API 실패 시 직선거리 근사 `estimated=true`).

| 버전 | 재시도 방식 |
|---|---|
| Spring Framework 7 / Boot 4 | 코어 내장. `org.springframework.resilience.annotation.Retryable`, 설정 클래스에 `@EnableResilientMethods`. `maxRetries`는 **최초 호출을 제외한** 재시도 횟수 |
| Spring Boot 3.x | `spring-retry` 의존성 추가. `org.springframework.retry.annotation.Retryable`, `@EnableRetry`. `maxAttempts`는 **최초 호출을 포함** |

- 재시도와 폴백도 프록시 기반이라 같은 클래스 내부 호출에는 적용되지 않습니다.
- 재시도 중에는 요청 스레드가 대기합니다. 지연 상한(타임아웃 × 시도 횟수)이 API 응답 목표 안에 들어오는지 계산하세요.
- 외부 호출에는 연결·읽기 **타임아웃을 반드시** 설정합니다.

> `GlobalExceptionHandler` 전체, Framework 7/Boot 3.x 재시도 예시, `FallbackRouteClient`: `references/integration-patterns.md` → "Error Handling Patterns"

## Ports & Adapters (외부 연동)

LLM, 지도, 날씨, 파일 저장소는 **Port 인터페이스**(도메인/서비스 쪽)와 **Adapter**(infrastructure)로 나눕니다. 구현체를 바꾸거나(네이버↔카카오, 서버 디스크↔오브젝트 스토리지) 테스트에서 모킹할 때 Service가 바뀌지 않습니다.

```java
public interface LlmClient {
    String complete(LlmStep step, String prompt);   // 시그니처는 프로젝트 클래스설계서에 맞출 것
}
```

- 횡단 관심사(호출 시간·모델 기록, 폴백)는 **데코레이터**로 감쌉니다. (`EventLoggingLlmClient`, `FallbackRouteClient`)
- LLM 응답은 **검증된 값만** 사용합니다. 허용값 밖이면 해당 필드만 버리고 계속 진행합니다.
- 프롬프트·응답 원문과 개인 정보를 로그에 그대로 남기지 않습니다.

> Adapter·데코레이터 전체 코드: `references/integration-patterns.md` → "Ports & Adapters"

## Authentication & Authorization

> 이 프로젝트는 사용자 식별·인증 방식이 아직 미결정(AT-16)입니다. **소유권 검사(Pattern 1)는 인증 방식과 무관하게 항상 필요하고, Spring Security 설정(Pattern 2)은 방식이 확정된 뒤 적용합니다.**

### Pattern 1: 리소스 소유권 검사 (Service/Domain)

```java
public void assertOwnedBy(String userId) {
    if (!this.userId.equals(userId)) {
        throw new ApiException(ErrorCode.FORBIDDEN, "접근 권한이 없습니다.");
    }
}
```

- 다른 사용자의 리소스 존재 여부를 숨겨야 하면 403 대신 404로 응답하는 것도 선택지입니다. 정책은 `api-design`의 인가 규칙과 맞춥니다.

### Pattern 2: Spring Security (인증 방식 확정 후)

- `SecurityFilterChain`에서 공개 경로(`permitAll`), 관리자 경로(`hasRole("ADMIN")`), 나머지(`authenticated`)를 선언하고, 상태 없는 API이면 `STATELESS` 세션 + 토큰 검증(`oauth2ResourceServer` 등)을 사용합니다.
- 메서드 단위 권한은 `@EnableMethodSecurity` + `@PreAuthorize`로 처리합니다.
- 서명키·비밀값은 환경 변수/시크릿 매니저에서 읽고 코드·설정 파일에 두지 않습니다.
- 인증 실패 401, 권한 부족 403도 `ApiResultDto` 형식을 유지합니다(`AuthenticationEntryPoint`·`AccessDeniedHandler` 구현).

> `SecurityFilterChain` 전체 예시: `references/integration-patterns.md` → "Authentication & Authorization"

## Rate Limiting

속도 제한은 **공유 저장소(Redis), API 게이트웨이, 또는 플랫폼 제공 제한기**로 구현합니다. 프로세스 내부 메모리 카운터는 배포 시 초기화되고 인스턴스마다 나뉘며 다중 인스턴스에서 우회되므로 운영 API에 쓰지 않습니다.

- 어디에 연결할지(필터/게이트웨이)와 오류 형식(429 + `Retry-After`) 선택은 백엔드의 책임이고, HTTP 계약은 `api-design`, 남용 시나리오 검토는 `security-review`를 따릅니다.
- 이 프로젝트는 속도 제한 정책이 미정입니다. 도입 시 설계서(01·05시트)에 먼저 등록합니다.

## Background Jobs & Async

### 커밋 후 비동기 처리 (`@TransactionalEventListener` + `@Async`)

"먼저 저장하고 응답한 뒤, 느린 후속 작업(LLM 추천 이유 등)은 나중에 채우는" 패턴입니다. 인메모리 큐를 직접 만들지 않고 Spring 이벤트와 스레드 풀을 사용합니다.

```java
@Async("llmExecutor")
@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
public void on(JourneyCreatedEvent event) {
    try {
        reasonService.generateAndSave(event.journeyId());   // LLM(트랜잭션 밖) → 저장(짧은 트랜잭션)
    } catch (Exception e) {
        reasonService.markFailed(event.journeyId());        // reasonStatus=FAILED
    }
}
```

- 이벤트는 **활성 트랜잭션 안에서 발행**해야 `AFTER_COMMIT` 리스너가 동작합니다. (Service Layer 절의 `JourneyService.save`)
- 스레드 풀은 `ThreadPoolTaskExecutor`로 크기를 제한하고 **큐도 유한하게** 둡니다. 로컬 LLM 서버 처리량에 맞춰 조정합니다.
- `@Async` 메서드의 예외는 호출자에게 전달되지 않습니다. 리스너 안에서 잡아 **상태(FAILED)와 로그**로 남깁니다.
- 인메모리 스레드 풀은 재시작 시 대기 작업을 잃습니다. 유실되면 안 되는 작업은 DB 상태 컬럼(`PENDING`/`DONE`/`FAILED`)을 기준으로 **재시작 시 `PENDING`을 재처리**하거나, 필요해질 때 메시지 큐를 도입합니다.
- 요청 ID(MDC)는 `@Async` 스레드로 자동 전파되지 않습니다. 필요하면 `TaskDecorator`로 복사합니다.

### 주기 작업 (`@Scheduled`)

- 데이터 적재 같은 배치는 `@Scheduled(cron = ...)`로 실행하고, 완료 후 관련 캐시를 무효화합니다.
- 인스턴스가 여러 개면 같은 작업이 중복 실행됩니다. 필요해지면 분산 락(ShedLock 등)을 적용합니다.
- 배치는 upsert 키 기준으로 **멱등**하게 설계해 재실행해도 안전하게 합니다.

> `@EnableAsync` 설정, 이벤트 레코드, 리스너 전체: `references/integration-patterns.md` → "Background Jobs & Async"

## Logging & Monitoring

- SLF4J의 `{}` 플레이스홀더를 사용하고 문자열 연결을 하지 않습니다. 예외는 **마지막 인자**로 넘겨 스택트레이스를 남깁니다.
- 요청 ID는 `RequestIdFilter`로 MDC에 넣고, Spring Boot 3.4+의 구조화 로그(`logging.structured.format.console: ecs`)로 JSON 출력해 MDC 값을 포함합니다.
- 로그에 비밀번호·토큰·개인 식별 정보·LLM 프롬프트 원문을 남기지 않습니다.
- 서버 로그에는 상세 오류 컨텍스트를 남기고, 클라이언트 응답에는 일반화된 메시지만 보냅니다.
- 운영 지표는 Actuator(`health`, `metrics`)와 Micrometer(`Timer`, `Counter`)로 노출하고, 외부 호출(LLM·지도)의 지연·실패율은 반드시 측정합니다.

> 로깅 예시와 YAML 설정: `references/integration-patterns.md` → "Logging & Monitoring"

## Spring 백엔드 리뷰 체크리스트

- [ ] Controller에 비즈니스 로직·Repository 호출이 없는가
- [ ] Service·Domain에 `jakarta.persistence.*`, `org.springframework.data.*` import가 없는가
- [ ] `@Entity`가 Service·Controller·응답으로 노출되지 않는가 (도메인/DTO로 변환)
- [ ] `@Transactional`이 Service에 있고, 외부 호출(LLM·지도·날씨)이 트랜잭션 밖에 있는가
- [ ] 같은 클래스 내부 호출에 `@Transactional`·`@Cacheable`·`@Retryable`·`@Async`를 기대하고 있지 않은가
- [ ] 조회 전용 메서드에 `readOnly = true`가 있고, 목록 조회에서 N+1이 없는가
- [ ] 필요한 컬럼만 조회하는가 (프로젝션/DTO), 연관을 무분별하게 EAGER로 두지 않았는가
- [ ] `open-in-view=false`, `ddl-auto=validate`, 커넥션 풀·타임아웃이 설정되어 있는가
- [ ] 외부 호출에 타임아웃이 있고, 재시도는 멱등한 호출에만 적용했는가 (폴백 포함)
- [ ] 캐시는 참조 데이터에만 적용했고, 변경·적재 시 무효화하는가
- [ ] 예외는 `ApiException(ErrorCode)` → `@RestControllerAdvice` 한 곳에서 변환하는가
- [ ] 응답에 스택트레이스·SQL 오류·내부 정보가 없는가
- [ ] 리소스 소유권 검사가 서비스 계층에 있는가
- [ ] `@Async` 작업의 실패가 상태·로그로 남고, 유실 시 복구 경로가 있는가
- [ ] 로그에 비밀·개인정보가 없고, 요청 ID(MDC)가 포함되는가
- [ ] 도메인 모델이 불변이고, 상태 변경은 새 객체를 반환하는가

## Node.js/Express 패턴 → Spring 대응표

| 원본 (ECC) | Spring 대응 |
|---|---|
| Next.js API Route / Express handler | `@RestController` |
| Supabase Repository, `MarketRepository` | 도메인 Repository 인터페이스 + Spring Data JPA 구현체 |
| `ApiError` + `errorHandler` | `ApiException(ErrorCode)` + `@RestControllerAdvice` |
| Zod 검증 | Bean Validation (`@Valid`, `@NotBlank`, `@NotNull`) |
| `withAuth` 미들웨어, JWT 검증 | Spring Security `SecurityFilterChain`, `@PreAuthorize` |
| 로깅 미들웨어, `console.log` JSON | `OncePerRequestFilter` + SLF4J/MDC + 구조화 로그 |
| Supabase RPC 트랜잭션 | `@Transactional` (Service 계층) |
| Redis 캐시 데코레이터 | `@Cacheable` / `@CacheEvict` (+ `RedisCacheManager`) |
| `fetchWithRetry` | `@Retryable` + 폴백 데코레이터 |
| 인메모리 `JobQueue` | `@Async` + `ThreadPoolTaskExecutor`, `@TransactionalEventListener`, `@Scheduled` |
| 인메모리 속도 제한 | 게이트웨이 / Redis 기반 제한 (프로세스 내부 카운터 금지) |

**Remember**: 백엔드 패턴은 확장 가능하고 유지보수하기 쉬운 서버를 만들기 위한 도구입니다. 복잡도에 맞는 패턴만 선택하세요.