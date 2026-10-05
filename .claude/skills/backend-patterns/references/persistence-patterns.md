# Spring 백엔드 패턴 — 영속성 상세 예시

`SKILL.md`의 Repository · Database · Caching 절에서 참조하는 전체 코드 예시입니다. 규칙과 판단 기준은 `SKILL.md`에 있고, 이 파일은 **구현할 때 코드를 확인하기 위해** 읽습니다.

## 목차
- [Repository Pattern](#repository-pattern)
- [Database Patterns](#database-patterns)
- [Caching Strategies](#caching-strategies)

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

```java
// entity/ — DB 매핑 전용
@Entity
@Table(name = "journey")
public class JourneyEntity {

    @Id
    @Column(name = "journey_id")
    private UUID journeyId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    // DB에는 dbValue()(예: "계획중")로 저장하고 API에는 영문 상수를 쓴다
    @Convert(converter = JourneyStatusConverter.class)
    @Column(name = "status", nullable = false)
    private JourneyStatus status;

    @Version
    private long version;                       // 낙관적 락

    protected JourneyEntity() { }               // JPA 요구사항

    public static JourneyEntity fromDomain(Journey journey) { /* 새 엔티티 생성 */ }

    public Journey toDomain() { /* 도메인 모델로 변환 */ }
}

@Converter
public class JourneyStatusConverter implements AttributeConverter<JourneyStatus, String> {
    @Override public String convertToDatabaseColumn(JourneyStatus status) {
        return status == null ? null : status.dbValue();
    }
    @Override public JourneyStatus convertToEntityAttribute(String dbValue) {
        return dbValue == null ? null : JourneyStatus.fromDbValue(dbValue);
    }
}
```

```java
// repository/ — Spring Data JPA 인터페이스 (패키지 외부에 노출하지 않음)
interface JourneyJpaRepository extends JpaRepository<JourneyEntity, UUID> {
    List<JourneyEntity> findByUserIdOrderByUpdatedAtDesc(String userId);
    List<JourneyEntity> findByUserIdAndStatusOrderByUpdatedAtDesc(String userId, JourneyStatus status);
}

// repository/ — 도메인 인터페이스 구현체 (엔티티 ↔ 도메인 변환 담당)
@Repository
class JourneyRepositoryImpl implements JourneyRepository {

    private final JourneyJpaRepository jpaRepository;

    JourneyRepositoryImpl(JourneyJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public Optional<Journey> findById(UUID journeyId) {
        return jpaRepository.findById(journeyId).map(JourneyEntity::toDomain);
    }

    @Override
    public List<Journey> findByUserId(String userId, JourneyStatus status) {
        List<JourneyEntity> found = (status == null)
                ? jpaRepository.findByUserIdOrderByUpdatedAtDesc(userId)
                : jpaRepository.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, status);
        return found.stream().map(JourneyEntity::toDomain).toList();
    }

    @Override
    public Journey save(Journey journey) {
        return jpaRepository.save(JourneyEntity.fromDomain(journey)).toDomain();
    }
}
```

- 쿼리 메서드 이름이 길어지면 `@Query`(JPQL) 또는 QueryDSL Custom Repository로 옮깁니다. 이 역시 구현체 계층 안에서만 사용합니다.
- 도메인 모델은 불변입니다. 상태를 바꾸는 행위는 새 객체를 반환하고, `save`는 저장된 도메인을 반환합니다(생성된 ID 포함).

## Database Patterns

### Query Optimization

```java
// BAD: 엔티티 전체를 읽어 필요한 두세 컬럼만 사용
List<LocalPoiEntity> all = localPoiJpaRepository.findAll();

// GOOD: 필요한 컬럼만 DTO 프로젝션으로 조회
public record PlaceSummary(Long poiId, String name, PoiCategory category) { }

@Query("""
    select new com.example.place.dto.PlaceSummary(p.poiId, p.name, p.category)
    from LocalPoiEntity p
    where p.category = :category
    order by p.name
    """)
List<PlaceSummary> findSummariesByCategory(@Param("category") PoiCategory category);
```

- 조회 전용 서비스 메서드에는 `@Transactional(readOnly = true)`를 붙입니다.
- 목록이 커질 수 있으면 `Pageable`/`Slice`를 사용합니다. (현재 API 계약에 페이지네이션이 없다면 계약 변경이 먼저입니다.)
- 자주 쓰는 `WHERE`·`ORDER BY` 컬럼에는 인덱스를 두고, 느린 쿼리는 `EXPLAIN (ANALYZE)`로 확인합니다.

### N+1 Query Prevention

```java
// BAD: 목록 1번 + 각 Journey의 items 지연 로딩 N번
List<JourneyEntity> journeys = journeyJpaRepository.findByUserIdOrderByUpdatedAtDesc(userId);
journeys.forEach(j -> j.getItems().size());

// GOOD 1: 필요한 연관만 함께 로딩
@EntityGraph(attributePaths = "items")
List<JourneyEntity> findWithItemsByUserId(String userId);

// GOOD 2: fetch join
@Query("select j from JourneyEntity j join fetch j.items where j.journeyId = :id")
Optional<JourneyEntity> findWithItems(@Param("id") UUID id);
```

- 컬렉션 연관을 둘 이상 동시에 fetch join하면 `MultipleBagFetchException`이 납니다. 하나만 fetch join하고 나머지는 `spring.jpa.properties.hibernate.default_batch_fetch_size`(예: 100)로 묶어서 가져옵니다.
- 컬렉션 fetch join과 페이징을 함께 쓰지 않습니다 (메모리 페이징 경고).
- 필요한 곳에서만 로딩하세요. 모든 연관을 `EAGER`로 두는 것은 피합니다.

### Transaction Pattern

```java
@Service
public class JourneyEditService {

    // 변경 + 편집 로그를 한 트랜잭션에서 처리 (둘 다 성공하거나 둘 다 롤백)
    @Transactional
    public Journey applyEdit(UUID journeyId, String userId, List<EditOperation> operations) {
        Journey journey = journeyRepository.findById(journeyId)
                .orElseThrow(() -> new ApiException(ErrorCode.JOURNEY_NOT_FOUND, "Journey를 찾을 수 없습니다."));
        Journey edited = journey.applyAll(operations);          // 불변: 새 객체 반환
        Journey saved = journeyRepository.save(edited);
        editLogRepository.save(JourneyEditLog.of(journeyId, operations));
        return saved;
    }
}
```

- `@Transactional`은 **Service 계층**에 둡니다. Controller·Repository 구현체에는 두지 않습니다.
- 트랜잭션은 **짧게** 유지합니다. LLM·지도·날씨 같은 외부 호출은 트랜잭션 밖에서 합니다.
- 기본적으로 **체크 예외는 롤백되지 않습니다.** 체크 예외도 롤백해야 하면 `rollbackFor`를 지정합니다.
- 같은 클래스 내부 호출에는 프록시가 적용되지 않습니다. 트랜잭션이 다른 서비스가 필요하면 빈을 분리합니다.
- `spring.jpa.open-in-view=false`로 두어, 뷰 렌더링 단계까지 DB 커넥션을 붙잡지 않게 합니다.
- 동시 수정이 우려되는 엔티티에는 `@Version`(낙관적 락)을 둡니다. 충돌은 409로 변환합니다.
- 순서 컬럼처럼 트랜잭션 중간에 일시적 중복이 생기는 제약(`UNIQUE (journey_id, seq_no)`)은 DB에서 `DEFERRABLE INITIALLY DEFERRED`로 두고, JPA의 쓰기 실행 순서에 의존하지 않도록 합니다.

### 권장 설정

```yaml
spring:
  jpa:
    open-in-view: false
    hibernate:
      ddl-auto: validate          # 스키마는 DDL 파일이 기준
    properties:
      hibernate:
        default_batch_fetch_size: 100
  datasource:
    hikari:
      maximum-pool-size: 10
      connection-timeout: 3000
```

## Caching Strategies

### Spring Cache (Caffeine)

변경이 드물고 모든 사용자가 같은 값을 보는 **참조 데이터**(테마 카드, 장소 상세 등)에 적용합니다.

```java
@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager("themeCards", "placeDetails");
        manager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(10))
                .maximumSize(1_000));
        return manager;
    }
}

@Service
public class ThemeService {

    @Cacheable(cacheNames = "themeCards", key = "#region ?: 'ALL'")
    @Transactional(readOnly = true)
    public List<ThemeCardResponseDto> findCards(String region) { /* ... */ }

    @CacheEvict(cacheNames = "themeCards", allEntries = true)
    public void evictThemeCards() { }        // 데이터 적재·갱신 후 호출
}
```

- **캐시 대상**: 참조 데이터 · **비대상**: 사용자별 데이터(Journey, 세션, 프로필) 또는 키에 사용자 식별자를 포함해야 하는 데이터.
- 데이터 적재(관리자 import)나 수정 후에는 반드시 `@CacheEvict`로 무효화합니다. TTL만 믿지 않습니다.
- `@Cacheable`도 프록시 기반이므로 같은 클래스 내부 호출에는 적용되지 않습니다.
- 캐시된 값은 불변 DTO(record)로 두어, 호출자가 캐시 내용을 변경하지 못하게 합니다.
- 인스턴스가 여러 개가 되면 로컬 캐시는 인스턴스마다 달라집니다. 그때 Redis(`spring-boot-starter-data-redis` + `RedisCacheManager`)로 옮기고, 값은 직렬화 가능해야 합니다.
- HTTP 캐시 헤더(`Cache-Control`, ETag)는 변경이 드문 공개 조회 API에 선택적으로 적용합니다.
