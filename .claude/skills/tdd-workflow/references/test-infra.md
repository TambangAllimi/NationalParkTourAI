# TDD 테스트 인프라 — 모킹 · 커버리지 · CI 예시
# TDD 테스트 인프라 — 모킹 · 커버리지 · CI 예시

`SKILL.md`의 커버리지·"흔히 하는 테스트 실수"·"지속적 테스트" 절에서 참조하는 코드와 설정 예시입니다. 규칙과 판단 기준은 `SKILL.md`에 있고, 이 파일은 **모킹, JaCoCo, CI를 설정할 때 확인하기 위해** 읽습니다.

## 외부 서비스 Mocking (Spring 환경)

### 외부 API/서비스 클래스 Mocking (OpenAI 등)

```java
@MockBean
private OpenAiClient openAiClient;

@Test
void generatesEmbedding() {
    given(openAiClient.generateEmbedding(anyString()))
        .willReturn(Collections.nCopies(1536, 0.1)); // 1536차원 임베딩 Mocking
    // ...
}

```

### Redis Mocking (Spring Data Redis)

단위 테스트에서는 `RedisTemplate`을 직접 Mocking하거나, 내장(Embedded) Redis 인스턴스를 띄워 테스트합니다.

```java
@MockBean
private RedisTemplate<String, Object> redisTemplate;
@Mock
private ValueOperations<String, Object> valueOperations;

@BeforeEach
void setUp() {
    given(redisTemplate.opsForValue()).willReturn(valueOperations);
}

```

## 테스트 커버리지 설정 (JaCoCo - build.gradle)

```groovy
plugins {
    id 'jacoco'
}

jacocoTestCoverageVerification {
    violationRules {
        rule {
            limit {
                minimum = 0.80
            }
        }
    }
}

check.dependsOn jacocoTestCoverageVerification

```

## 흔히 하는 테스트 실수 피하기

### FAIL: 잘못된 방식 (내부 구현 노출/테스트)

```java
// 내부 상태나 private 필드를 리플렉션으로 꺼내어 검증하지 마세요.
assertThat(ReflectionTestUtils.getField(service, "count")).isEqualTo(5);

```

### PASS: 올바른 방식 (외부로 노출된 동작 테스트)

```java
// 객체가 제공하는 공개 API(Public behavior)의 결과를 검증하세요.
assertThat(service.getCount()).isEqualTo(5);

```

### FAIL: 잘못된 방식 (테스트 간 상태 공유로 인한 격리 실패)

```java
// 이전 테스트가 남긴 DB 데이터나 Static 변수의 영향을 받음
@Test
void createsUser() { /* ... */ }
@Test
void updatesUser() { /* 의존적인 테스트. createsUser가 실패하면 같이 실패함 */ }

```

### PASS: 올바른 방식 (완벽한 테스트 격리 - `@Transactional` 활용)

```java
// Spring Boot 테스트에서는 @Transactional을 붙여 각 테스트 종료 시 DB를 자동 롤백시킵니다.
@SpringBootTest
@Transactional 
class UserServiceTest {
    @Test
    void createsUser() { /* 독립적인 셋업과 검증 */ }
    
    @Test
    void updatesUser() { /* 독립적인 셋업과 검증 */ }
}

```

## 지속적 테스트 (Continuous Testing)

### 개발 중 Watch 모드 (파일 변경 시 자동 재실행)

```bash
./gradlew test --continuous  # 또는 -t 옵션

```

### 커밋 전 훅 (Pre-Commit Hook)

```bash
# 커밋 전에 로컬에서 검증
./gradlew check

```

### CI/CD 파이프라인 (GitHub Actions 예시)

```yaml
- name: Run Tests with Gradle
  run: ./gradlew build jacocoTestReport
- name: Upload Coverage
  uses: codecov/codecov-action@v3

```
