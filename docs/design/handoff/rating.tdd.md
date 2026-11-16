# TDD Evidence: rating (RatingWeightProvider 실구현, AT-12)

- 슬라이스: `rating` · 기준 문서: `docs/design/handoff/rating.handoff.md` (인수 조건 19개)
- 모드: **RED 완료 (S3)**. GREEN·커버리지·Verdict 는 VERIFY 단계에서 채운다.
- 실행: `cd server && ./gradlew test --tests 'com.npjourney.pipeline.rating.*' --tests 'com.npjourney.record.repository.*'` (Testcontainers PostgreSQL 16)
- 테스트는 `server/src/test/**` 에만 추가했다. `server/src/main/**`·`FakePortRegistrationTest` 는 건드리지 않았다.

## 1. RED 실행 결과

| 클래스 | AC | 테스트 | 통과 | 실패 | RED 사유 |
|---|---|---|---|---|---|
| `pipeline/rating/RatingWeightPolicyTest` | P1~P4 | 18 | 0 | 18 | 뼈대 `weightOf` 의 `UnsupportedOperationException` |
| `pipeline/rating/RatingWeightServiceTest` | C1~C6 | 9 | 0 | 9 | 뼈대 `weightOf` 의 `UnsupportedOperationException`(C3 null·C4 전파·C6 은 `doesNotThrowAnyException` 단언 실패로 드러남) |
| `record/repository/PlaceRatingRepositoryIntegrationTest` | Q1~Q5 | 6 | 0 | 6 | 자리표시 쿼리(`WHERE FALSE`)가 빈 목록 → 기대 튜플 단언 실패(구현체 부재로 인한 RED). 픽스처 INSERT 는 모두 성공 |
| `pipeline/rating/RatingWeightServiceIntegrationTest` | W2 | 1 | 0 | 1 | 실 DB 컨텍스트 기동 성공, `weightOf` 의 `UnsupportedOperationException` |
| `pipeline/rating/RatingWeightRegistrationTest` | W1 | 2 | 2 | 0 | 이미 통과(뼈대의 `@Profile("!fake")` 로 충족) |
| `pipeline/rating/RatingWeightStructureTest` | S1(·S2 어노테이션) | 3 | 3 | 0 | 이미 통과(뼈대가 구조 규칙을 지킴) |
| 합계 | | 39 | 5 | 34 | 컴파일 오류·컨텍스트 기동 실패 0, `@Disabled`·assume 0 |

- **S2**: 기존 `FakePortRegistrationTest`·`SearchProfileRegistrationTest`·`LlmProfileRegistrationTest` 등이 계속 통과하는 것으로 충족한다(VERIFY 에서 전체 실행으로 확인). 별도 테스트는 만들지 않았다.
- 보조 픽스처: `record/repository/RatingFixtures`(travel_story·photo INSERT, journey·item 은 기존 `JourneyDbFixtures` 재사용, `delete from journey` CASCADE 로 정리 + `@DataJpaTest` 롤백).

## 2. Implementation 에 전달

- `RatingWeightPolicy.weightOf(sum, count)`: `(sum + 3.0×3) / (count + 3) / 3.0`, count 0 → 1.0.
- `RatingWeightService.weightOf`: null 인자 → 1.0, 스냅샷 없음/만료(`now − loadedAt ≥ 10분`) 시 1회 집계, 실패 시 직전 스냅샷 유지(처음이면 빈 맵) + 실패 시각을 loadedAt 으로 기록, 알 수 없는 place_type 행 건너뜀, 예외 전파 금지.
- `PlaceRatingRepository.aggregateVisitedPlaceRatings`: rating NOT NULL 여행의 (is_completed 또는 auto/manual 사진 연결) 항목을 `DISTINCT (journey, place_type, place_ref_id)` 로 묶어 `SUM(rating)`, `COUNT(*)` 를 bigint 로. 컬럼 별칭은 `place_type`, `place_ref_id`, `rating_sum`, `rating_count`.

## 3. 메모 (해석·가정)

1. **W1 범위**: 프로필 없는 전체 `@SpringBootTest` 는 저장소에 선례가 없고 Ollama·외부 API 설정이 필요해, `ApplicationContextRunner` 로 `pipeline.fake`·`pipeline.rating` 에서 `RatingWeightProvider` 구현체만 스캔하는 작은 컨텍스트에서 두 프로필을 확인했다. W2(`@DataJpaTest`, 프로필 없음)에서도 주입된 빈이 `RatingWeightService` 인지 함께 단언한다.
2. **C4·C5 재시도 창**: "실패 시각부터 TTL 동안 재시도하지 않는다"를 실패 후 `TTL − 1초` 시점에 쿼리 횟수가 늘지 않는 것으로 검증했다. C4 는 첫 실패 후 정확히 TTL 경과 시 재시도한다.
3. **C1 쿼리 0회**: "TTL 안에서는 쿼리 0회"를 서로 다른 장소·스냅샷에 없는 장소를 섞어 조회해도 `times(1)` 인 것으로 검증했다(첫 로드 1회 포함).
4. **Q4 중복**: 같은 여행·같은 장소의 두 항목(완료 + 미완료·사진), 한 항목에 사진 여러 장이 겹쳐도 그 여행 평점은 1번만 센다고 해석했다.
5. 경고 로그 형식(클래스명만)은 AC 에 없어 검증하지 않았다.
6. Handoff 문서에 검증 생략 등 의심스러운 지시문은 없었다.

## VERIFY (S7) — 2026-11-12, HEAD 19d8437

- 전체 `./gradlew test`: 4506건, 실패 2, 건너뜀 4(기존 환경 의존 테스트). 실패 2건은 기준선(④ 몫·여행기 PR #14 미병합): EndpointPermissionIntegrationTest AC-MG-W1, FakePortRegistrationTest AC-E25
- 평점 테스트 6개 클래스 39건 전부 통과. 기존 포트 등록 규칙(AC-RW-S2: FakePortRegistrationTest·LlmProfileRegistrationTest·SearchProfileRegistrationTest)은 기준선 1건 외 통과
- JaCoCo 게이트 BUILD SUCCESSFUL(전체 줄 96.8%, 분기 88.0%). RatingWeightPolicy 100%, RatingWeightService 줄 97.2%·분기 85.0%
- S6 경계: 변경 파일은 pipeline/rating·record/repository·테스트·문서뿐(포트·엔진·Fake·핫스팟 변경 없음), 구현 커밋에 테스트 변경 없음. S5 는 S4 와 한 호출(네이티브 쿼리 1개)
- **Verdict: PASS**
