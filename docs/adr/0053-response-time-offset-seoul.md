# ADR-0053: Journey 응답의 모든 시각은 DTO 변환 계층에서 Asia/Seoul(+09:00)로 정규화한다

**날짜**: 2026-10-11
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

JRN-01 은 저장 직후 엔진이 만든 `+09:00` 값을 돌려주지만, JRN-02·05 처럼 DB 에서 다시 읽은 `OffsetDateTime` 은 `hibernate.jdbc.time_zone=UTC` 때문에 UTC 오프셋일 수 있다. `createdAt`/`updatedAt` 오프셋은 JVM 기본 시간대에 의존한다. 같은 Journey 의 같은 순간이 응답마다 다른 문자열이 되면 프론트의 표시·비교 로직이 복잡해지고 계약 JSON 도 고정할 수 없다.

## 결정 (Decision)

`JourneyResponseDto.from`·`JourneyItemResponseDto.from` 에서 모든 `OffsetDateTime` 을 같은 순간의 `Asia/Seoul` 오프셋(`+09:00`)으로 변환한다. 엔티티·DB·전역 Jackson/Hibernate 설정은 바꾸지 않는다. 변환은 package-private `ResponseTimes` 한 곳이 맡는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: Jackson 전역 시간대 설정으로 직렬화 시 변환
- **장점**: 코드 한 곳에서 모든 DTO 에 적용된다.
- **단점**: `application.yml`/`JacksonConfig`(핫스팟)를 건드리고 다른 슬라이스 응답까지 바뀐다. 직렬화 기능이 컨텍스트 시간대를 쓰는 조건이 버전마다 달라 검증이 어렵다.
- **채택하지 않은 이유**: 영향 범위가 전역이고 이 슬라이스의 소유 밖이다.

### 대안 2: `hibernate.jdbc.time_zone` 을 `Asia/Seoul` 로 변경
- **장점**: 읽은 값이 처음부터 `+09:00` 이다.
- **단점**: 저장·비교·트리거·다른 엔티티의 시각 해석이 모두 바뀌고 핫스팟 파일 수정이 필요하다.
- **채택하지 않은 이유**: 회귀 위험이 크고 저장 시각 규칙은 UTC 로 두는 편이 안전하다.

### 대안 3: 엔티티 getter 에서 변환
- **장점**: DTO 가 단순해진다.
- **단점**: 엔티티가 표시 규칙을 알게 되고 변경 감지·재계획 계산에서 오프셋 혼선이 생길 수 있다.
- **채택하지 않은 이유**: 표시 규칙은 변환 계층의 책임이다.

### 대안 4: 클라이언트가 변환
- **장점**: 서버 변경이 없다.
- **단점**: 계약이 "순간은 같지만 문자열은 제각각" 이 되어 ①·MSW 가 항상 방어 코드를 가져야 한다.
- **채택하지 않은 이유**: 계약 불명확.

## 결과 (Consequences)

### 긍정적 효과
- 모든 Journey 응답 시각이 환경과 무관하게 `+09:00` 이다. 계약 JSON 이 결정적이다.
- 기존 JRN-01 값은 그대로이고 `createdAt/updatedAt` 만 결정적이 된다.

### 부정적 효과
- Journey 외 DTO(세션 등)는 이 규칙을 따로 적용해야 한다(범위 밖).
- 시간대가 `Asia/Seoul` 로 고정된다(파일럿 지역 한정).

### 리스크
- 새 응답 DTO 가 `from` 을 거치지 않고 시각을 노출하면 규칙이 빠진다 → AC-JR-T1/T2 와 리뷰 체크리스트로 방어.
