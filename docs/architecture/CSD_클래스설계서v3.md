**AI 기반 국립공원 초개인화 여행 매니저**

> 이 문서는 CSD_클래스설계서v3.pdf(35쪽)의 내용을 순서와 표 구조 그대로 마크다운으로 옮긴 것이다. 그림 1~3은 PDF에 들어 있던 이미지를 `images/` 폴더에 꺼내 연결했다. 같은 다이어그램의 Mermaid 원본은 `클래스설계_mermaid_v1.2.md`에 있다.

# 클래스 설계서

2026.09.21 · DB 설계 · 탐방알리미 캡스톤 팀 · ㈜제타럭스시스템 산학과제

v1.1 (2026.09.21) 변경: ① M-2·B-3 편집을 미리보기/적용으로 분리 ② 재계획 사유 코드값(ReplanReason) ③ 출발·귀가 구간 노드 ④ 여행 메모·D-4 답변 저장 ⑤ Step E 후속(비동기) 채움 ⑥ 근사치 구간 표시(travelEstimated) ⑦ 사진 multipart 업로드 ⑧ D-3 폼 값 우선 병합(D-4 travelStyle·restLevel·refineText 추가) ⑨ 표시용 컬럼(image_url·description·operating_hours) 추가. 예산·숙박 입력은 요구사항 정리서 F01·2.4 에 따라 그대로 유지한다. 변경 부분은 추적 변경으로 표시했다.

## 1. 문서 개요

### 1.1 목적

DB 설계 v3 와 RAG 구현방안을 근거로 Spring Boot 백엔드의 클래스 구조를 정의한다. 엔티티, Repository, DTO, 서비스·컨트롤러, 파이프라인·외부 연동·데이터 적재 클래스의 이름, 책임, 필드를 정해 구현의 기준으로 삼는다.

### 1.2 근거 문서

| 문서 | 이 문서에서 참고한 내용 |
| --- | --- |
| `db_schema_v4.sql` | 테이블·컬럼·제약(좌표 스냅샷, 출발 좌표, 적재 키, `seq_no` UNIQUE). v4: 출발·귀가 구간, 메모, 근사치 플래그, 표시용 컬럼, D-4 보완 입력(travelStyle·restLevel·refineText) 추가(예산·숙박은 유지) |
| 테이블 명세서 v3(v4 변경 반영) | 컬럼별 타입, NOT NULL, 기본값, 유효성 조건 |
| DB 설계 설명문서 v3 | 설계 원칙(스냅샷, 다형 참조, LLM 경계), F-ID 별 테이블 역할 |
| RAG 구현방안 설계문서(2026.09.17) | Step A~F 흐름, Journey Engine 3 단계, LLM 호출 3 곳, 기술 스택 |

### 1.3 기술 전제

- Spring Boot, Spring Data JPA, PostgreSQL. 확정된 백엔드 스택이며 AI Travel Manager 도 Spring 으로 구현한다.

- LLM 은 Step A, E, F 3 곳에서만 호출한다. 로컬 LLM(Ollama)이며 Spring AI 채택 여부는 미정이므로 `LlmClient` 인터페이스 뒤에 둔다. 재계획 사유의 자유 텍스트 해석은 Step A 호출 지점을 재사용한다(호출 지점은 늘리지 않는다).

- 지도 API(네이버 또는 카카오)는 6~7 주차에 확정하므로 `RouteClient`, `GeocodeClient` 포트만 정의한다.

- Java 17 이상(DTO 에 record 사용), Lombok 사용을 가정한다(미결정 8 번).

### 1.4 설계 원칙

- 테이블과 엔티티는 1:1 로 대응하고 컬럼은 camelCase 필드로 옮긴다.

- LLM 은 검색에 관여하지 않는다. 검색, 이동시간, 순서, 시간 배정은 결정론적 코드가 처리한다.

- 외부 연동(LLM, 지도, 날씨)은 인터페이스(포트) 뒤에 두어 구현체를 교체할 수 있게 한다.

- 장소명, 좌표, 출처는 Journey 를 확정할 때 원본에서 복사(스냅샷)한다. 좌표는 적재 시점에 확보하고 런타임에 외부에서 조회하지 않는다.

- 컨트롤러는 엔티티를 노출하지 않고 DTO 만 주고받는다.

- 출발지·귀가 구간은 journey_item 이 아니라 Journey 헤더의 별도 노드로 둔다. 출발지는 좌표를 스냅샷으로 저장하고, 귀가지는 출발지로 가정한다.

- 일정 수정(M-2·B-3)은 저장 없는 미리보기와 저장(적용)을 분리한다. 미리보기에는 LLM 을 호출하지 않는다.

- 느린 LLM 결과(추천 이유)가 일정 표시를 막지 않도록, Journey 를 먼저 저장·반환하고 추천 이유는 후속으로 채울 수 있게 한다(reasonStatus).

## 2. 명명 규칙과 코딩 규칙

### 2.1 클래스 명명 규칙

| 종류 | 규칙 | 예 |
| --- | --- | --- |
| 엔티티 | 접미사 없음. `entity` 패키지와 `@Entity` 로 구분 | `Journey`, `JourneyItem` |
| 저장소 | `{엔티티}Repository`. 커스텀 쿼리는 `{엔티티}QueryRepository` | `JourneyRepository`, `LocalPoiQueryRepository` |
| API 입력 | `{리소스}{동작}RequestDto` | `JourneyCreateRequestDto` |
| API 출력 | `{리소스}ResponseDto` | `JourneyResponseDto` |
| 데이터 운반 객체 | LLM·지도 API JSON 매핑, 파이프라인 내부, 적재용처럼 데이터만 나르는 객체는 `XxxDto` | `ExtractedConditionDto`, `PlaceCandidateDto` |
| 도메인 모델 | 판단·계산 로직(메서드)이 있는 객체는 접미사 없음 | `BoundingBox`, `TravelTimeMatrix` |
| 서비스·컨트롤러 | `{도메인}Service`, `{도메인}Controller`. 구현체가 하나면 `Impl` 과 I 접두사를 만들지 않음 | `JourneyService`, `JourneyController` |
| 외부 연동 | 포트(인터페이스)는 `XxxClient`, 구현체는 기술명을 앞에 붙임 | `RouteClient` → `KakaoRouteClient` |
| 값 객체·임베더블 | 접미사 없음 | `GeoPoint`, `SourceInfo` |
| enum·변환기 | enum 은 단수 명사, 변환기는 `{enum}Converter` | `ParkName`, `ParkNameConverter` |
| 설정 | `{대상}Properties`(값), `{대상}Config`(빈 설정) | `StayTimeProperties`, `JpaAuditingConfig` |
| 예외 | `{원인}Exception` + `ErrorCode` enum | `JourneyNotFoundException` |
| 테스트 | `{대상}Test` | `JourneyEngineTest` |

### 2.2 코딩 규칙

| 항목 | 규칙 |
| --- | --- |
| 필드명 | 컬럼의 snake_case 를 camelCase 로 변환한다. boolean 컬럼 `is_xxx` 는 `xxx` 로 쓴다(예: `is_guest` → `guest`, `is_completed` → `completed`). |
| enum 상수 서비스 메서드 | 영어 UPPER_SNAKE 로 쓰고 DB 에 저장되는 한글·영문 값은 `dbValue()`로 가진다(예: `NAEJANGSAN` ↔ `'내장산'`). `create`, `get`(없으면 예외), `find`(Optional 또는 List), `update`, `delete`. |
| 변환 메서드 | 엔티티 생성은 `Xxx.create(...)` 정적 팩토리, 응답 변환은 `XxxResponseDto.from(entity)`. |
| 엔티티 연관관계 | `@Getter`, `@NoArgsConstructor(access = PROTECTED)`를 쓰고 setter 를 만들지 않는다. 상태 변경은 도메인 메서드로만 한다. 모두 `LAZY`. 목록 조회는 fetch join 또는 `@EntityGraph` 로 N+1 을 막는다. |
| 요청 DTO 검증 API 응답 | 확정된 항목(enum, 필수값)만 Bean Validation 을 적용한다. 위경도 범위, URL 형식, 시간 순서는 데이터셋 확정 후 `TBD`. 컨트롤러는 엔티티를 반환하지 않는다. 서비스가 DTO 를 반환하고 응답은 `ApiResultDto<T>`로 감싼다. |

## 3. 패키지 구조

도메인별로 나누고, 도메인 안에서 계층(entity, repository, service, controller, dto)을 나눈다.

```text
com.npjourney
├─ common
│   ├─ enums/        DbValueEnum, ParkName, RegionName, ... (18 개)
│   ├─ converter/    AbstractDbValueConverter, ParkNameConverter, ...
│   ├─ embeddable/   GeoPoint, SourceInfo, ExternalRef, PlaceRef, ThemeCardCourseId
│   ├─ entity/       BaseCreatedEntity, BaseTimeEntity
│   ├─ exception/    BusinessException, ErrorCode, GlobalExceptionHandler
│   ├─ dto/          ApiResultDto, ErrorResponseDto, GeoPointDto
│   └─ config/       JpaAuditingConfig, JacksonConfig
├─ user      entity/ repository/ service/ controller/ dto/
├─ session   entity/ repository/ service/ controller/ dto/
├─ place     entity/ repository/ service/ controller/ dto/ resolver/ importer/
├─ theme     entity/ repository/ service/ controller/ dto/
├─ journey   entity/ repository/ service/ controller/ dto/
├─ record    entity/ repository/ service/ controller/ dto/   (photo, story, event)
└─ pipeline  service/ engine/ client/ dto/ config/           (Step A~F, 외부 연동)
```

## 4. 클래스 개요와 관계

### 4.1 클래스 규모

| 분류 | 수 | 비고 |
| --- | --- | --- |
| 엔티티 | 14 | 6 장 |
| enum | 18 (+3) | DB 저장 18 개 + 비저장 RelaxationStage, ReplanReason, EditOperationType 3 개(5.1) |
| 임베더블·부모 엔티티 | 7 | `GeoPoint`, `SourceInfo`, `ExternalRef`, `PlaceRef`, `ThemeCardCourseId`, `BaseCreatedEntity`, `BaseTimeEntity` |
| Repository | 16 | 기본 저장소 14 개 + Query 저장소 2 개(7 장) |
| DTO | 65 | API 입력·출력, 데이터 운반, 적재용(8 장) |
| 컨트롤러 | 10 | 관리자용 `AdminPlaceController` 1 개 포함(선택) |
| 서비스 | 10 | 도메인 서비스(9 장). 파이프라인 서비스는 10 장 |

### 4.2 엔티티 관계

14 개 엔티티의 관계이다. 실선 화살표는 연관관계, 속이 찬 마름모는 부모가 삭제되면 함께 삭제되는 소유 관계, 점선은 DB 에 FK 가 없는 참조이다. 색은 도메인 그룹을 나타낸다(청록: 사용자·조건, 노랑: 원천 데이터, 회색: 테마, 파랑: Journey, 보라: 기록).

![그림 1. 엔티티 관계 다이어그램](images/csd-fig1.png)

*그림 1. 엔티티 관계 다이어그램*

`EventLog` 는 `userId`, `sessionId`, `journeyId` 를 연관관계 없이 값으로만 보관한다. 세 FK 가 모두 SET NULL 이고 분석용

로그이기 때문이다. `NationalParkCourse`, `LocalPoi` 와 `JourneyItem` 의 관계는 DB FK 없이 `PlaceRef`(`placeType` + `placeRefId`)로 연결하며, 존재 검증은 `PlaceResolver` 가 담당한다.

## 5. 공통 클래스

### 5.1 enum

DB 에 한글 값이 저장되므로 `@Enumerated(STRING)`(상수 이름 저장)을 쓰지 않고, 모든 enum 이 `DbValueEnum` 을 구현해 변환기로 저장한다.

| enum | 상수 (DB 값) | 사용처·비고 |
| --- | --- | --- |
| `ParkName` | `NAEJANGSAN`(내장산), `DEOGYUSAN`(덕유산) | session_condition.region, theme_card.region, journey.region, national_park_course.park_name. `region()`으로 소속 지역 반환 |
| `RegionName` | `JEONGEUP`(정읍), `MUJU`(무주) | national_park_course.region, local_poi.region |
| `StaminaLevel` | `LIGHT`(가볍게), `NORMAL`(보통), `ACTIVE`(적극적) | user_profile.stamina_level |
| `TransportType` | `PRIVATE_CAR`(자차), `PUBLIC_TRANSPORT`(대중교통), `GROUP_BUS`(단체버스) | user_profile.mobility_pref, session_condition.transport, journey.transport |
| `DurationType` | `DAY_TRIP`(당일), `ONE_NIGHT`(1 박2 일) | session_condition.duration_type, journey.duration_type |
| `WalkLevel` | `EASY`(쉬움), `NORMAL`(보통), `HARD`(어려움) | session_condition.max_walk_level. `allowedDifficulties()`가 Step B 의 난이도 필터 값을 반환 |
| `Difficulty` | `EASY`(쉬움), `NORMAL`(보통), `HARD`(어려움) | national_park_course.difficulty |
| `SlopeType` | `FLAT`(평지), `GENTLE`(완경사), `STEEP`(급경사) | national_park_course.slope_type |
| `PoiCategory` | `FOOD`(식음), `SIGHTSEEING`(관광), `EXPERIENCE`(체험), `LODGING`(숙박), `COMMERCIAL`(상권) | local_poi.category |
| `PlaceCategory` | `TRAIL`(탐방) + `PoiCategory` 의 5 개 상수와 같은 값 | journey_item.category. `from(PoiCategory)`로 변환 |
| `PlaceType` | `PARK_COURSE`(park_course), `LOCAL_POI`(local_poi) | journey_item.place_type (다형 참조 분기) |
| `JourneyStatus` | `PLANNING`(계획중), `IN_PROGRESS`(진행중), `COMPLETED`(종료) | journey.status. `canChangeTo(next)`로 전이 검증 |
| `DataSource` | `PLAN_A_OFFICIAL`(PLAN_A_공단), `PLAN_B_PUBLIC`(PLAN_B_공공), `PLAN_B_TEAM`(PLAN_B_팀조사) | course/poi/journey_item 의 source. `priority()`가 0, 1, 2 를 반환(F05 정렬 기준) |
| `AddedVia` | `INITIAL`, `LOCAL_ADD`, `EDIT`, `REPLAN` (DB 값은 소문자) | journey_item.added_via |
| `EditType` | `MANUAL_EDIT`, `REPLAN`, `LOCAL_ADD` (DB 값은 소문자) | journey_edit_log.edit_type |
| `MatchStatus` | `AUTO`, `MANUAL`, `UNMATCHED` (DB 값은 소문자) | photo.match_status |
| `RestLevel` | `BASIC(보통)`, `OFTEN(자주)` | session_condition.rest_level (D-4 '휴식은 자주') |
| `ReasonStatus` | `PENDING`, `DONE`, `FAILED (DB 값도 같은 대문자)` | journey.reason_status. Step E 추천 이유 생성 상태 |
| `RelaxationStage` | `ALL_CONDITIONS`, `WITHOUT_WALK_LEVEL`, `WITHOUT_COMPANION`, `THEME_FALLBACK` | DB 에 저장하지 않는 파이프라인용 enum. Step B-2 의 조건 완화 4 단계 |
| `ReplanReason` | `REDUCE_WALK`, `ADD_REST`, `PREFER_TRANSIT`, `KEEP_GROUP_BUS`, `SWITCH_INDIVIDUAL`, `DELAY`, `WEATHER`, `UNAVAILABLE` | DB 변환기 없이 상수 이름을 콤마로 저장(journey_edit_log.reason_codes). 사용자가 고르는 것은 앞 5 개, DELAY·WEATHER 는 시스템이 판단, UNAVAILABLE(통제·이용불가)은 후순위 |
| `EditOperationType` | `REMOVE`, `REPLACE`, `REORDER`, `ADD` | DB 에 저장하지 않는 편집 연산 종류(M-2·B-3 의 미리보기·적용) |

### 5.2 변환기·임베더블·부모 엔티티·예외

| 클래스 | 종류 | 설명 |
| --- | --- | --- |
| `DbValueEnum` | 인터페이스 | `String dbValue()`. 모든 DB 저장 enum 이 구현 |
| `AbstractDbValueConverter<E>` | 추상 클래스 | `AttributeConverter<E, String>` 구현. enum ↔ DB 문자열 변환 로직을 한 곳에 둔다 |
| `XxxConverter` (18 개) | `@Converter` | enum 마다 추상 클래스를 상속하는 얇은 클래스(JPA 가 구체 타입을 요구하기 때문). 예: `ParkNameConverter` |
| `GeoPoint` | `@Embeddable` | `lat`, `lng`(`Double`). 코스·POI·`journey_item` 은 NOT NULL, 출발지·사진 GPS 는 `@AttributeOverride` 로 컬럼명(`departure_lat` 등)을 지정하고 NULL 허용 |
| `SourceInfo` | `@Embeddable` | `source`(`DataSource`), `sourceUrl`. 코스·POI 는 source NOT NULL, `journey_item` 은 NULL 허용(미결정 1 번) |
| `ExternalRef` | `@Embeddable` | `provider`(NOT NULL, 기본 `'MANUAL'`), `externalId`. 재적재 upsert 키 |
| `PlaceRef` | `@Embeddable` | `placeType`, `placeRefId`. `journey_item` 의 다형 참조. DB FK 없음 |
| `ThemeCardCourseId` | `@Embeddable` | `themeId`, `courseId`. `theme_card_course` 의 복합 PK. `Serializable`, `equals`/`hashCode` 구현 |
| `BaseCreatedEntity` | `@MappedSuperclass` | `createdAt`(`@CreatedDate`) |
| `BaseTimeEntity` | `@MappedSuperclass` | `BaseCreatedEntity` 상속 + `updatedAt`(`@LastModifiedDate`). DB 의 `updated_at` 트리거와 함께 동작 |
| `BusinessException`, `ErrorCode` | 예외 | 업무 예외의 부모와 오류 코드 enum(11 장). `XxxNotFoundException` 은 이를 상속 |
| `GlobalExceptionHandler` | `@RestControllerAdvice` | 예외를 `ErrorResponseDto` 로 변환 |
| `ApiResultDto<T>`, `ErrorResponseDto` | DTO | `ApiResultDto`: `success`, `data`, `error`. `ErrorResponseDto`: `code`, `message` |

## 6. 엔티티 상세

필드 표는 테이블 명세서 v3 의 컬럼과 1:1 로 대응한다. 표의 “타입”은 Java 타입이며, `timestamptz` 는 `OffsetDateTime` 으로 옮긴다.

### 6.1 AppUser (app_user)

게스트 세션과 회원 계정을 함께 담는 공용 앵커. 다른 모든 엔티티가 `userId` 로 참조한다.  관련 기능: F12

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| userId | String | user_id | `@Id`. 게스트는 UUID 문자열, 회원은 계정 식별자 |
| guest | boolean | is_guest | NOT NULL, 기본 true |
| createdAt | OffsetDateTime | created_at | `BaseCreatedEntity` |

도메인 메서드

- `createGuest(uuid)`, `createMember(accountId)`: 정적 팩토리

### 6.2 UserProfile (user_profile)

지속적으로 기억하는 개인화 정보. `AppUser` 와 1:1 이고 PK 가 곧 FK 이다.  관련 기능: F02

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| userId | String | user_id | `@Id`, `@MapsId` |
| user | AppUser | user_id | `@OneToOne(fetch = LAZY)` |
| staminaLevel | StaminaLevel | stamina_level | NULL 허용 |
| travelStyle | String | travel_style | 콤마 구분 태그(허용 태그 목록은 팀 확정 필요) |
| foodPref | String | food_pref | 자유 텍스트 |
| mobilityPref | TransportType | mobility_pref | NULL 허용 |
| interests | String | interests | v1.2 추가. 콤마 구분 태그(역사·문화·사진 등). Figma R-4 "관심사" 섹션과 매핑. 요구사항정리서 2.4 절 "선호활동"·3.1 절(F02) "관심사" 용어 차이는 이 필드로 통일 |
| createdAt, updatedAt | OffsetDateTime | created_at, updated_at | `BaseTimeEntity` |

도메인 메서드

- `update(staminaLevel, travelStyle, foodPref, mobilityPref, interests)`

### 6.3 SessionCondition (session_condition)

이번 여행에서만 적용되는 조건. Step A 출력(9 필드)과 폼 입력, 출발 좌표를 함께 담는다. 게스트 진입 단계를 고려해 대부분 NULL 을 허용한다.  관련 기능: F01

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| sessionId | String | session_id | `@Id`. UUID 문자열을 직접 할당 |
| user | AppUser | user_id | `@ManyToOne(LAZY)`, NULL 허용(게스트) |
| theme | ThemeCard | theme_id | `@ManyToOne(LAZY)`, NULL 허용(테마로 시작하지 않은 경우) |
| region | ParkName | region | Step A 출력 |
| purpose | String | purpose |  |
| companion | String | companion | Step A 출력. 자유 텍스트(어휘 미확정, 미결정 5 번) |
| foodPref | String | food_pref | Step A 출력. 이번 여행 한정 음식 선호(v2) |
| date | LocalDate | date |  |
| durationType | DurationType | duration_type | Step A 출력 |
| departurePoint | String | departure_point | 출발지 텍스트 |
| departure | GeoPoint | departure_lat, departure_lng | `@Embedded` + `@AttributeOverride`. NULL 허용(v3). 프론트 선택 좌표 우선, 없으면 지오코딩 |
| availableTimeStart, availableTimeEnd | LocalTime | available_time_start, available_time_end |  |
| transport | TransportType | transport | Step A 출력 |
| maxWalkLevel | WalkLevel | max_walk_level | Step A 출력 |
| travelStyle | String | travel_style | v4 추가. Step A 출력·D-4 칩('사진 위주', '경치는 한적'). 이번 여행 한정 성향 태그, 콤마 구분(user_profile.travel_style 과 같은 어휘). NULL 허용 |
| restLevel | RestLevel | rest_level | v4 추가. Step A 출력·D-4 '휴식은 자주' 칩. Journey Engine 의 휴식·체류 슬롯 입력. NULL 허용 |
| refineText | String | refine_text | v4 추가. D-4 자유 텍스트 원문(선택) |
| budget | Integer | budget | Step A 출력 |
| accommodationNeeded | boolean | accommodation_needed | NOT NULL, 기본 false |
| accommodationType | String | accommodation_type |  |
| groupMeta | GroupMeta | - | `@OneToOne(mappedBy = "session", cascade = ALL)` |
| createdAt | OffsetDateTime | created_at | `BaseCreatedEntity` |

도메인 메서드

- `applyExtracted(ExtractedConditionDto)`: Step A 결과 9 필드 중 비어 있는 항목만 반영(폼 값 우선, ConditionMergePolicy)

- `applyForm(SessionConditionRequestDto)`: 폼 입력 반영

- `applyQuickAnswers(List<String>): D-4 빠른 답변 칩을 코드로 매핑해 travelStyle·restLevel·foodPref 에 반영(LLM 미사용)`

- `attachGroupMeta(GroupMeta)`

- `assignUser(AppUser)`: 게스트 세션을 회원에 연결

### 6.4 GroupMeta (group_meta)

단체버스를 선택한 세션에만 생기는 하위 입력값. Journey Engine 의 규칙 기반 입력이며 LLM 에는 노출되지 않는다. 관련 기능: F01, F07

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| sessionId | String | session_id | `@Id`, `@MapsId` |
| session | SessionCondition | session_id | `@OneToOne(fetch = LAZY)` |
| gatherPoint | String | gather_point |  |
| parkingAvailable | Boolean | parking_available |  |
| expectedHeadcount | Integer | expected_headcount |  |
| needsGroupMeal | boolean | needs_group_meal | NOT NULL, 기본 false |
| needsReservation | boolean | needs_reservation | NOT NULL, 기본 false |

도메인 메서드

- `update(...)`

### 6.5 NationalParkCourse (national_park_course)

국립공원 탐방코스 원본 데이터. Retrieval 대상이자 Step E 의 근거 데이터이다.  관련 기능: F05

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| courseId | Long | course_id | `@Id`, `IDENTITY` |
| parkName | ParkName | park_name | NOT NULL |
| region | RegionName | region | NOT NULL |
| courseName | String | course_name | NOT NULL |
| difficulty | Difficulty | difficulty | NOT NULL |
| distanceKm | Float | distance_km | real |
| durationMin | Integer | duration_min |  |
| slopeType | SlopeType | slope_type |  |
| point | GeoPoint | lat, lng | `@Embedded`, NOT NULL |
| facilities | String | facilities |  |
| restrictions | String | restrictions | 통제·안전 공지 |
| imageUrl | String | image_url | v4 추가. 표시용 대표 이미지(D-1a·B-5). NULL 허용 |
| description | String | description | v4 추가. 표시용 소개글. 원천 데이터의 소개를 그대로 사용(AI 생성 금지) |
| operatingHours | String | operating_hours | v4 추가. 이용시간 텍스트(B-5 카드). NULL 허용 |
| externalRef | ExternalRef | provider, external_id | `@Embedded`(v3). `(provider, external_id)` 부분 UNIQUE |
| sourceInfo | SourceInfo | source, source_url | `@Embedded`, source NOT NULL |
| updatedAt | OffsetDateTime | updated_at | `@LastModifiedDate` |
| (미매핑) | - | search_vector | tsvector 생성 컬럼. 엔티티에 매핑하지 않고 네이티브 쿼리로만 사용 |

도메인 메서드

- `updateFrom(NormalizedCourseDto)`: 재적재 시 값 갱신

### 6.6 LocalPoi (local_poi)

정읍·무주 지역 콘텐츠(식음·관광·체험·숙박·상권). `NationalParkCourse` 와 대칭인 Retrieval 대상이다.  관련 기능: F05, F06

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| poiId | Long | poi_id | `@Id`, `IDENTITY` |
| region | RegionName | region | NOT NULL |
| category | PoiCategory | category | NOT NULL |
| name | String | name | NOT NULL |
| address | String | address | v3 추가. 지오코딩 입력값, 화면 표시용 |
| tags | String | tags | 콤마 구분 태그 |
| point | GeoPoint | lat, lng | `@Embedded`, NOT NULL |
| businessHours | String | business_hours |  |
| priceLevel | Short | price_level | 1~3 |
| suitableFor | String | suitable_for | 동반유형 태그. 자유 텍스트(미결정 5 번) |
| imageUrl | String | image_url | v4 추가. 표시용 대표 이미지(B-2·B-3·B-5). NULL 허용 |
| description | String | description | v4 추가. 표시용 소개글(B-3). 원천 데이터의 소개를 그대로 사용(AI 생성 금지) |
| externalRef | ExternalRef | provider, external_id | `@Embedded`(v3) |
| sourceInfo | SourceInfo | source, source_url | `@Embedded`, source NOT NULL |
| updatedAt | OffsetDateTime | updated_at | `@LastModifiedDate` |
| (미매핑) | - | search_vector | 코스와 동일 |

도메인 메서드

- `updateFrom(NormalizedPoiDto)`

### 6.7 ThemeCard (theme_card)

목적지 미정 사용자를 위한 테마 카드. `introStory` 는 사전 작성 또는 생성형 AI 보강 문구이며 런타임 LLM 호출 대상이 아니다.  관련 기능: F03

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| themeId | Long | theme_id | `@Id`, `IDENTITY` |
| themeName | String | theme_name | NOT NULL |
| region | ParkName | region | NULL 이면 권역 무관 |
| introStory | String | intro_story |  |
| miniTimeline | String | mini_timeline |  |
| imageUrl | String | image_url | v4 추가. D-1·D-1a 대표 이미지. NULL 허용 |
| sortOrder | int | sort_order | NOT NULL, 기본 0 |
| courseLinks | List<ThemeCardCourse> | - | `@OneToMany(mappedBy = "themeCard")` |
| createdAt | OffsetDateTime | created_at | `BaseCreatedEntity` |

### 6.8 ThemeCardCourse (theme_card_course)

테마와 탐방코스의 다대다 매핑(팀 사전 큐레이션). Step B-2 의 최종 폴백에 쓰인다.  관련 기능: F03

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| id | ThemeCardCourseId | theme_id, course_id | `@EmbeddedId` |
| themeCard | ThemeCard | theme_id | `@ManyToOne(LAZY)`, `@MapsId("themeId")` |
| course | NationalParkCourse | course_id | `@ManyToOne(LAZY)`, `@MapsId("courseId")` |

### 6.9 Journey (journey)

확정된 여행 일정의 헤더. URL 에 노출되므로 추측이 어려운 UUID 를 쓰고, 하위 데이터(`items`)의 생명주기를 소유한다. 관련 기능: F04, F07, F08, F12

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| journeyId | UUID | journey_id | `@Id`, `@UuidGenerator` |
| user | AppUser | user_id | `@ManyToOne(LAZY)`, NULL 허용(탈퇴 시 SET NULL) |
| session | SessionCondition | session_id | `@ManyToOne(LAZY)`, NULL 허용(세션 만료 시 SET NULL) |
| region | ParkName | region | NOT NULL |
| title | String | title |  |
| status | JourneyStatus | status | NOT NULL, 기본 `PLANNING` |
| durationType | DurationType | duration_type |  |
| transport | TransportType | transport |  |
| startDate | LocalDate | start_date |  |
| originName | String | origin_name | v4 추가. 출발지 이름 스냅샷(세션이 삭제되어도 유지). NULL 허용 |
| origin | GeoPoint | origin_lat, origin_lng | v4 추가. @Embedded + @AttributeOverride. 출발지 좌표 스냅샷. NULL 허용 |
| departureTime | OffsetDateTime | departure_time | v4 추가. 출발 시각(Step D 결과) |
| originTravelMin | Integer | origin_travel_min | v4 추가. 출발지 → 첫 장소 이동시간(Step C) |
| originTravelEstimated | boolean | origin_travel_estimated | v4 추가. NOT NULL, 기본 false. 근사치 여부(B-5 점선) |
| returnTravelMin | Integer | return_travel_min | v4 추가. 마지막 장소 → 귀가지 이동시간. 예상 귀가 시각 = 마지막 장소 출발시간 + 이 값(저장하지 않고 계산) |
| returnTravelEstimated | boolean | return_travel_estimated | v4 추가. NOT NULL, 기본 false |
| memo | String | memo | v4 추가. R-1 '오늘 기억하고 싶은 순간'. Step F 입력에 포함 |
| reasonStatus | ReasonStatus | reason_status | v4 추가. NOT NULL, 기본 DONE. Step E 추천 이유 생성 상태(PENDING·DONE·FAILED) |
| items | List<JourneyItem> | - | `@OneToMany(mappedBy = "journey", cascade = ALL, orphanRemoval = true)`, `@OrderBy("seqNo")` |
| createdAt, updatedAt | OffsetDateTime | created_at, updated_at | `BaseTimeEntity` |

도메인 메서드

- `addItem(JourneyItem)`

- `replaceItemsFrom(seqNo, newItems)`: F10 재계획 시 남은 구간 교체(완료 구간은 유지)

- `changeStatus(next)`: 계획중 → 진행중 → 종료 순서만 허용, 위반 시 예외

- `rename(title)`

- `completedItems()`, `remainingItems()`

- `removeItem(itemId): M-2 빼기. 삭제 후 seqNo 를 다시 매기고 뒤 구간을 재계산한다(orphanRemoval)`

- `updateTiming(TimelineDto): 출발 시각과 출발·귀가 구간 반영`

- `updateMemo(String)`

- `markReasonStatus(ReasonStatus)`

### 6.10 JourneyItem (journey_item)

일정표의 한 줄. 코스와 지역 콘텐츠를 다형 참조로 담고, 장소명·좌표·출처는 생성 시점에 복사한 스냅샷이다(원본과 연관관계 없음).  관련 기능: F04, F07~F11

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| itemId | Long | item_id | `@Id`, `IDENTITY` |
| journey | Journey | journey_id | `@ManyToOne(LAZY)`, NOT NULL |
| seqNo | int | seq_no | NOT NULL. `UNIQUE(journey_id, seq_no) DEFERRABLE INITIALLY DEFERRED` |
| placeRef | PlaceRef | place_type, place_ref_id | `@Embedded`. DB FK 없음, 존재 검증은 `PlaceResolver` |
| placeName | String | place_name | NOT NULL. 스냅샷 |
| point | GeoPoint | lat, lng | `@Embedded`, NOT NULL. 스냅샷(v3) |
| category | PlaceCategory | category | NOT NULL |
| arrivalTime, departureTime | OffsetDateTime | arrival_time, departure_time | 도착 < 출발 |
| durationMin | Integer | duration_min | 체류시간. `StayTimePolicy` 결과를 저장 |
| travelTimeToNextMin | Integer | travel_time_to_next_min | 다음 장소까지 이동시간(Step C). 마지막 장소는 NULL 이고 귀가 구간은 journey.returnTravelMin 으로 표현 |
| travelEstimated | boolean | travel_estimated | v4 추가. NOT NULL, 기본 false. 다음 장소까지 이동시간이 근사치인지 여부(B-5 점선 표시 근거) |
| completed | boolean | is_completed | NOT NULL, 기본 false. F10 에서 완료 구간 고정 |
| recommendReason | String | recommend_reason | Step E 결과. 실패 시 NULL (생성 중에도 NULL. 상태는 journey.reasonStatus) |
| sourceInfo | SourceInfo | source, source_url | `@Embedded`. source NULL 허용(미결정 1 번) |
| addedVia | AddedVia | added_via | NOT NULL, 기본 `INITIAL` |
| createdAt, updatedAt | OffsetDateTime | created_at, updated_at | `BaseTimeEntity` |

도메인 메서드

- `markCompleted()`

- `changePlace(PlaceCandidateDto)`: 장소를 바꿀 때 스냅샷 컬럼 전체 갱신, `addedVia = EDIT`

- `applySlot(TimelineSlotDto)`: 도착·출발·체류·이동시간 반영(근사치 여부 travelEstimated 포함)

- `updateReason(String)`

### 6.11 JourneyEditLog (journey_edit_log)

수정·재계획의 변경 전/후 스냅샷 이력. 선택적 테이블이므로 제외해도 다른 클래스는 동작한다.  관련 기능: F09, F10

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| logId | Long | log_id | `@Id`, `IDENTITY` |
| journey | Journey | journey_id | `@ManyToOne(LAZY)`, NOT NULL |
| editType | EditType | edit_type | NOT NULL |
| reasonText | String | reason_text |  |
| reasonCodes | String | reason_codes | v4 추가. ReplanReason 상수 이름을 콤마로 구분해 저장. NULL 허용 |
| beforeSnapshot, afterSnapshot | JsonNode | before_snapshot, after_snapshot | `@JdbcTypeCode(SqlTypes.JSON)`. `journey_item` 직렬화(`lat`/`lng` 포함). 출발·귀가 값(departureTime, originTravelMin, returnTravelMin)도 함께 담는다 |
| createdAt | OffsetDateTime | created_at | `BaseCreatedEntity` |

도메인 메서드

- `of(journey, editType, reasonText, before, after)`

### 6.12 Photo (photo)

여행 중 업로드한 사진과 EXIF 정보. 매칭되지 않은 사진(`UNMATCHED`)은 Step F 입력에서 제외한다.  관련 기능: F13

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| photoId | Long | photo_id | `@Id`, `IDENTITY` |
| journey | Journey | journey_id | `@ManyToOne(LAZY)`, NOT NULL |
| journeyItem | JourneyItem | journey_item_id | `@ManyToOne(LAZY)`, NULL 허용(매칭 실패) |
| fileUrl | String | file_url | NOT NULL. 서버가 저장한 뒤 발급한 URL(PhotoStorage) |
| takenAt | OffsetDateTime | taken_at | EXIF 촬영시간 |
| gps | GeoPoint | gps_lat, gps_lng | `@Embedded` + `@AttributeOverride`, NULL 허용 |
| matchStatus | MatchStatus | match_status | NOT NULL, 기본 `UNMATCHED` |
| memo | String | memo |  |
| createdAt | OffsetDateTime | created_at | `BaseCreatedEntity` |

도메인 메서드

- `matchAuto(JourneyItem)`, `matchManual(JourneyItem)`, `unmatch()`

- `updateMemo(String)`

### 6.13 TravelStory (travel_story)

AI 여행기와 사용자 평가. `journey_id` UNIQUE 로 Journey 당 1 건을 보장한다.  관련 기능: F14, F15

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| storyId | Long | story_id | `@Id`, `IDENTITY` |
| journey | Journey | journey_id | `@OneToOne(LAZY)`, UNIQUE, NOT NULL |
| content | String | content | NOT NULL. LLM 원본과 사용자 수정본을 구분하지 않고 덮어씀 |
| rating | Short | rating | 1~5 |
| reuseIntent | Boolean | reuse_intent |  |
| createdAt, updatedAt | OffsetDateTime | created_at, updated_at | `BaseTimeEntity` |

도메인 메서드

- `updateContent(String)`

- `rate(rating, reuseIntent)`

### 6.14 EventLog (event_log)

사용자 행동·평가 이벤트. FK 가 모두 SET NULL 이라 연관관계 없이 값으로만 보관한다. Step A/E/F 의 LLM 호출 지표도 여기에 기록한다.  관련 기능: F15

| 필드 | 타입 | 컬럼 | 매핑·비고 |
| --- | --- | --- | --- |
| eventId | Long | event_id | `@Id`, `IDENTITY` |
| userId | String | user_id | 연관관계 없이 값만 보관, NULL 허용 |
| sessionId | String | session_id | NULL 허용 |
| journeyId | UUID | journey_id | NULL 허용 |
| eventType | String | event_type | NOT NULL. 상수는 `EventTypes` 클래스에 모아 관리(예: `journey_saved`, `llm_call`, `journey_item_removed`, `condition_conflict`) |
| payload | JsonNode | payload | `@JdbcTypeCode(SqlTypes.JSON)` |
| createdAt | OffsetDateTime | created_at | `BaseCreatedEntity` |

도메인 메서드

- `of(userId, sessionId, journeyId, eventType, payload)`

## 7. Repository

기본 저장소는 `JpaRepository` 를 상속하고, 정렬·범위 조건이 있는 검색은 Query 저장소로 분리한다. Query 저장소는 초보 팀이 다루기 쉽도록 QueryDSL 대신 `@Query`(JPQL)로 구현한다.

| 클래스 | 상속·방식 | 주요 메서드 |
| --- | --- | --- |
| `AppUserRepository` | `JpaRepository<AppUser, String>` | 기본 CRUD |
| `UserProfileRepository` | `JpaRepository<UserProfile, String>` | 기본 CRUD |
| `SessionConditionRepository` | `JpaRepository<SessionCondition, String>` | `findByUser_UserIdOrderByCreatedAtDesc`(재방문 조회, idx user_id) `findWithGroupMetaBySessionId`(`@EntityGraph`) |
| `GroupMetaRepository` | `JpaRepository<GroupMeta, String>` | 기본 CRUD |
| `NationalParkCourseRepository` | `JpaRepository<NationalParkCourse, Long>` | `findByExternalRef_ProviderAndExternalRef_ExternalId`(upsert 용) |
| `NationalParkCourseQueryRepository` | 커스텀(`@Query` JPQL) | `searchCandidates(criteria, limit)`: 공원명·난이도로 필터하고 `DataSource.priority()`(JPQL `CASE`) → `durationMin` 순 정렬, `Pageable` 로 개수 제한(F05) |
| `LocalPoiRepository` | `JpaRepository<LocalPoi, Long>` | `findByExternalRef_ProviderAndExternalRef_ExternalId`(upsert 용) |
| `LocalPoiQueryRepository` | 커스텀(`@Query` JPQL) | `findInBoundingBox(region, BoundingBox, categories)`(F06, Step B-1) |
| `ThemeCardRepository` | `JpaRepository<ThemeCard, Long>` | `findAllByOrderBySortOrderAsc`, `findByRegionOrRegionIsNull` |
| `ThemeCardCourseRepository` | `JpaRepository<ThemeCardCourse, ThemeCardCourseId>` | `findAllWithCourseByThemeId`(fetch join) |
| `JourneyRepository` | `JpaRepository<Journey, UUID>` | `findByUser_UserIdAndStatusOrderByUpdatedAtDesc` `findWithItemsByJourneyId`(`@EntityGraph`) |
| `JourneyItemRepository` | `JpaRepository<JourneyItem, Long>` | `findByJourney_JourneyIdOrderBySeqNoAsc` |
| `JourneyEditLogRepository` | `JpaRepository<JourneyEditLog, Long>` | `findByJourney_JourneyIdOrderByCreatedAtDesc` |
| `PhotoRepository` | `JpaRepository<Photo, Long>` | `findByJourney_JourneyId` `findByJourney_JourneyIdAndMatchStatusNot(UNMATCHED)`(Step F 입력) |
| `TravelStoryRepository` | `JpaRepository<TravelStory, Long>` | `findByJourney_JourneyId` |
| `EventLogRepository` | `JpaRepository<EventLog, Long>` | `countByEventTypeAndJourneyId`(LLM 호출 횟수 지표) |

## 8. DTO

API 입력·출력은 `RequestDto`, `ResponseDto`, 데이터만 나르는 객체는 `Dto` 로 끝낸다. 모두 Java `record` 로 만들고, 응답 DTO 는 `from(entity)` 정적 메서드로 변환한다. 필드 표기는 `이름: 타입`이다.

### 8.1 공통·사용자·조건 (F01, F02, F12)

| 클래스 | 필드 | 용도 |
| --- | --- | --- |
| `ApiResultDto<T>` | success: boolean, data: T, error: ErrorResponseDto | 모든 API 응답 래퍼 |
| `ErrorResponseDto` | code: String, message: String | 오류 응답 |
| `GeoPointDto` | lat: double, lng: double | 좌표 전달용(응답의 `mapRoute` 등) |
| `GuestSessionResponseDto` | userId: String | 게스트 생성 응답 |
| `UserProfileRequestDto` | staminaLevel: StaminaLevel, travelStyle: String, foodPref: String, mobilityPref: TransportType, interests: String | 프로필 저장 |
| `UserProfileResponseDto` | userId: String, staminaLevel, travelStyle, foodPref, mobilityPref, interests, updatedAt: OffsetDateTime | 프로필 조회 |
| `ConditionExtractRequestDto` | userId: String, sessionId: String(필수), themeId: Long, userText: String(선택), quickAnswers: List<String>(선택) | D-4 보완 입력 요청. 칩은 코드로 매핑하고 userText 가 있을 때만 Step A 호출 |
| `GroupMetaRequestDto` | gatherPoint: String, parkingAvailable: Boolean, expectedHeadcount: Integer, needsGroupMeal: boolean, needsReservation: boolean | 단체버스 하위 입력 |
| `GroupMetaResponseDto` | `GroupMetaRequestDto` 와 같은 필드 | 단체버스 정보 응답 |
| `SessionConditionRequestDto` | userId: String, themeId: Long, region: ParkName, purpose: String, companion: String, foodPref: String, date: LocalDate, durationType: DurationType, departurePoint: String, departureLat: Double, departureLng: Double, availableTimeStart: LocalTime, availableTimeEnd: LocalTime, transport: TransportType, maxWalkLevel: WalkLevel, budget: Integer, accommodationNeeded: boolean, accommodationType: String, groupMeta: GroupMetaRequestDto | 조건 입력 폼 저장 (budget·accommodationNeeded·accommodationType 은 D-3a·D-3b 신규 스텝에서 채워짐) |
| `SessionConditionResponseDto` | sessionId: String + `SessionConditionRequestDto` 와 같은 필드, travelStyle: String, restLevel: RestLevel, groupMeta: GroupMetaResponseDto | 조건 조회 |
| `SessionPrefillResponseDto` | profile: UserProfileResponseDto, lastSession: SessionConditionResponseDto | 재방문 사용자 폼 프리필 |

### 8.2 테마·Journey (F03, F04, F08, F11)

| 클래스 | 필드 | 용도 |
| --- | --- | --- |
| `ThemeCardResponseDto` | themeId: Long, themeName: String, region: ParkName, introStory: String, miniTimeline: String, imageUrl: String, courses: List<CourseSummaryResponseDto> | 테마 카드와 소속 코스 |
| `CourseSummaryResponseDto` | courseId: Long, parkName: ParkName, region: RegionName, courseName: String, difficulty: Difficulty, distanceKm: Float, durationMin: Integer, slopeType: SlopeType, lat: Double, lng: Double, source: DataSource, sourceUrl: String | 코스 요약 |
| `JourneyCreateRequestDto` | sessionId: String | Journey 생성 요청(F04) |
| `JourneyItemResponseDto` | itemId: Long, seqNo: int, placeType: PlaceType, placeRefId: Long, placeName: String, category: PlaceCategory, lat: Double, lng: Double, arrivalTime: OffsetDateTime, departureTime: OffsetDateTime, durationMin: Integer, travelTimeToNextMin: Integer, travelEstimated: boolean, completed: boolean, recommendReason: String, source: DataSource, sourceUrl: String, addedVia: AddedVia | 일정 한 줄. 출처 배지(F11)에 `source`, `sourceUrl` 사용 |
| `JourneyResponseDto` | journeyId: UUID, title: String, region: ParkName, status: JourneyStatus, durationType: DurationType, transport: TransportType, startDate: LocalDate, items: List<JourneyItemResponseDto>, origin: JourneyEndpointDto, timing: JourneyTimingDto, segments: List<RouteSegmentDto>, routeEstimated: boolean, reasonStatus: ReasonStatus, memo: String, mapRoute: List<GeoPointDto>, createdAt: OffsetDateTime, updatedAt: OffsetDateTime | Journey 상세. `mapRoute 는 origin 좌표에 이어 items 의 좌표를 seqNo 순으로 조립(직선 동선, F08). 근사치 구간은 segments 의 estimated 로 구분(B-5 점선). reasonStatus 가 PENDING 인 동안 recommendReason 은 NULL` |
| `JourneySummaryResponseDto` | journeyId: UUID, title: String, region: ParkName, status: JourneyStatus, startDate: LocalDate, itemCount: int | 계획중/진행중/종료 탭 목록 |
| `JourneyStatusUpdateRequestDto` | status: JourneyStatus | 상태 변경 |
| `JourneyEndpointDto` | name: String, point: GeoPointDto | 출발지 노드(B-1·M-1 '전주 출발', B-5 ① 마커) |
| `JourneyTimingDto` | departureTime: OffsetDateTime, originTravelMin: Integer, originTravelEstimated: boolean, returnTravelMin: Integer, returnTravelEstimated: boolean, returnArrivalTime: OffsetDateTime | 출발·귀가 구간. 예상 귀가 시각 = 마지막 장소 출발 + returnTravelMin. M-2 변경사항 확인, B-3 가용시간 초과 판단에 사용 |
| `RouteSegmentDto` | fromSeqNo: int(0 = 출발지), toSeqNo: int, durationMin: Integer, estimated: boolean | 지도(B-5) 구간. estimated = true 이면 점선으로 표시 |

### 8.3 지역 콘텐츠·수정·재계획 (F06, F09, F10)

| 클래스 | 필드 | 용도 |
| --- | --- | --- |
| `LocalPoiSearchRequestDto` | journeyId: UUID, category: PoiCategory | 지역 콘텐츠 조회(쿼리 파라미터) |
| `LocalPoiResponseDto` | poiId: Long, name: String, category: PoiCategory, address: String, lat: Double, lng: Double, businessHours: String, imageUrl: String, priceLevel: Short, suitableFor: String, tags: String, source: DataSource, sourceUrl: String, distanceFromAnchorM: Integer | 지역 콘텐츠 목록 |
| `JourneyItemAddRequestDto` | placeType: PlaceType, placeRefId: Long, afterSeqNo: int | 지역 콘텐츠 추가(B-3) · 편집 연산 payload |
| `JourneyItemReplaceRequestDto` | placeType: PlaceType, placeRefId: Long | 장소 교체(M-2) · 편집 연산 payload |
| `JourneyItemReorderRequestDto` | orderedItemIds: List<Long> | 순서 변경 · 편집 연산 payload |
| `ReplacementCandidateResponseDto` | placeType: PlaceType, placeRefId: Long, placeName: String, category: PlaceCategory, lat: Double, lng: Double, source: DataSource, sourceUrl: String | 대체 후보 |
| `ReplanRequestDto` | reasonCodes: List<ReplanReason>, targetItemId: Long(선택), reasonText: String(선택), currentTime: OffsetDateTime, currentLat: Double, currentLng: Double | 재계획 요청(현재 시각·위치). 사유 칩은 코드값, 자유 텍스트는 Step A 호출 지점으로 같은 코드값에 한해 해석 |
| `ReplanProposalResponseDto` | before: List<JourneyItemResponseDto>, after: List<JourneyItemResponseDto>, beforeTiming: JourneyTimingDto, afterTiming: JourneyTimingDto, reasonText: String | 기존 vs 변경 제안 비교(M-4). reasonText(변경 이유)는 코드값 템플릿으로 생성 |
| `ReplanConfirmRequestDto` | reasonCodes: List<ReplanReason>, targetItemId: Long(선택), reasonText: String(선택), currentTime: OffsetDateTime, currentLat: Double, currentLng: Double | 재계획 확정. 제안과 같은 입력으로 재계산(미결정 2 번) |
| `JourneyEditOperationDto` | type: EditOperationType, itemId: Long, add: JourneyItemAddRequestDto, replace: JourneyItemReplaceRequestDto, reorder: JourneyItemReorderRequestDto | 편집 연산 1 건(REMOVE·REPLACE·REORDER·ADD). type 에 맞는 필드만 사용 |
| `JourneyEditRequestDto` | operations: List<JourneyEditOperationDto> | 편집 미리보기·적용 요청. 클라이언트가 변경 목록을 들고 있다가 그대로 보낸다(되돌리기는 목록 비우기) |
| `JourneyEditPreviewResponseDto` | items: List<JourneyItemResponseDto>, before: JourneyTimingDto, after: JourneyTimingDto, deltaReturnMin: int, overAvailableTime: boolean, alternatives: List<ReplacementCandidateResponseDto> | 저장 없는 변경 결과. M-2 변경사항 확인(예상 귀가 18:40 → 19:05), B-3 '+35 분'과 가용시간 초과 여부와 대체 후보 |
| `PlaceDetailResponseDto` | placeType: PlaceType, placeRefId: Long, name: String, category: PlaceCategory, description: String, imageUrl: String, businessHours: String(코스는 operatingHours), address: String, tags: String, lat: Double, lng: Double, source: DataSource, sourceUrl: String | B-3·B-5 카드 상세. 원본 장소에서 조회(PlaceResolver)하며 없으면 PLACE_NOT_FOUND |

### 8.4 기록·평가 (F13~F15)

| 클래스 | 필드 | 용도 |
| --- | --- | --- |
| `PhotoUploadRequestDto` | journeyId: UUID(경로), file: MultipartFile, memo: String, takenAtOverride: OffsetDateTime(선택) | 사진 등록(multipart/form-data). 서버가 EXIF 를 읽고 PhotoStorage 에 저장한 뒤 fileUrl 발급(미결정 3 번) |
| `PhotoResponseDto` | photoId: Long, journeyItemId: Long, fileUrl: String, takenAt: OffsetDateTime, gps: GeoPointDto, matchStatus: MatchStatus, memo: String | 사진 조회 |
| `PhotoMatchRequestDto` | journeyItemId: Long | 수동 매칭 |
| `PhotoMemoUpdateRequestDto` | memo: String | 메모 수정 |
| `StoryGenerateRequestDto` | journeyId: UUID | 여행기 생성 요청 |
| `TravelStoryResponseDto` | storyId: Long, journeyId: UUID, content: String, rating: Short, reuseIntent: Boolean, updatedAt: OffsetDateTime | 여행기 조회 |
| `StoryUpdateRequestDto` | content: String | 여행기 수정 |
| `StoryRatingRequestDto` | rating: Short, reuseIntent: Boolean | 별점·재사용 의향 |
| `EventLogRequestDto` | eventType: String, sessionId: String, journeyId: UUID, payload: JsonNode | 행동 로그 수집 |
| `JourneyMemoUpdateRequestDto` | memo: String | R-1 '오늘 기억하고 싶은 순간' 저장(journey.memo) |

### 8.5 LLM·지도·파이프라인 내부 DTO

| 클래스 | 필드 | 용도 |
| --- | --- | --- |
| `ExtractedConditionDto` | region: ParkName, companion: String, durationType: DurationType, transport: TransportType, maxWalkLevel: WalkLevel, foodPref: String, travelStyle: String, restLevel: RestLevel, budget: Integer | Step A 출력 9 필드(RAG 구현방안 4.3 절)와 1:1. 모두 nullable 이며 세션에는 빈 항목만 병합 |
| `ReasonPromptItemDto` | seqNo: int, name: String, category: PlaceCategory, source: DataSource, difficulty: Difficulty, durationMin: Integer, distanceFromPreviousKm: Double | Step E 프롬프트 입력. 키는 `seqNo`(코스·POI 의 ID 충돌 방지) |
| `ReasonResultDto` | seqNo: int, reason: String | Step E LLM 응답. `source` 는 응답 값이 아니라 DB 값을 사용 |
| `VisitLogItemDto` | time: OffsetDateTime, placeName: String, photoCount: int, memos: List<String> | Step F 방문기록 입력 |
| `VisitLogDto` | items: List<VisitLogItemDto>, tripMemo: String | Step F 입력 전체(장소별 방문기록 + journey.memo) |
| `RouteRequestDto` | from: GeoPointDto, to: GeoPointDto, transport: TransportType | 지도 API 경로 요청 |
| `RouteResultDto` | durationMin: int, distanceM: int, estimated: boolean | `estimated = true` 는 좌표 근사치(API 미사용). 최종 일정에 들어간 구간의 값은 journey_item.travel_estimated, journey.origin_travel_estimated·return_travel_estimated 로 저장한다(후보 사전 필터의 Haversine 근사와 구분) |
| `GeocodeResultDto` | lat: Double, lng: Double, matchedAddress: String | 지오코딩 결과 |
| `WeatherForecastDto` | (기상청 API 확정 후 정의) | 재계획 트리거용 |
| `CandidateSearchCriteriaDto` | region: ParkName, walkLevel: WalkLevel, companion: String, stage: RelaxationStage | Step B 검색 조건 |
| `PlaceCandidateDto` | placeType: PlaceType, placeRefId: Long, name: String, category: PlaceCategory, point: GeoPointDto, source: DataSource, sourceUrl: String, stayMin: Integer, difficulty: Difficulty, durationMin: Integer, tags: String | 코스·POI 를 같은 형태로 다루는 후보. `PlaceResolver` 의 반환 타입이기도 함 |
| `CandidateSetDto` | candidates: List<PlaceCandidateDto>, stage: RelaxationStage, fallbackThemes: List<ThemeCardResponseDto> | Step B 결과. 어느 완화 단계에서 나왔는지 포함 |
| `PlanInputDto` | candidates: List<PlaceCandidateDto>, origin: GeoPointDto, startTime: OffsetDateTime, endTime: OffsetDateTime, returnPoint: GeoPointDto, restMin: Integer, transport: TransportType, walkLevel: WalkLevel, staminaLevel: StaminaLevel, companion: String, groupMeta: GroupMetaResponseDto, lockedItems: List<TimelineSlotDto> | Journey Engine 입력. 재계획도 같은 입력을 사용하고 `lockedItems` 가 완료 구간. staminaLevel 은 user_profile 에서 가져오며, 게스트처럼 프로필이 없으면 companion 유형으로부터의 기본 추정값을 쓴다(13 장 #13). endTime 은 귀가 도착 마감(마지막 장소→returnPoint 이동시간 포함, returnPoint 기본값은 origin). restMin 은 ADD_REST 사유의 휴식 슬롯 분. 재계획에서 origin 은 현재 위치 |
| `TimelineDto` | departure: OffsetDateTime, originTravelMin: Integer, originTravelEstimated: boolean, slots: List<TimelineSlotDto>, returnTravelMin: Integer, returnTravelEstimated: boolean, returnArrival: OffsetDateTime | Journey Engine 출력 |
| `TimelineSlotDto` | seqNo: int, placeType: PlaceType, placeRefId: Long, placeName: String, category: PlaceCategory, point: GeoPointDto, arrival: OffsetDateTime, departure: OffsetDateTime, stayMin: int, travelToNextMin: Integer, travelEstimated: boolean, source: DataSource, sourceUrl: String | 타임라인의 한 칸 |

### 8.6 장소 데이터 적재 DTO

| 클래스 | 필드 | 용도 |
| --- | --- | --- |
| `RawPlaceDto` | provider: String, externalId: String, name: String, category: String, address: String, lat: Double, lng: Double, tags: String, businessHours: String, imageUrl: String, description: String, priceLevel: Integer, suitableFor: String, source: String, sourceUrl: String, attributes: Map<String, String> | 원천 데이터를 있는 그대로 담은 값. 원천별 추가 필드는 `attributes` |
| `NormalizedCourseDto` | provider, externalId, parkName: ParkName, region: RegionName, courseName, difficulty: Difficulty, distanceKm: Float, durationMin: Integer, slopeType: SlopeType, point: GeoPointDto, facilities, restrictions, operatingHours, imageUrl, description, source: DataSource, sourceUrl | 검증·정규화가 끝난 코스 값. `NationalParkCourse.updateFrom` 의 입력 |
| `NormalizedPoiDto` | provider, externalId, region: RegionName, category: PoiCategory, name, address, point: GeoPointDto, tags, businessHours, imageUrl, description, priceLevel: Short, suitableFor, source: DataSource, sourceUrl | 검증·정규화가 끝난 POI 값. `LocalPoi.updateFrom` 의 입력 |
| `ImportReportDto` | total: int, inserted: int, updated: int, failed: int, failures: List<ImportFailureDto> | 적재 결과 리포트(팀 검토용) |
| `ImportFailureDto` | externalId: String, name: String, reason: String | 적재 실패 건 |

### 8.7 로직을 가진 모델 (접미사 없음)

| 클래스 | 설명 |
| --- | --- |
| `BoundingBox` | 중심 좌표와 반경(km)으로 위경도 범위를 계산한다. `contains(lat, lng)`, `minLat()`, `maxLat()`, `minLng()`, `maxLng()`. 반경 5km 는 위경도 ±0.045(RAG 구현방안 Step B-1) |
| `TravelTimeMatrix` | 후보 장소 쌍의 이동시간 표. `put(from, to, RouteResultDto)`, `get(from, to)` |
| `RelaxationStage` | Step B-2 조건 완화 4 단계 enum(5 장) |
| `ConditionMergePolicy` | 폼 값 우선 병합 규칙. merge(session, extracted)가 세션에서 비어 있는 항목만 Step A 결과로 채우고 (반영 항목, 충돌 항목)을 돌려준다. 충돌은 event_log(condition_conflict)에 남긴다 |
| `ReplanIntentResolver` | 재계획 사유 코드를 Journey Engine 입력으로 바꾼다. resolve(reasonCodes, PlanInputDto) → 조정된 PlanInputDto. REDUCE_WALK 는 walkLevel 하향, ADD_REST 는 restMin 설정, PREFER_TRANSIT 는 transport 변경, SWITCH_INDIVIDUAL 은 GroupMeta 제약 해제(전환 후 이동수단은 미결정 10 번) |

## 9. 컨트롤러와 서비스

### 9.1 컨트롤러와 엔드포인트

엔드포인트 경로는 제안이며 기능 요구사항(F-ID) 대응을 기준으로 잡았다.

| 컨트롤러 | HTTP | 경로 | 서비스 호출 | 기능 |
| --- | --- | --- | --- | --- |
| `UserController` | POST | /api/users/guest | `UserService.createGuest` | F12 |
|  | GET·PUT | /api/users/{userId}/profile | `UserProfileService.get`, `upsert` | F02 |
|  | GET | /api/users/{userId}/prefill | `SessionConditionService.prefill` | F02 |
| `SessionController` | POST | /api/sessions/extract | `SessionConditionService.extractAndSave` | F01 |
|  | POST | /api/sessions | `SessionConditionService.saveForm` | F01 |
|  | GET | /api/sessions/{sessionId} | `SessionConditionService.get` | F01 |
| `ThemeController` | GET | /api/themes, /api/themes/{themeId} | `ThemeCardService.findAll`, `get` | F03 |
| `JourneyController` | POST | /api/journeys | `JourneyOrchestrator.create` | F04 |
|  | GET | /api/journeys/{journeyId} | `JourneyService.get` | F04, F08, F11 |
|  | GET | /api/journeys?userId&status | `JourneyService.listByUser` | F12 |
|  | PATCH | /api/journeys/{journeyId}/status | `JourneyService.changeStatus` | F12 |
|  | PUT | /api/journeys/{id}/memo | `JourneyService.updateMemo` | F13, F14 |
| `JourneyEditController` | POST | /api/journeys/{id}/edit/preview | `JourneyEditService.previewEdit` | F09 |
|  | POST | /api/journeys/{id}/edit/apply | `JourneyEditService.applyEdit` | F09 |
|  | GET | /api/journeys/{id}/items/{itemId}/candidates | `PlaceService.findReplacementCandidates` | F09 |
|  | PATCH | /api/journeys/{id}/items/{itemId}/complete | `JourneyEditService.complete` | F10 |
|  | POST | /api/journeys/{id}/replan, .../replan/confirm | `JourneyEditService.proposeReplan`, `confirmReplan` | F10 |
| `PlaceController` | GET | /api/places/local?journeyId&category | `PlaceService.findLocalPois` | F06 |
|  | GET | /api/places/{placeType}/{placeRefId} | `PlaceService.getDetail` | F06, F08 |
| `PhotoController` | POST | /api/journeys/{id}/photos (multipart/form-data) | `PhotoService.upload` | F13 |
|  | POST | /api/journeys/{id}/photos/auto-match | `PhotoService.autoMatch` | F13 |
|  | PUT·PATCH | /api/photos/{photoId}/match, .../memo | `PhotoService.manualMatch`, `updateMemo` | F13 |
| `StoryController` | POST·GET | /api/journeys/{id}/story | `TravelStoryService.generate`, `get` | F14 |
|  | PUT | /api/journeys/{id}/story, .../story/rating | `TravelStoryService.updateContent`, `rate` | F14, F15 |
| `EventController` | POST | /api/events | `EventLogService.record` | F15 |
| `AdminPlaceController` (선택) | POST | /api/admin/places/import | `PlaceImportService.importAll` | - |

### 9.2 도메인 서비스

| 서비스 | 주요 메서드 | 설명 |
| --- | --- | --- |
| `UserService` | `createGuest()`, `existsById(userId)` | 게스트 AppUser 생성 |
| `UserProfileService` | `get(userId)`, `upsert(userId, UserProfileRequestDto)` | 프로필 조회·저장 |
| `SessionConditionService` | `extractAndSave(ConditionExtractRequestDto)`, `saveForm(SessionConditionRequestDto)`, `get(sessionId)`, `prefill(userId)` | 폼 값(D-3)을 먼저 저장하고 D-4 보완 입력(칩은 코드 매핑, 자유 텍스트가 있을 때만 Step A)은 ConditionMergePolicy 로 빈 항목만 병합, 프로필 프리필 |
| `ThemeCardService` | `findAll(region)`, `get(themeId)`, `findFallback(region)` | F03 진입 분기와 Step B 의 4 차 폴백에서 공용 |
| `JourneyService` | `get(journeyId)`, `listByUser(userId, status)`, `changeStatus(journeyId, status)`, `save(Journey)`, `updateMemo(journeyId, memo)`, `updateReasons(journeyId, reasons)` | 조회와 저장(저장은 짧은 트랜잭션). 메모·추천 이유의 후속 저장도 짧은 트랜잭션 |
| `JourneyEditService` | `previewEdit`, `applyEdit(addLocalItem·replaceItem·reorder·removeItem 연산)`, `complete`, `proposeReplan`, `confirmReplan` | F09·F10. 변경과 `JourneyEditLog` 기록을 한 트랜잭션에서 처리. previewEdit 은 저장·LLM 호출 없이 변경 결과와 예상 귀가 시각만 계산 |
| `PlaceService` | `findLocalPois(journeyId, category)`, `findReplacementCandidates(journeyId, itemId)`, `getDetail(placeType, placeRefId)` | F06 조회, 교체 후보 검색, 장소 상세 조회(B-3·B-5) |
| `PhotoService` | `upload(journeyId, MultipartFile, memo, takenAtOverride)`, `autoMatch(journeyId)`, `manualMatch`, `updateMemo` | F13 |
| `TravelStoryService` | `generate(journeyId)`, `get`, `updateContent`, `rate` | F14, F15 |
| `EventLogService` | `record(EventLogRequestDto)`, `recordLlmCall(step`, `latencyMs`, `model)` | F15 와 LLM 호출 지표(SDP 8.1) |

## 10. 파이프라인, 외부 연동, 데이터 적재

### 10.1 파이프라인 구조

Journey 생성(Step B~E)은 `JourneyOrchestrator` 가 순서대로 호출한다. Step A(조건 추출)와 Step F(여행기)는 각각 세션 저장, 여행기 생성 API 에서 별도로 호출된다. LLM 호출 3 곳(A, E, F)은 모두 `LlmClient` 를 거친다. 추천 이유(Step E)는 Journey 저장 후 후속으로 실행할 수 있다(11.1).

![그림 2. 파이프라인 클래스 구조 (점선은 보조 협력 관계)](images/csd-fig2.png)

*그림 2. 파이프라인 클래스 구조 (점선은 보조 협력 관계)*

※ 그림 2 는 v1 기준이다. v1.1 에서 추가된 ConditionMergePolicy, ReplanIntentResolver, PhotoStorage 와 Step E 후속(비동기) 실행은 8.7, 10.2, 10.3 표에 기술한다.

### 10.2 단계별 클래스

| 단계 | 클래스 | 역할 |
| --- | --- | --- |
| 오케스트레이션 | `JourneyOrchestrator` | `create(sessionId)`: Step B → C → D → 조립 → 저장(reasonStatus = PENDING) 후 반환하고, Step E 는 후속으로 실행해 JourneyService.updateReasons 로 채운다(동기를 유지하면 같은 흐름에서 E 까지 실행하고 DONE 으로 저장). `replan(journeyId, ReplanRequestDto)`: 완료 구간을 `lockedItems` 로 고정하고 같은 흐름 재실행. ReplanIntentResolver 가 reasonCodes 를 PlanInputDto 조정값으로 변환한다. 자체 트랜잭션 없음 |
|  | `JourneyAssembler` | `TimelineDto` 와 `ReasonResultDto` 목록을 `Journey` 와 `JourneyItem` 으로 조립 |
| Step A | `ConditionExtractionService` | `extract(userText, profile)`: 프로필을 프롬프트에 주입하고 응답 JSON 을 `ExtractedConditionDto` 로 변환. 허용값 밖의 값은 null 처리. 세션에 이미 입력된 값(폼)을 프롬프트로 전달해 다시 추출하지 않게 한다. 자유 텍스트가 있을 때만 호출하며, 재계획 사유도 같은 호출 지점에서 ReplanReason 허용값으로만 해석한다(step='A-replan') |
| Step B | `CandidateSearchService` | `search(SessionCondition)`: 코스 검색 → 선택 코스 좌표로 POI 검색(B-1) → 0 건이면 `RelaxationStage` 순서로 조건 완화(B-2) → 4 차는 `ThemeCardService` 폴백. region 이 null 이면 처음부터 테마 조회. 과거 event_log 에서 낮은 평점(rating)을 받은 place_ref_id·category 는 후보에서 제외하거나 순위를 낮춘다(F15→F02 반영, 13 장 #14) |
|  | `CompanionMatcher` | `matches(companion, suitableFor)`: 동반유형 매칭. 어휘 처리 로직을 이 클래스에만 둔다 |
|  | `PlaceCandidateMapper` | 엔티티 → `PlaceCandidateDto` 변환. `StayTimePolicy` 로 기본 체류시간 채움 |
| Step C | `TravelTimeService` | `buildMatrix(origin, candidates, transport)`: 후보가 많으면 Haversine 으로 먼 후보를 걸러낸 뒤 `RouteClient` 호출. 실패·미사용 시 `estimated = true` 근사치. 출발지→첫 장소와 마지막 장소→귀가지(returnPoint) 구간도 계산한다. 귀가 구간은 최종 순서 확정 후 마지막 장소 1 곳만 호출한다 |
| Step D | `JourneyEngine` | `plan(PlanInputDto)` → `TimelineDto`. 최초 생성과 재계획이 같은 함수를 쓴다. 출력에 출발·귀가 구간과 예상 귀가 시각을 포함한다 |
|  | `JourneySequencer` | 카테고리 순서(탐방 → 식음 → 관광 → 숙박)로 큰 틀을 잡고 같은 카테고리 안에서는 최근접 순으로 정렬 |
|  | `ConstraintValidator` | 가용 종료시간(귀가 이동시간을 포함한 귀가 도착 기준), 체력 상한(PlanInputDto.staminaLevel 기준 연속 이동·도보 상한), 식사시간대 식당 포함, `GroupMeta` 제약 검증. 실패 시 교체 또는 체류시간 축소를 요청 |
|  | `TimeslotAssigner` | 이동시간과 체류시간으로 도착·출발 시각 배정 |
|  | `StayTimePolicy` | 카테고리별 기본 체류시간과 최소 체류시간 반환. 코스는 `durationMin` 사용. 값은 `StayTimeProperties` 에서 읽음 |
| Step E | `ReasonGenerationService` | `generate(TimelineDto, candidates)`: `ReasonPromptItemDto` 목록을 만들어 LLM 호출, `ReasonResultDto` 반환. 실패해도 Journey 는 저장하고 `recommendReason` 만 NULL. 후속 실행 시 결과를 JourneyService.updateReasons 로 채우고 reasonStatus 를 DONE·FAILED 로 갱신한다. FAILED 이면 화면은 DB 필드 기반 기본 문구를 표시 |
| Step F | `StoryGenerationService` | `generate(journeyId)`: `VisitLogAssembler` 가 만든 방문기록으로 LLM 호출 |
|  | `VisitLogAssembler` | `UNMATCHED` 사진을 제외하고 `journey_item` 별로 사진 수·메모를 그룹화해 `VisitLogItemDto 를 만들고 journey.memo 와 함께 VisitLogDto 로 반환` |

### 10.3 외부 연동 포트와 보조 클래스

| 포트·클래스 | 구현체 | 설명 |
| --- | --- | --- |
| `LlmClient` | `SpringAiLlmClient`(Spring AI 채택 시), `EventLoggingLlmClient`(데코레이터) | `complete(systemPrompt, userPrompt)`. `EventLoggingLlmClient` 가 호출마다 `llm_call` 이벤트(단계, 응답시간, 모델명)를 기록 |
| `RouteClient` | `KakaoRouteClient` 또는 `NaverRouteClient`(6~7 주차 확정) | `route(RouteRequestDto)` → `RouteResultDto`. 결과의 DB 저장 가능 여부는 약관 확인 필요 |
| `GeocodeClient` | 지도 API 확정 후 구현체 결정 | `geocode(address)` → `GeocodeResultDto`. 출발지 좌표가 없을 때와 적재 시 좌표가 없는 데이터에만 호출 |
| `WeatherClient` | `KmaWeatherClient`(기상청 단기예보) | `forecast(lat, lng)` → `WeatherForecastDto`. 재계획 트리거용 |
| `PlaceResolver` | `ParkCoursePlaceResolver`, `LocalPoiPlaceResolver`, `PlaceResolverRegistry` | `resolve(placeRefId)` → `PlaceCandidateDto`. 다형 참조의 존재 검증과 스냅샷 값 제공. 없으면 `PlaceNotFoundException`. `PlaceResolverRegistry` 가 `PlaceType` 으로 구현체 선택 |
| `ExifReader`, `PhotoMatcher` | - | `PhotoMatcher.match(photo, items)`: 촬영시간 시간창과 GPS 거리 임계값으로 장소 매칭. 코스는 좌표가 입구 한 점이라 임계값을 넓게 잡는다(`PhotoMatchProperties`). ExifReader 는 업로드된 원본 파일에서 촬영시간·GPS 를 읽는다(리사이즈 전 원본 기준) |
| `PhotoStorage` | LocalPhotoStorage(파일럿, 서버 디스크·볼륨), 오브젝트 스토리지 구현체(선택) | `store(MultipartFile) → 저장 키·URL. 저장·서빙 사본에서는 GPS EXIF 를 제거하고 파일명은 UUID 로 한다. 미결정 3 번` |

### 10.4 장소 데이터 적재

좌표는 적재 시점에 확보하고, Journey 생성 중에는 DB 에 있는 값을 복사만 한다. 좌표가 없는 데이터만 `GeocodeClient` 를 호출한다. 지도 API 검색·지오코딩 결과의 DB 저장은 약관 확인이 필요하다(카카오는 포럼의 카카오 측

답변에서 길찾기·로컬 검색 결과의 DB 저장을 불허한다고 안내함, 네이버는 미확인).

![그림 3. 장소 데이터 적재 클래스 구조](images/csd-fig3.png)

*그림 3. 장소 데이터 적재 클래스 구조*

| 클래스 | 설명 |
| --- | --- |
| `PlaceSourceClient` | 인터페이스. `fetch()` → `List<RawPlaceDto>`. 구현체: `KnpsFilePlaceSourceClient`(공단 파일), `PublicDataPlaceSourceClient`(공공데이터), `TeamSheetPlaceSourceClient`(팀 조사 CSV) |
| `PlaceNormalizer` | `RawPlaceDto` → `NormalizedCourseDto` / `NormalizedPoiDto`. 카테고리·좌표 필드 매핑, 문자열 → enum 변환 |
| `CoordinateValidator` | 한국 범위, 정읍·무주 범위, 위경도 뒤바뀜을 검사한다. 임계값은 설정값이며 데이터셋 확정 후 정한다. 카카오 `x`(경도)/`y`(위도) 같은 필드 순서 실수를 막는 용도 |
| `PlaceUpsertService` | `(provider, external_id)` 기준 upsert. `external_id` 가 없으면 신규로 처리 |
| `PlaceImportService` | `importAll()`: 위 클래스를 순서대로 호출하고 `ImportReportDto` 반환. 좌표가 없는 건만 `GeocodeClient` 호출 |
| `PlaceImportRunner` | 1 차 수동 import 진입점(`CommandLineRunner` 또는 관리자 API) |
| `PlaceSyncScheduler` | 선택. `@Scheduled` 주기 갱신. 지도 API 결과 저장 약관 확인 후에만 사용 |

### 10.5 설정 클래스

| 클래스 | 설명 |
| --- | --- |
| `LlmProperties` | 모델명, 엔드포인트, 타임아웃 |
| `MapApiProperties` | 지도 API 키, 호출 제한, Haversine 사전 필터 기준거리 |
| `StayTimeProperties` | 카테고리별 기본·최소 체류시간(분). 예시: 식음 60, 관광 60, 체험 90, 상권 40 (예시값이며 팀이 결정) |
| `PhotoMatchProperties` | 시간창(분), 거리 임계값(m). 코스용과 POI 용을 구분 |
| `PhotoProperties` | 최대 용량, 허용 확장자, 저장 경로, 기준 URL |
| `AsyncConfig` | @EnableAsync. Step E 후속 실행용 스레드풀(크기는 로컬 LLM 동시 처리 한도에 맞춘다) |
| `JpaAuditingConfig` | `@EnableJpaAuditing` |
| `JacksonConfig` | `JsonNode`, `OffsetDateTime` 직렬화 설정 |

## 11. 트랜잭션·예외 처리 방침

### 11.1 트랜잭션

- 서비스 클래스에 `@Transactional(readOnly = true)`를 기본으로 두고 쓰기 메서드에만 `@Transactional` 을 붙인다.

- `JourneyOrchestrator.create` 에는 트랜잭션을 걸지 않는다. Step A~E 의 LLM·지도 호출은 트랜잭션 밖에서 하고, 조립한 `Journey` 를 `JourneyService.save` 의 짧은 트랜잭션에서 저장한다(외부 호출 중 DB 커넥션을 점유하지 않기 위함).

- Step E(LLM)가 실패해도 Journey 생성은 성공으로 처리한다. `recommendReason` 을 NULL 로 저장하고 실패는 `EventLog` 에 남긴다. reasonStatus 는 FAILED 로 표시한다.

- 일정 수정·재계획에서 `Journey` 변경과 `JourneyEditLog` 기록은 같은 트랜잭션에서 처리한다.

- `replaceItemsFrom` 으로 뒤 구간을 교체할 때 `(journey_id, seq_no)` UNIQUE 가 DEFERRABLE 이므로 커밋 시점에 중복을 검사한다.

- Step A 응답이 허용값 밖이면 해당 필드만 null 로 두고, 세션 조건 저장은 계속 진행한다.

- Step E 는 후속 실행할 수 있다. create 는 Journey 저장 후 reasonStatus = PENDING 으로 반환하고, 후속 작업이 JourneyService.updateReasons 의 짧은 트랜잭션으로 추천 이유와 상태를 갱신한다. 폴링은 GET /api/journeys/{id}로 한다.

- 편집 미리보기(previewEdit)는 readOnly 트랜잭션으로 Step B~D 만 실행하며 저장과 LLM 호출을 하지 않는다. applyEdit 는 변경과 JourneyEditLog 기록을 한 트랜잭션에서 처리하고 변경된 항목의 Step E 를 후속 실행한다.

- D-4 병합: 폼 값이 이미 있는 항목은 Step A 결과로 덮어쓰지 않는다(ConditionMergePolicy). 폼 값과 다른 값은 EventLog(condition_conflict)에 남긴다.

### 11.2 예외와 오류 코드

모든 업무 예외는 `BusinessException` 을 상속하고 `ErrorCode` 를 가진다. `GlobalExceptionHandler` 가 `ErrorResponseDto` 로 변환한다.

| ErrorCode | HTTP | 설명 |
| --- | --- | --- |
| `USER_NOT_FOUND`, `SESSION_NOT_FOUND`, `JOURNEY_NOT_FOUND`, `JOURNEY_ITEM_NOT_FOUND` | 404 | 대상 엔티티 없음 |
| `PLACE_NOT_FOUND` | 404 | 다형 참조(`placeType`, `placeRefId`) 대상이 없음 |
| `INVALID_STATUS_TRANSITION` | 409 | Journey 상태를 허용되지 않은 순서로 변경 |
| `DUPLICATE_STORY` | 409 | 이미 여행기가 있는 Journey 에 재생성 요청 |
| `INVALID_REQUEST` | 400 | 요청 DTO 검증 실패 |
| `LLM_CALL_FAILED`, `ROUTE_CALL_FAILED` | 502 | 외부 호출 실패(Step E 실패는 예외로 전파하지 않고 NULL 저장) |

## 12. 기능 요구사항(F-ID)과 클래스 매핑

| F-ID | 기능 | 관련 클래스 |
| --- | --- | --- |
| F01 | 여행 요구 파악 | `SessionController`, `SessionConditionService`, `ConditionExtractionService`, `SessionCondition`, `GroupMeta`, `ExtractedConditionDto`, `ConditionMergePolicy` |
| F02 | 개인화 프로필 | `UserController`, `UserProfileService`, `UserProfile`, `SessionPrefillResponseDto`, `UserProfile.interests` |
| F03 | 여행 발견 | `ThemeController`, `ThemeCardService`, `ThemeCard`, `ThemeCardCourse`, `CandidateSearchService`(4 차 폴백) |
| F04 | Journey 자동 생성 | `JourneyController`, `JourneyOrchestrator`, `CandidateSearchService`, `TravelTimeService`, `JourneyEngine`, `ReasonGenerationService`, `JourneyAssembler`, `Journey`, `JourneyItem` |
| F05 | 공식 탐방정보 우선 | `NationalParkCourseQueryRepository`(정렬), `DataSource.priority()` |
| F06 | 지역 콘텐츠 연계 | `PlaceController`, `PlaceService`, `LocalPoiQueryRepository`, `BoundingBox`, `PlaceDetailResponseDto` |
| F07 | 이동방식별 일정 | `JourneyEngine`, `ConstraintValidator`, `GroupMeta` |
| F08 | 지도 기반 동선 | `TravelTimeService`, `RouteClient`, `JourneyItem`(`travelTimeToNextMin`, `point`), `JourneyResponseDto.mapRoute`, `RouteSegmentDto`, `JourneyItem.travelEstimated`, `Journey(출발·귀가 필드)`, `JourneyTimingDto` |
| F09 | Journey 협의·수정 | `JourneyEditController`, `JourneyEditService`, `PlaceService`(대체 후보), `JourneyEditLog`, `JourneyEditRequestDto`, `JourneyEditPreviewResponseDto` |
| F10 | 여행 중 재계획 | `JourneyOrchestrator.replan`, `JourneyEngine`(`lockedItems`), `JourneyEditService`, `WeatherClient`, `ReplanIntentResolver`, `ReplanReason` |
| F11 | 추천 근거 설명 | `ReasonGenerationService`, `JourneyItem`(`recommendReason`, `sourceInfo`), `JourneyItemResponseDto`, `Journey.reasonStatus` |
| F12 | 저장·불러오기 | `UserController`(게스트), `JourneyService`, `AppUser` |
| F13 | 사진 기반 여행기록 | `PhotoController`, `PhotoService`, `ExifReader`, `PhotoMatcher`, `Photo`, `PhotoStorage` |
| F14 | AI 여행기 생성 | `StoryController`, `TravelStoryService`, `StoryGenerationService`, `VisitLogAssembler`, `TravelStory`, `VisitLogDto`, `Journey.memo` |
| F15 | 평가·행동 수집 | `EventController`, `EventLogService`, `EventLoggingLlmClient`, `EventLog`, `TravelStory.rate`, `CandidateSearchService(낮은 평점 제외)` |

## 13. 미결정 사항

아래 항목은 클래스 구조에 영향을 주지만 아직 확정되지 않았다. 현재 가정으로 설계했으며, 결정되면 해당 클래스만 수정한다.

| # | 항목 | 영향 클래스 | 현재 가정 |
| --- | --- | --- | --- |
| 1 | `journey_item.source` 의 NULL 허용 | `SourceInfo`, `JourneyItemResponseDto.source` | 현재 NULL 허용(원천에서 복사). NOT NULL 로 정하면 DDL, 명세서, 설명문서, `SourceInfo` 를 함께 수정 |
| 2 | 재계획 제안의 보관 방식 | `ReplanConfirmRequestDto`, `JourneyEditService` | 서버에 보관하지 않고 확정 요청 때 같은 입력으로 재계산하는 것으로 가정 편집 미리보기(M-2·B-3)도 같은 가정(같은 입력이면 같은 결과)을 쓴다. |
| 3 | 사진 파일 저장과 `file_url` 발급 | `PhotoUploadRequestDto`, `PhotoService`, `PhotoStorage` | 클라이언트가 multipart 로 파일을 올리면 서버가 EXIF 를 읽고 PhotoStorage(파일럿: 서버 디스크)에 저장해 URL 을 발급하는 것으로 가정. 저장소는 최종 결정 전 |
| 4 | 지도 API 선택, 이동시간·경로 저장 약관 | `RouteClient` 구현체, `TravelTimeService`, `RouteResultDto` | 포트만 정의. 저장 불가로 정해지면 `estimated` 근사치를 저장하는 방식 검토. 경로 좌표(폴리라인)는 저장하지 않고 좌표 직선 동선 + 구간별 estimated(점선)로 표현하는 것으로 가정(A 안). 실제 경로 표시(조회 시 API 호출·저장)는 약관 확인 후 결정 |
| 5 | `companion`, `suitable_for` 어휘 처리 | `CompanionMatcher` | 자유 텍스트 유지. 매칭 로직은 이 클래스에만 두어 나중에 교체 가능. Figma 보행량 4 단계와 WalkLevel 3 값의 매핑도 함께 확정 |
| 6 | 유효성 조건(위경도, URL, 시간 순서, 인원 등) | 요청 DTO 검증, `CoordinateValidator` | 실제 사용할 API·데이터셋 확정 후 결정 |
| 7 | 날씨 API 연동 범위 | `WeatherClient`, `WeatherForecastDto` | 기상청 단기예보 확정. 재계획 트리거로 쓸지는 미정 |
| 8 | Java 버전, Lombok 사용 | 전체 | Java 17 이상(record 사용), Lombok 사용으로 가정. 팀 확인 필요 |
| 9 | 엔티티 `Entity` 접미사 | 전체 엔티티 | 붙이지 않음. 팀이 원하면 일괄 변경 |
| 10 | 재계획 자유 텍스트 처리, '개인 이동으로 전환'의 이동수단 | ReplanIntentResolver, ConditionExtractionService | 개인 이동은 자차로 가정. 자유 텍스트는 Step A 호출 지점을 재사용해 ReplanReason 허용값으로만 해석(step='A-replan'). 채택하지 않으면 자유 텍스트는 저장·표시만 한다 |
| 11 | Step E 비동기 채택 | JourneyOrchestrator, JourneyService, JourneyResponseDto.reasonStatus | 3 주차 실측 후 결정. 응답 계약(reasonStatus)은 미리 포함하고 기본은 후속 실행으로 가정 |
| 12 | 통제·이용불가 재계획 진입 UI | ReplanReason.UNAVAILABLE, ReplanRequestDto.targetItemId | 파일럿 필수 3 종(지연·피로·날씨) 이후 후순위 |
| 13 | 과거 낮은 평점 장소를 후보에서 "제외"할지 "순위만 하향"할지, 몇 점 이하를 기준으로 볼지 | CandidateSearchService | 요구사항 설계 충족도 분석에서 지적된 F15→F02 피드백 루프의 구체 기준. AI 트랙 확인 필요 |
| 14 | staminaLevel 이 없는 게스트의 기본값 — companion 유형 추정 vs 고정 기본값('보통') | PlanInputDto.staminaLevel | 온보딩에 체력 입력 스텝이 없어(R-4 방문에만 의존) 게스트는 대부분 NULL 로 시작하는 상태를 고려해 결정 필요 |
