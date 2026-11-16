# Spring 백엔드 패턴 — 횡단 관심사·연동 상세 예시

`SKILL.md`의 Middleware · Error Handling · Ports & Adapters · Authentication · Async · Logging 절에서 참조하는 전체 코드 예시입니다. 규칙과 판단 기준은 `SKILL.md`에 있고, 이 파일은 **구현할 때 코드를 확인하기 위해** 읽습니다.

## 목차
- [Middleware Pattern → Filter · Interceptor · AOP](#middleware-pattern--filter--interceptor--aop)
- [Error Handling Patterns](#error-handling-patterns)
- [Ports & Adapters (외부 연동)](#ports--adapters-외부-연동)
- [Authentication & Authorization](#authentication--authorization)
- [Background Jobs & Async](#background-jobs--async)
- [Logging & Monitoring](#logging--monitoring)

## Middleware Pattern → Filter · Interceptor · AOP

요청/응답 처리 파이프라인은 용도에 따라 위치를 나눕니다.

| 목적 | 위치 | 예시 |
|---|---|---|
| 요청 ID·MDC, CORS 등 서블릿 수준 처리 | `OncePerRequestFilter` | RequestIdFilter |
| 인증·인가 | Spring Security `SecurityFilterChain` | 아래 인증 절 |
| 컨트롤러 진입 전후 검사 | `HandlerInterceptor` | 공통 헤더 검사 |
| 메서드 단위 횡단 관심사 | AOP `@Aspect` | 실행 시간 측정 |
| 예외 → 응답 변환 | `@RestControllerAdvice` | 아래 에러 처리 절 |

```java
@Component
public class RequestIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString();
        MDC.put("requestId", requestId);
        response.setHeader("X-Request-Id", requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.clear();       // 스레드 풀 재사용 시 값이 새지 않도록 반드시 정리
        }
    }
}
```

## Error Handling Patterns

### Centralized Exception Handler

Service는 `ApiException(ErrorCode)`을 던지고, **HTTP 상태와 응답 형식은 한 곳**에서만 결정합니다. (에러 코드 표와 응답 형식은 `api-design`)

```java
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;

    public ApiException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() { return errorCode; }
}

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResultDto<Void>> handleApi(ApiException e) {
        ErrorCode code = e.errorCode();
        return ResponseEntity.status(code.httpStatus())
                .body(ApiResultDto.fail(code.name(), e.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ApiResultDto<Void>> handleInvalid(Exception e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResultDto.fail(ErrorCode.INVALID_REQUEST.name(), "요청 값이 올바르지 않습니다."));
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ApiResultDto<Void>> handleConflict(ObjectOptimisticLockingFailureException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResultDto.fail("CONFLICT", "다른 요청이 먼저 변경했습니다. 다시 시도해 주세요."));   // 코드는 05시트 등록 필요(제안)
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResultDto<Void>> handleUnexpected(Exception e) {
        log.error("Unexpected error", e);       // 상세는 서버 로그에만
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResultDto.fail("INTERNAL_ERROR", "서버 오류가 발생했습니다."));   // 코드는 05시트 등록 필요(제안)
    }
}
```

- 스택트레이스·SQL 오류·내부 클래스명을 응답에 노출하지 않습니다.
- 에러를 조용히 삼키지 않습니다. 의도적으로 무시하는 경우(예: 추천 이유 생성 실패 → `reasonStatus=FAILED`)도 로그와 상태로 남깁니다.

### Retry with Backoff + Fallback

일시적 장애가 흔한 **외부 호출**에만 재시도를 적용합니다. 멱등하지 않은 쓰기 작업에는 적용하지 않습니다.

```java
@Component
class KakaoRouteClient implements RouteClient {

    private final RestClient restClient;

    KakaoRouteClient(RestClient.Builder builder, RouteProperties props) {
        // 연결·읽기 타임아웃을 반드시 설정 (예: builder.requestFactory(...)로 무한 대기 방지)
        this.restClient = builder.baseUrl(props.baseUrl()).build();
    }

    @Override
    @Retryable(includes = RestClientException.class, maxRetries = 2, delay = 200, multiplier = 2)
    public RouteResult calculate(GeoPoint from, GeoPoint to) {
        return restClient.get()
                .uri(uri -> uri.path("/route").queryParam("from", from).queryParam("to", to).build())
                .retrieve()
                .body(RouteResult.class);
    }
}

// 폴백 데코레이터: 재시도 끝에도 실패하면 직선거리 근사치(estimated=true)로 대체
@Primary
@Component
class FallbackRouteClient implements RouteClient {

    private final RouteClient primary;

    FallbackRouteClient(@Qualifier("kakaoRouteClient") RouteClient primary) {
        this.primary = primary;
    }

    @Override
    public RouteResult calculate(GeoPoint from, GeoPoint to) {
        try {
            return primary.calculate(from, to);
        } catch (RuntimeException e) {
            return RouteResult.estimatedByStraightLine(from, to);
        }
    }
}
```

| 버전 | 재시도 방식 |
|---|---|
| Spring Framework 7 / Boot 4 | 코어 내장. `org.springframework.resilience.annotation.Retryable`, 설정 클래스에 `@EnableResilientMethods`. `maxRetries`는 **최초 호출을 제외한** 재시도 횟수 |
| Spring Boot 3.x | `spring-retry` 의존성 추가. `org.springframework.retry.annotation.Retryable`, `@EnableRetry`. `maxAttempts`는 **최초 호출을 포함** |

- 위 예시는 Framework 7 기준입니다. Boot 3.x라면 `@Retryable(retryFor = RestClientException.class, maxAttempts = 3, backoff = @Backoff(delay = 200, multiplier = 2))`로 바꿉니다.
- 재시도와 폴백도 프록시 기반이라 같은 클래스 내부 호출에는 적용되지 않습니다.
- 재시도 중에는 요청 스레드가 대기합니다. 지연 상한(타임아웃 × 시도 횟수)이 API 응답 목표 안에 들어오는지 계산하세요.

## Ports & Adapters (외부 연동)

LLM, 지도, 날씨, 파일 저장소는 **Port 인터페이스**(도메인/서비스 쪽)와 **Adapter**(infrastructure)로 나눕니다. 구현체를 바꾸거나(네이버↔카카오, 서버 디스크↔오브젝트 스토리지) 테스트에서 모킹할 때 Service가 바뀌지 않습니다.

```java
// Port (service/domain 쪽)
public interface LlmClient {
    String complete(LlmStep step, String prompt);   // 시그니처는 프로젝트 클래스설계서에 맞출 것
}

// Adapter: Spring AI 호출을 감싼 구현체 (infrastructure)
@Component("ollamaLlmClient")
class OllamaLlmClient implements LlmClient { /* ChatClient 사용 */ }

// Decorator: 모든 호출의 소요 시간·모델을 자동 기록 (횡단 관심사를 한 곳에)
@Primary
@Component
class EventLoggingLlmClient implements LlmClient {

    private final LlmClient delegate;
    private final EventLogger eventLogger;

    EventLoggingLlmClient(@Qualifier("ollamaLlmClient") LlmClient delegate, EventLogger eventLogger) {
        this.delegate = delegate;
        this.eventLogger = eventLogger;
    }

    @Override
    public String complete(LlmStep step, String prompt) {
        long start = System.nanoTime();
        try {
            return delegate.complete(step, prompt);
        } finally {
            long latencyMs = (System.nanoTime() - start) / 1_000_000;
            eventLogger.record("llm_call", Map.of("step", step.name(), "latencyMs", latencyMs));
        }
    }
}
```

- LLM 응답은 **검증된 값만** 사용합니다. 허용값 밖이면 해당 필드만 버리고 계속 진행합니다(구조화 출력 + 서버 측 검증).
- 프롬프트·응답 원문과 개인 정보를 로그에 그대로 남기지 않습니다.

## Authentication & Authorization

> 이 프로젝트는 사용자 식별·인증 방식이 아직 미결정(AT-16)입니다. **소유권 검사(Pattern 1)는 인증 방식과 무관하게 항상 필요하고, Spring Security 설정(Pattern 2)은 방식이 확정된 뒤 적용합니다.**

### Pattern 1: 리소스 소유권 검사 (Service/Domain)

```java
public class Journey {
    // ...
    public void assertOwnedBy(String userId) {
        if (!this.userId.equals(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "접근 권한이 없습니다.");
        }
    }
}
```

- 다른 사용자의 리소스 존재 여부를 숨겨야 하면 403 대신 404(`NOT_FOUND`)로 응답하는 것도 선택지입니다. 정책은 `api-design`의 인가 규칙과 맞춥니다.

### Pattern 2: Spring Security (인증 방식 확정 후)

```java
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())                                  // 상태 없는 API
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/users/guest", "/api/v1/themes/**").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .build();
    }
}

// 메서드 단위 권한 (역할 기반)
@PreAuthorize("hasRole('ADMIN')")
public ImportReportDto importPlaces() { /* ... */ }
```

- 비밀 키·토큰 서명키는 환경 변수/시크릿 매니저에서 읽고 코드·설정 파일에 두지 않습니다.
- 인증 실패는 401, 권한 부족은 403으로 응답하되 응답 형식은 `ApiResultDto`를 유지합니다(`AuthenticationEntryPoint`·`AccessDeniedHandler` 구현).

## Background Jobs & Async

### 커밋 후 비동기 처리 (`@TransactionalEventListener` + `@Async`)

"먼저 저장하고 응답한 뒤, 느린 후속 작업(LLM 추천 이유 등)은 나중에 채우는" 패턴입니다. 인메모리 큐를 직접 만들지 않고 Spring 이벤트와 스레드 풀을 사용합니다.

```java
@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean("llmExecutor")
    public Executor llmExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);              // 로컬 LLM 서버 처리량에 맞춰 조정
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);            // 무한 큐 금지 (가득 차면 거부됨)
        executor.setThreadNamePrefix("llm-");
        return executor;
    }
}

public record JourneyCreatedEvent(UUID journeyId) { }

@Component
class ReasonGenerationListener {

    private static final Logger log = LoggerFactory.getLogger(ReasonGenerationListener.class);

    private final ReasonService reasonService;

    ReasonGenerationListener(ReasonService reasonService) {
        this.reasonService = reasonService;
    }

    // 저장 트랜잭션이 커밋된 뒤에만 실행 → 롤백된 Journey에 대해 LLM을 호출하지 않는다
    @Async("llmExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(JourneyCreatedEvent event) {
        try {
            reasonService.generateAndSave(event.journeyId());    // LLM(트랜잭션 밖) → 저장(짧은 트랜잭션)
        } catch (Exception e) {
            log.warn("reason generation failed journeyId={}", event.journeyId(), e);
            reasonService.markFailed(event.journeyId());         // reasonStatus=FAILED
        }
    }
}
```

- `@Async` 메서드의 예외는 호출자에게 전달되지 않습니다. 리스너 안에서 잡아 **상태(FAILED)와 로그**로 남깁니다.
- `AFTER_COMMIT` 리스너는 **활성 트랜잭션 안에서 발행된 이벤트**에만 반응합니다.
- 인메모리 스레드 풀은 재시작 시 대기 중인 작업을 잃습니다. 유실되면 안 되는 작업은 DB 상태 컬럼(`PENDING`/`DONE`/`FAILED`)을 기준으로 **재시작 시 `PENDING`을 재처리**하거나, 필요해질 때 메시지 큐를 도입합니다.
- 요청 ID(MDC)는 `@Async` 스레드로 자동 전파되지 않습니다. 필요하면 `TaskDecorator`로 복사합니다.

### 주기 작업 (`@Scheduled`)

```java
@Component
class PlaceImportJob {

    @Scheduled(cron = "0 0 3 * * *")        // 매일 03:00
    public void importPlaces() { /* upsert 후 캐시 무효화 */ }
}
```

- 인스턴스가 여러 개면 같은 작업이 중복 실행됩니다. 필요해지면 분산 락(ShedLock 등)을 적용합니다.
- 배치 작업은 멱등하게(upsert 키 기준) 설계해 재실행해도 안전하게 합니다.

## Logging & Monitoring

### Structured Logging

```java
@Service
public class JourneyService {

    private static final Logger log = LoggerFactory.getLogger(JourneyService.class);

    @Transactional
    public Journey save(Journey journey) {
        Journey saved = journeyRepository.save(journey);
        log.info("journey saved journeyId={} itemCount={}", saved.journeyId(), saved.items().size());
        return saved;
    }
}
```

```yaml
logging:
  structured:
    format:
      console: ecs            # Spring Boot 3.4+: JSON 구조화 로그 (MDC의 requestId 포함)
  level:
    com.example: INFO
```

- SLF4J의 `{}` 플레이스홀더를 사용하고, 문자열 연결을 하지 않습니다. 예외는 마지막 인자로 넘겨 스택트레이스를 남깁니다.
- 로그에 비밀번호·토큰·개인 식별 정보·LLM 프롬프트 원문을 남기지 않습니다.
- 서버 로그에는 상세 오류 컨텍스트를 남기고, 클라이언트 응답에는 일반화된 메시지만 보냅니다.
- 운영 지표는 Actuator(`health`, `metrics`)와 Micrometer(`Timer`, `Counter`)로 노출합니다. 외부 호출(LLM·지도)의 지연·실패율은 반드시 측정합니다.
