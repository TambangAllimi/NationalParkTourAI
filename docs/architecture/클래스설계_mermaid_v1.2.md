# 클래스 설계 Mermaid 코드

AI 기반 국립공원 초개인화 여행 매니저 · DB 설계 v5 기준 · 클래스 설계서 v1.2와 동일한 내용

v1(DB v3) 대비 변경: 예산·숙박(budget·accommodationNeeded·accommodationType)은 입력 화면 제외를 검토했다가 요구사항 정리서에 따라 유지, D-4 보완 입력(travelStyle·restLevel·refineText), 출발·귀가 구간과 메모·추천 이유 상태(Journey), 근사치 구간 표시(travelEstimated), 재계획 사유 코드(reason_codes), 표시용 이미지·소개·이용시간 컬럼, 관심사(interests), Journey Engine 입력에 체력(staminaLevel) 반영, 낮은 평점 장소 제외 로직을 반영했다.

- 각 코드 블록은 독립된 `classDiagram`이다. GitHub, GitLab, Notion, Obsidian, VS Code(Mermaid 확장), https://mermaid.live 에 그대로 붙여 넣으면 렌더링된다.
- 필드는 `타입 이름`, 메서드는 `이름(인자) 반환타입` 순서로 표기했다. 제네릭은 Mermaid 규칙에 따라 `List~T~`로 썼다.
- 엔티티의 `createdAt`, `updatedAt`은 `BaseCreatedEntity`, `BaseTimeEntity`에서 상속하므로 1번 다이어그램에서 생략했다.

## 1. 엔티티 관계

14개 엔티티와 연관관계(실선), 소유 관계(마름모), 다형 참조(점선)

```mermaid
classDiagram
direction TB
note "createdAt, updatedAt은 BaseCreatedEntity / BaseTimeEntity에서 상속. GeoPoint, SourceInfo, ExternalRef, PlaceRef는 임베더블(02b 참고). 연관관계 필드는 화살표로 표현. Journey.origin은 GeoPoint를 재사용한 출발지 좌표 스냅샷"

class AppUser {
  <<Entity>>
  String userId
  boolean guest
  createGuest(uuid) AppUser
  createMember(accountId) AppUser
}
class UserProfile {
  <<Entity>>
  String userId
  StaminaLevel staminaLevel
  String travelStyle
  String foodPref
  TransportType mobilityPref
  String interests
  update(staminaLevel, travelStyle, foodPref, mobilityPref, interests) void
}
class SessionCondition {
  <<Entity>>
  String sessionId
  ParkName region
  String purpose
  String companion
  String foodPref
  LocalDate date
  DurationType durationType
  String departurePoint
  GeoPoint departure
  LocalTime availableTimeStart
  LocalTime availableTimeEnd
  TransportType transport
  WalkLevel maxWalkLevel
  String travelStyle
  RestLevel restLevel
  String refineText
  Integer budget
  boolean accommodationNeeded
  String accommodationType
  applyExtracted(ExtractedConditionDto) void
  applyForm(SessionConditionRequestDto) void
  applyQuickAnswers(List~String~) void
  attachGroupMeta(GroupMeta) void
  assignUser(AppUser) void
}
class GroupMeta {
  <<Entity>>
  String sessionId
  String gatherPoint
  Boolean parkingAvailable
  Integer expectedHeadcount
  boolean needsGroupMeal
  boolean needsReservation
  update() void
}
class NationalParkCourse {
  <<Entity>>
  Long courseId
  ParkName parkName
  RegionName region
  String courseName
  Difficulty difficulty
  Float distanceKm
  Integer durationMin
  SlopeType slopeType
  GeoPoint point
  String facilities
  String restrictions
  String imageUrl
  String description
  String operatingHours
  ExternalRef externalRef
  SourceInfo sourceInfo
  OffsetDateTime updatedAt
  updateFrom(NormalizedCourseDto) void
}
class LocalPoi {
  <<Entity>>
  Long poiId
  RegionName region
  PoiCategory category
  String name
  String address
  String tags
  GeoPoint point
  String businessHours
  Short priceLevel
  String suitableFor
  String imageUrl
  String description
  ExternalRef externalRef
  SourceInfo sourceInfo
  OffsetDateTime updatedAt
  updateFrom(NormalizedPoiDto) void
}
class ThemeCard {
  <<Entity>>
  Long themeId
  String themeName
  ParkName region
  String introStory
  String miniTimeline
  String imageUrl
  int sortOrder
}
class ThemeCardCourse {
  <<Entity>>
  ThemeCardCourseId id
}
class Journey {
  <<Entity>>
  UUID journeyId
  ParkName region
  String title
  JourneyStatus status
  DurationType durationType
  TransportType transport
  LocalDate startDate
  String originName
  GeoPoint origin
  OffsetDateTime departureTime
  Integer originTravelMin
  boolean originTravelEstimated
  Integer returnTravelMin
  boolean returnTravelEstimated
  String memo
  ReasonStatus reasonStatus
  addItem(JourneyItem) void
  replaceItemsFrom(seqNo, newItems) void
  changeStatus(JourneyStatus) void
  rename(title) void
  completedItems() List
  remainingItems() List
  removeItem(itemId) void
  updateTiming(TimelineDto) void
  updateMemo(String) void
  markReasonStatus(ReasonStatus) void
}
class JourneyItem {
  <<Entity>>
  Long itemId
  int seqNo
  PlaceRef placeRef
  String placeName
  GeoPoint point
  PlaceCategory category
  OffsetDateTime arrivalTime
  OffsetDateTime departureTime
  Integer durationMin
  Integer travelTimeToNextMin
  boolean travelEstimated
  boolean completed
  String recommendReason
  SourceInfo sourceInfo
  AddedVia addedVia
  markCompleted() void
  changePlace(PlaceCandidateDto) void
  applySlot(TimelineSlotDto) void
  updateReason(String) void
}
class JourneyEditLog {
  <<Entity>>
  Long logId
  EditType editType
  String reasonText
  String reasonCodes
  JsonNode beforeSnapshot
  JsonNode afterSnapshot
}
class Photo {
  <<Entity>>
  Long photoId
  String fileUrl
  OffsetDateTime takenAt
  GeoPoint gps
  MatchStatus matchStatus
  String memo
  matchAuto(JourneyItem) void
  matchManual(JourneyItem) void
  unmatch() void
  updateMemo(String) void
}
class TravelStory {
  <<Entity>>
  Long storyId
  String content
  Short rating
  Boolean reuseIntent
  updateContent(String) void
  rate(rating, reuseIntent) void
}
class EventLog {
  <<Entity>>
  Long eventId
  String userId
  String sessionId
  UUID journeyId
  String eventType
  JsonNode payload
}

AppUser "1" --> "0..1" UserProfile : 프로필
AppUser "1" --> "*" SessionCondition : 세션
SessionCondition "1" --> "0..1" GroupMeta : 단체버스
ThemeCard "1" --> "*" SessionCondition : 테마로 시작
ThemeCard "1" --> "*" ThemeCardCourse
NationalParkCourse "1" --> "*" ThemeCardCourse
SessionCondition "1" --> "*" Journey
AppUser "1" --> "*" Journey
Journey "1" *-- "*" JourneyItem : items
Journey "1" *-- "*" JourneyEditLog
Journey "1" *-- "*" Photo
Journey "1" *-- "0..1" TravelStory
JourneyItem "1" --> "*" Photo : 매칭
NationalParkCourse ..> JourneyItem : 다형 참조
LocalPoi ..> JourneyItem : 다형 참조
EventLog ..> Journey : id만 보관
```

## 2. 공통 클래스

### 2.1 enum과 변환기

DB 저장 enum 18개와 `RelaxationStage`·`ReplanReason`·`EditOperationType`(비저장), `DbValueEnum`, 변환기

```mermaid
classDiagram
direction LR
note "모든 DB 저장 enum(18개)은 DbValueEnum을 구현하고 enum마다 XxxConverter가 있다. RelaxationStage·ReplanReason·EditOperationType은 DB에 저장하지 않음(ReplanReason은 콤마구분 문자열로 저장)"

class DbValueEnum {
  <<interface>>
  dbValue() String
}
class AttributeConverter {
  <<interface>>
  convertToDatabaseColumn(attribute) String
  convertToEntityAttribute(dbData) Enum
}
class AbstractDbValueConverter~E~ {
  <<abstract>>
  Class enumType
  convertToDatabaseColumn(attribute) String
  convertToEntityAttribute(dbData) E
}
class ParkNameConverter {
  <<Converter>>
}
class ParkName {
  <<enumeration>>
  NAEJANGSAN
  DEOGYUSAN
  region() RegionName
}
class RegionName {
  <<enumeration>>
  JEONGEUP
  MUJU
}
class StaminaLevel {
  <<enumeration>>
  LIGHT
  NORMAL
  ACTIVE
}
class RestLevel {
  <<enumeration>>
  BASIC
  OFTEN
}
class ReasonStatus {
  <<enumeration>>
  PENDING
  DONE
  FAILED
}
class TransportType {
  <<enumeration>>
  PRIVATE_CAR
  PUBLIC_TRANSPORT
  GROUP_BUS
}
class DurationType {
  <<enumeration>>
  DAY_TRIP
  ONE_NIGHT
}
class WalkLevel {
  <<enumeration>>
  EASY
  NORMAL
  HARD
  allowedDifficulties() List
}
class Difficulty {
  <<enumeration>>
  EASY
  NORMAL
  HARD
}
class SlopeType {
  <<enumeration>>
  FLAT
  GENTLE
  STEEP
}
class PoiCategory {
  <<enumeration>>
  FOOD
  SIGHTSEEING
  EXPERIENCE
  LODGING
  COMMERCIAL
}
class PlaceCategory {
  <<enumeration>>
  TRAIL
  FOOD
  SIGHTSEEING
  EXPERIENCE
  LODGING
  COMMERCIAL
  from(PoiCategory) PlaceCategory
}
class PlaceType {
  <<enumeration>>
  PARK_COURSE
  LOCAL_POI
}
class JourneyStatus {
  <<enumeration>>
  PLANNING
  IN_PROGRESS
  COMPLETED
  canChangeTo(next) boolean
}
class DataSource {
  <<enumeration>>
  PLAN_A_OFFICIAL
  PLAN_B_PUBLIC
  PLAN_B_TEAM
  priority() int
}
class AddedVia {
  <<enumeration>>
  INITIAL
  LOCAL_ADD
  EDIT
  REPLAN
}
class EditType {
  <<enumeration>>
  MANUAL_EDIT
  REPLAN
  LOCAL_ADD
}
class MatchStatus {
  <<enumeration>>
  AUTO
  MANUAL
  UNMATCHED
}
class RelaxationStage {
  <<enumeration>>
  ALL_CONDITIONS
  WITHOUT_WALK_LEVEL
  WITHOUT_COMPANION
  THEME_FALLBACK
}
class ReplanReason {
  <<enumeration>>
  REDUCE_WALK
  ADD_REST
  PREFER_TRANSIT
  KEEP_GROUP_BUS
  SWITCH_INDIVIDUAL
  DELAY
  WEATHER
  UNAVAILABLE
}
class EditOperationType {
  <<enumeration>>
  REMOVE
  REPLACE
  REORDER
  ADD
}

AttributeConverter <|.. AbstractDbValueConverter
AbstractDbValueConverter <|-- ParkNameConverter
AbstractDbValueConverter ..> DbValueEnum
ParkName ..> RegionName
PlaceCategory ..> PoiCategory
DbValueEnum <|.. ParkName
DbValueEnum <|.. DataSource
DbValueEnum <|.. RestLevel
DbValueEnum <|.. ReasonStatus
```

### 2.2 임베더블·부모 엔티티·예외

`GeoPoint`, `SourceInfo`, `ExternalRef`, `PlaceRef`, 부모 엔티티, 예외·응답

```mermaid
classDiagram
direction LR
note "임베더블, 부모 엔티티, 예외·응답 클래스"

class GeoPoint {
  <<Embeddable>>
  Double lat
  Double lng
}
class SourceInfo {
  <<Embeddable>>
  DataSource source
  String sourceUrl
}
class ExternalRef {
  <<Embeddable>>
  String provider
  String externalId
}
class PlaceRef {
  <<Embeddable>>
  PlaceType placeType
  Long placeRefId
}
class ThemeCardCourseId {
  <<Embeddable>>
  Long themeId
  Long courseId
}
class BaseCreatedEntity {
  <<MappedSuperclass>>
  OffsetDateTime createdAt
}
class BaseTimeEntity {
  <<MappedSuperclass>>
  OffsetDateTime updatedAt
}
class ErrorCode {
  <<enumeration>>
  USER_NOT_FOUND
  SESSION_NOT_FOUND
  JOURNEY_NOT_FOUND
  JOURNEY_ITEM_NOT_FOUND
  PLACE_NOT_FOUND
  INVALID_STATUS_TRANSITION
  DUPLICATE_STORY
  INVALID_REQUEST
  LLM_CALL_FAILED
  ROUTE_CALL_FAILED
}
class BusinessException {
  ErrorCode errorCode
}
class JourneyNotFoundException
class PlaceNotFoundException
class GlobalExceptionHandler {
  <<RestControllerAdvice>>
  handle(BusinessException) ErrorResponseDto
}
class ErrorResponseDto {
  <<record>>
  String code
  String message
}
class ApiResultDto~T~ {
  <<record>>
  boolean success
  T data
  ErrorResponseDto error
}
class DataSource {
  <<enumeration>>
  PLAN_A_OFFICIAL
  PLAN_B_PUBLIC
  PLAN_B_TEAM
  priority() int
}
class PlaceType {
  <<enumeration>>
  PARK_COURSE
  LOCAL_POI
}

SourceInfo --> DataSource
PlaceRef --> PlaceType
BaseCreatedEntity <|-- BaseTimeEntity
BusinessException --> ErrorCode
BusinessException <|-- JourneyNotFoundException
BusinessException <|-- PlaceNotFoundException
GlobalExceptionHandler ..> BusinessException
GlobalExceptionHandler ..> ErrorResponseDto
ApiResultDto --> ErrorResponseDto
```

## 3. 계층 구조 (Controller → Service → Repository)

컨트롤러 10개, 서비스, 저장소 16개의 호출 관계

```mermaid
classDiagram
direction LR
note "화살표는 호출 방향. Repository와 엔티티의 관계는 01_entity 참고"

class UserController { <<Controller>> }
class SessionController { <<Controller>> }
class ThemeController { <<Controller>> }
class JourneyController { <<Controller>> }
class JourneyEditController { <<Controller>> }
class PlaceController { <<Controller>> }
class PhotoController { <<Controller>> }
class StoryController { <<Controller>> }
class EventController { <<Controller>> }
class AdminPlaceController { <<Controller>> }

class UserService {
  <<Service>>
  createGuest() GuestSessionResponseDto
  existsById(userId) boolean
}
class UserProfileService {
  <<Service>>
  get(userId) UserProfileResponseDto
  upsert(userId, UserProfileRequestDto) UserProfileResponseDto
}
class SessionConditionService {
  <<Service>>
  extractAndSave(ConditionExtractRequestDto) SessionConditionResponseDto
  saveForm(SessionConditionRequestDto) SessionConditionResponseDto
  get(sessionId) SessionConditionResponseDto
  prefill(userId) SessionPrefillResponseDto
}
class ThemeCardService {
  <<Service>>
  findAll(region) List
  get(themeId) ThemeCardResponseDto
  findFallback(region) List
}
class JourneyService {
  <<Service>>
  get(journeyId) JourneyResponseDto
  listByUser(userId, status) List
  changeStatus(journeyId, status) void
  save(Journey) Journey
  updateMemo(journeyId, memo) void
  updateReasons(journeyId, reasons) void
}
class JourneyEditService {
  <<Service>>
  previewEdit(JourneyEditRequestDto) JourneyEditPreviewResponseDto
  applyEdit(JourneyEditRequestDto) JourneyResponseDto
  complete() void
  proposeReplan() ReplanProposalResponseDto
  confirmReplan() JourneyResponseDto
}
class PlaceService {
  <<Service>>
  findLocalPois(journeyId, category) List
  findReplacementCandidates(journeyId, itemId) List
  getDetail(placeType, placeRefId) PlaceDetailResponseDto
}
class PhotoService {
  <<Service>>
  upload() PhotoResponseDto
  autoMatch(journeyId) List
  manualMatch() PhotoResponseDto
  updateMemo() PhotoResponseDto
}
class TravelStoryService {
  <<Service>>
  generate(journeyId) TravelStoryResponseDto
  get(journeyId) TravelStoryResponseDto
  updateContent() TravelStoryResponseDto
  rate() TravelStoryResponseDto
}
class EventLogService {
  <<Service>>
  record(EventLogRequestDto) void
  recordLlmCall(step, latencyMs, model) void
}
class JourneyOrchestrator {
  <<Component>>
  create(sessionId) JourneyResponseDto
  replan(journeyId, ReplanRequestDto) ReplanProposalResponseDto
}
class ConditionExtractionService { <<Service>> }
class StoryGenerationService { <<Service>> }
class PlaceImportService { <<Service>> }
class PlaceResolverRegistry { <<Component>> }
class PhotoMatcher { <<Component>> }
class ExifReader { <<Component>> }
class PhotoStorage {
  <<interface>>
  store(MultipartFile) String
}
class ConditionMergePolicy {
  merge(session, extracted) MergeResult
}
class ReplanIntentResolver {
  resolve(reasonCodes, PlanInputDto) PlanInputDto
}

class AppUserRepository { <<Repository>> }
class UserProfileRepository { <<Repository>> }
class SessionConditionRepository { <<Repository>> }
class GroupMetaRepository { <<Repository>> }
class NationalParkCourseRepository { <<Repository>> }
class NationalParkCourseQueryRepository {
  <<Repository>>
  searchCandidates(criteria, limit) List
}
class LocalPoiRepository { <<Repository>> }
class LocalPoiQueryRepository {
  <<Repository>>
  findInBoundingBox(region, box, categories) List
}
class ThemeCardRepository { <<Repository>> }
class ThemeCardCourseRepository { <<Repository>> }
class JourneyRepository {
  <<Repository>>
  findByUser_UserIdAndStatusOrderByUpdatedAtDesc() List
  findWithItemsByJourneyId() Optional
}
class JourneyItemRepository { <<Repository>> }
class JourneyEditLogRepository { <<Repository>> }
class PhotoRepository {
  <<Repository>>
  findByJourney_JourneyIdAndMatchStatusNot() List
}
class TravelStoryRepository { <<Repository>> }
class EventLogRepository { <<Repository>> }

UserController ..> UserService
UserController ..> UserProfileService
UserController ..> SessionConditionService
SessionController ..> SessionConditionService
ThemeController ..> ThemeCardService
JourneyController ..> JourneyOrchestrator
JourneyController ..> JourneyService
JourneyEditController ..> JourneyEditService
JourneyEditController ..> PlaceService
PlaceController ..> PlaceService
PhotoController ..> PhotoService
StoryController ..> TravelStoryService
EventController ..> EventLogService
AdminPlaceController ..> PlaceImportService

UserService ..> AppUserRepository
UserProfileService ..> UserProfileRepository
SessionConditionService ..> SessionConditionRepository
SessionConditionService ..> GroupMetaRepository
SessionConditionService ..> UserProfileService
SessionConditionService ..> ConditionExtractionService
SessionConditionService ..> ConditionMergePolicy
ThemeCardService ..> ThemeCardRepository
ThemeCardService ..> ThemeCardCourseRepository
JourneyService ..> JourneyRepository
JourneyEditService ..> JourneyRepository
JourneyEditService ..> JourneyItemRepository
JourneyEditService ..> JourneyEditLogRepository
JourneyEditService ..> JourneyOrchestrator
JourneyEditService ..> PlaceResolverRegistry
JourneyEditService ..> ReplanIntentResolver
PlaceService ..> LocalPoiQueryRepository
PlaceService ..> NationalParkCourseQueryRepository
PlaceService ..> JourneyRepository
PlaceService ..> PlaceResolverRegistry
PhotoService ..> PhotoRepository
PhotoService ..> JourneyItemRepository
PhotoService ..> PhotoMatcher
PhotoService ..> ExifReader
PhotoService ..> PhotoStorage
TravelStoryService ..> TravelStoryRepository
TravelStoryService ..> StoryGenerationService
EventLogService ..> EventLogRepository
JourneyOrchestrator ..> JourneyService
```

## 4. API DTO

### 4.1 사용자·세션 조건 (F01, F02, F12)

```mermaid
classDiagram
direction TB
note "사용자·세션 조건 DTO (F01, F02, F12). API 입력·출력 record. 필드는 이름과 타입만 표기"

class GuestSessionResponseDto {
  <<record>>
  String userId
}
class UserProfileRequestDto {
  <<record>>
  StaminaLevel staminaLevel
  String travelStyle
  String foodPref
  TransportType mobilityPref
  String interests
}
class UserProfileResponseDto {
  <<record>>
  String userId
  StaminaLevel staminaLevel
  String travelStyle
  String foodPref
  TransportType mobilityPref
  String interests
  OffsetDateTime updatedAt
}
class ConditionExtractRequestDto {
  <<record>>
  String userId
  String sessionId
  Long themeId
  String userText
  List~String~ quickAnswers
}
class GroupMetaRequestDto {
  <<record>>
  String gatherPoint
  Boolean parkingAvailable
  Integer expectedHeadcount
  boolean needsGroupMeal
  boolean needsReservation
}
class GroupMetaResponseDto {
  <<record>>
  String gatherPoint
  Boolean parkingAvailable
  Integer expectedHeadcount
  boolean needsGroupMeal
  boolean needsReservation
}
class SessionConditionRequestDto {
  <<record>>
  String userId
  Long themeId
  ParkName region
  String purpose
  String companion
  String foodPref
  LocalDate date
  DurationType durationType
  String departurePoint
  Double departureLat
  Double departureLng
  LocalTime availableTimeStart
  LocalTime availableTimeEnd
  TransportType transport
  WalkLevel maxWalkLevel
  Integer budget
  boolean accommodationNeeded
  String accommodationType
  GroupMetaRequestDto groupMeta
}
class SessionConditionResponseDto {
  <<record>>
  String sessionId
  String userId
  Long themeId
  ParkName region
  String purpose
  String companion
  String foodPref
  LocalDate date
  DurationType durationType
  String departurePoint
  Double departureLat
  Double departureLng
  LocalTime availableTimeStart
  LocalTime availableTimeEnd
  TransportType transport
  WalkLevel maxWalkLevel
  String travelStyle
  RestLevel restLevel
  Integer budget
  boolean accommodationNeeded
  String accommodationType
  GroupMetaResponseDto groupMeta
}
class SessionPrefillResponseDto {
  <<record>>
  UserProfileResponseDto profile
  SessionConditionResponseDto lastSession
}

SessionConditionRequestDto *-- GroupMetaRequestDto
SessionConditionResponseDto *-- GroupMetaResponseDto
SessionPrefillResponseDto --> UserProfileResponseDto
SessionPrefillResponseDto --> SessionConditionResponseDto
```

### 4.2 테마·Journey (F03, F04, F08, F11)

```mermaid
classDiagram
direction TB
note "테마·Journey DTO (F03, F04, F08, F11). API 입력·출력 record. 필드는 이름과 타입만 표기"

class ThemeCardResponseDto {
  <<record>>
  Long themeId
  String themeName
  ParkName region
  String introStory
  String miniTimeline
  String imageUrl
  List~CourseSummaryResponseDto~ courses
}
class CourseSummaryResponseDto {
  <<record>>
  Long courseId
  ParkName parkName
  RegionName region
  String courseName
  Difficulty difficulty
  Float distanceKm
  Integer durationMin
  SlopeType slopeType
  Double lat
  Double lng
  DataSource source
  String sourceUrl
}
class JourneyCreateRequestDto {
  <<record>>
  String sessionId
}
class JourneyItemResponseDto {
  <<record>>
  Long itemId
  int seqNo
  PlaceType placeType
  Long placeRefId
  String placeName
  PlaceCategory category
  Double lat
  Double lng
  OffsetDateTime arrivalTime
  OffsetDateTime departureTime
  Integer durationMin
  Integer travelTimeToNextMin
  boolean travelEstimated
  boolean completed
  String recommendReason
  DataSource source
  String sourceUrl
  AddedVia addedVia
}
class JourneyEndpointDto {
  <<record>>
  String name
  GeoPointDto point
}
class JourneyTimingDto {
  <<record>>
  OffsetDateTime departureTime
  Integer originTravelMin
  boolean originTravelEstimated
  Integer returnTravelMin
  boolean returnTravelEstimated
  OffsetDateTime returnArrivalTime
}
class RouteSegmentDto {
  <<record>>
  int fromSeqNo
  int toSeqNo
  Integer durationMin
  boolean estimated
}
class JourneyResponseDto {
  <<record>>
  UUID journeyId
  String title
  ParkName region
  JourneyStatus status
  DurationType durationType
  TransportType transport
  LocalDate startDate
  List~JourneyItemResponseDto~ items
  JourneyEndpointDto origin
  JourneyTimingDto timing
  List~RouteSegmentDto~ segments
  boolean routeEstimated
  ReasonStatus reasonStatus
  String memo
  List~GeoPointDto~ mapRoute
  OffsetDateTime createdAt
  OffsetDateTime updatedAt
}
class JourneySummaryResponseDto {
  <<record>>
  UUID journeyId
  String title
  ParkName region
  JourneyStatus status
  LocalDate startDate
  int itemCount
}
class JourneyStatusUpdateRequestDto {
  <<record>>
  JourneyStatus status
}
class GeoPointDto {
  <<record>>
  double lat
  double lng
}

ThemeCardResponseDto *-- CourseSummaryResponseDto
JourneyResponseDto *-- JourneyItemResponseDto
JourneyResponseDto *-- JourneyEndpointDto
JourneyResponseDto *-- JourneyTimingDto
JourneyResponseDto *-- RouteSegmentDto
JourneyResponseDto --> GeoPointDto
JourneyCreateRequestDto ..> JourneyResponseDto : 생성
JourneyStatusUpdateRequestDto ..> JourneyResponseDto : 상태 변경
```

### 4.3 지역 콘텐츠·수정·재계획 (F06, F09, F10)

```mermaid
classDiagram
direction TB
note "지역 콘텐츠·수정·재계획 DTO (F06, F09, F10). API 입력·출력 record. 필드는 이름과 타입만 표기. v1.1에서 장소 단위 PUT(add/replace/reorder) 엔드포인트가 미리보기·적용 2단계(JourneyEditRequestDto)로 바뀌었다"

class LocalPoiSearchRequestDto {
  <<record>>
  UUID journeyId
  PoiCategory category
}
class LocalPoiResponseDto {
  <<record>>
  Long poiId
  String name
  PoiCategory category
  String address
  Double lat
  Double lng
  String businessHours
  String imageUrl
  Short priceLevel
  String suitableFor
  String tags
  DataSource source
  String sourceUrl
  Integer distanceFromAnchorM
}
class JourneyItemAddRequestDto {
  <<record>>
  PlaceType placeType
  Long placeRefId
  int afterSeqNo
}
class JourneyItemReplaceRequestDto {
  <<record>>
  PlaceType placeType
  Long placeRefId
}
class JourneyItemReorderRequestDto {
  <<record>>
  List~Long~ orderedItemIds
}
class ReplacementCandidateResponseDto {
  <<record>>
  PlaceType placeType
  Long placeRefId
  String placeName
  PlaceCategory category
  Double lat
  Double lng
  DataSource source
  String sourceUrl
}
class JourneyEditOperationDto {
  <<record>>
  EditOperationType type
  Long itemId
  JourneyItemAddRequestDto add
  JourneyItemReplaceRequestDto replace
  JourneyItemReorderRequestDto reorder
}
class JourneyEditRequestDto {
  <<record>>
  List~JourneyEditOperationDto~ operations
}
class JourneyEditPreviewResponseDto {
  <<record>>
  List~JourneyItemResponseDto~ items
  JourneyTimingDto before
  JourneyTimingDto after
  int deltaReturnMin
  boolean overAvailableTime
  List~ReplacementCandidateResponseDto~ alternatives
}
class PlaceDetailResponseDto {
  <<record>>
  PlaceType placeType
  Long placeRefId
  String name
  PlaceCategory category
  String description
  String imageUrl
  String businessHours
  String address
  String tags
  Double lat
  Double lng
  DataSource source
  String sourceUrl
}
class ReplanRequestDto {
  <<record>>
  List~ReplanReason~ reasonCodes
  Long targetItemId
  String reasonText
  OffsetDateTime currentTime
  Double currentLat
  Double currentLng
}
class ReplanProposalResponseDto {
  <<record>>
  List~JourneyItemResponseDto~ before
  List~JourneyItemResponseDto~ after
  JourneyTimingDto beforeTiming
  JourneyTimingDto afterTiming
  String reasonText
}
class ReplanConfirmRequestDto {
  <<record>>
  List~ReplanReason~ reasonCodes
  Long targetItemId
  String reasonText
  OffsetDateTime currentTime
  Double currentLat
  Double currentLng
}
class JourneyItemResponseDto {
  <<record>>
  Long itemId
  int seqNo
  PlaceType placeType
  Long placeRefId
  String placeName
  PlaceCategory category
  Double lat
  Double lng
  OffsetDateTime arrivalTime
  OffsetDateTime departureTime
  Integer durationMin
  Integer travelTimeToNextMin
  boolean travelEstimated
  boolean completed
  String recommendReason
  DataSource source
  String sourceUrl
  AddedVia addedVia
}

ReplanProposalResponseDto --> JourneyItemResponseDto
JourneyEditRequestDto *-- JourneyEditOperationDto
JourneyEditOperationDto ..> JourneyItemAddRequestDto
JourneyEditOperationDto ..> JourneyItemReplaceRequestDto
JourneyEditOperationDto ..> JourneyItemReorderRequestDto
JourneyEditPreviewResponseDto --> JourneyItemResponseDto
JourneyEditPreviewResponseDto --> ReplacementCandidateResponseDto
LocalPoiSearchRequestDto ..> LocalPoiResponseDto : 조회
JourneyEditRequestDto ..> JourneyEditPreviewResponseDto : 미리보기
JourneyEditRequestDto ..> JourneyItemResponseDto : 적용
ReplanRequestDto ..> ReplanProposalResponseDto : 재계획 제안
ReplanConfirmRequestDto ..> JourneyItemResponseDto : 재계획 확정
```

### 4.4 기록·평가 (F13~F15)

```mermaid
classDiagram
direction TB
note "기록·평가 DTO (F13~F15). API 입력·출력 record. 필드는 이름과 타입만 표기. 사진은 multipart 업로드, 서버가 EXIF를 읽고 PhotoStorage에 저장 후 fileUrl 발급"

class PhotoUploadRequestDto {
  <<record>>
  UUID journeyId
  MultipartFile file
  String memo
  OffsetDateTime takenAtOverride
}
class PhotoResponseDto {
  <<record>>
  Long photoId
  Long journeyItemId
  String fileUrl
  OffsetDateTime takenAt
  GeoPointDto gps
  MatchStatus matchStatus
  String memo
}
class PhotoMatchRequestDto {
  <<record>>
  Long journeyItemId
}
class PhotoMemoUpdateRequestDto {
  <<record>>
  String memo
}
class StoryGenerateRequestDto {
  <<record>>
  UUID journeyId
}
class TravelStoryResponseDto {
  <<record>>
  Long storyId
  UUID journeyId
  String content
  Short rating
  Boolean reuseIntent
  OffsetDateTime updatedAt
}
class StoryUpdateRequestDto {
  <<record>>
  String content
}
class StoryRatingRequestDto {
  <<record>>
  Short rating
  Boolean reuseIntent
}
class EventLogRequestDto {
  <<record>>
  String eventType
  String sessionId
  UUID journeyId
  JsonNode payload
}
class JourneyMemoUpdateRequestDto {
  <<record>>
  String memo
}
class GeoPointDto {
  <<record>>
  double lat
  double lng
}

PhotoResponseDto --> GeoPointDto
PhotoUploadRequestDto ..> PhotoResponseDto : 등록 응답
PhotoMatchRequestDto ..> PhotoResponseDto : 수동 매칭
PhotoMemoUpdateRequestDto ..> PhotoResponseDto : 메모 수정
StoryGenerateRequestDto ..> TravelStoryResponseDto : 생성
StoryUpdateRequestDto ..> TravelStoryResponseDto : 수정
StoryRatingRequestDto ..> TravelStoryResponseDto : 평가
```

## 5. 파이프라인

### 5.1 Journey 생성 흐름 (Step B~E)

`JourneyOrchestrator`와 Journey Engine 구성

```mermaid
classDiagram
direction TB
note "Journey 생성 흐름(Step B~E). JourneyOrchestrator가 순서대로 호출하고 외부 호출은 트랜잭션 밖에서 한다. CandidateSearchService는 event_log의 낮은 평점 장소를 후보에서 제외·하향하고, ConstraintValidator는 PlanInputDto.staminaLevel을 체력 상한 판단에 쓴다. Step E는 Journey 저장 후 후속 실행할 수 있다(10.2)"

class JourneyOrchestrator {
  <<Component>>
  create(sessionId) JourneyResponseDto
  replan(journeyId, ReplanRequestDto) ReplanProposalResponseDto
}
class JourneyAssembler {
  <<Component>>
  assemble(TimelineDto, reasons) Journey
}
class CandidateSearchService {
  <<Service>>
  search(SessionCondition) CandidateSetDto
}
class CompanionMatcher {
  <<Component>>
  matches(companion, suitableFor) boolean
}
class PlaceCandidateMapper {
  <<Component>>
  toCandidate(entity) PlaceCandidateDto
}
class BoundingBox {
  double centerLat
  double centerLng
  double radiusKm
  contains(lat, lng) boolean
}
class TravelTimeService {
  <<Service>>
  buildMatrix(origin, candidates, transport) TravelTimeMatrix
}
class TravelTimeMatrix {
  put(from, to, RouteResultDto) void
  get(from, to) RouteResultDto
}
class JourneyEngine {
  <<Component>>
  plan(PlanInputDto) TimelineDto
}
class JourneySequencer {
  <<Component>>
  sequence(candidates) List
}
class ConstraintValidator {
  <<Component>>
  validate(slots, PlanInputDto) boolean
}
class TimeslotAssigner {
  <<Component>>
  assign(ordered, matrix, input) TimelineDto
}
class StayTimePolicy {
  <<Component>>
  defaultMin(category) int
  minMin(category) int
}
class StayTimeProperties {
  <<ConfigurationProperties>>
}
class ReasonGenerationService {
  <<Service>>
  generate(TimelineDto, candidates) List
}
class RouteClient {
  <<interface>>
  route(RouteRequestDto) RouteResultDto
}
class LlmClient {
  <<interface>>
  complete(systemPrompt, userPrompt) String
}

JourneyOrchestrator ..> CandidateSearchService : Step B
JourneyOrchestrator ..> TravelTimeService : Step C
JourneyOrchestrator ..> JourneyEngine : Step D
JourneyOrchestrator ..> ReasonGenerationService : Step E
JourneyOrchestrator ..> JourneyAssembler
JourneyOrchestrator ..> JourneyService : Step E 후속 반영(updateReasons)
CandidateSearchService ..> CompanionMatcher
CandidateSearchService ..> PlaceCandidateMapper
CandidateSearchService ..> BoundingBox
PlaceCandidateMapper ..> StayTimePolicy
TravelTimeService ..> RouteClient
TravelTimeService --> TravelTimeMatrix
JourneyEngine *-- JourneySequencer
JourneyEngine *-- ConstraintValidator
JourneyEngine *-- TimeslotAssigner
JourneyEngine *-- StayTimePolicy
StayTimePolicy ..> StayTimeProperties
ReasonGenerationService ..> LlmClient : Step E
CandidateSearchService ..> ThemeCardService : 0건 폴백
```

### 5.2 LLM·지도·날씨 포트, 장소 해석, 사진 매칭·저장

Step A·F, 포트와 구현체

```mermaid
classDiagram
direction LR
note "LLM 호출 3곳(Step A, E, F), 외부 연동 포트와 구현체, 장소 해석, 사진 매칭·저장(PhotoStorage)"

class ConditionExtractionService {
  <<Service>>
  extract(userText, profile) ExtractedConditionDto
}
class StoryGenerationService {
  <<Service>>
  generate(journeyId) String
}
class VisitLogAssembler {
  <<Component>>
  assemble(journeyId) List
}
class LlmClient {
  <<interface>>
  complete(systemPrompt, userPrompt) String
}
class SpringAiLlmClient
class EventLoggingLlmClient {
  <<Decorator>>
}
class RouteClient {
  <<interface>>
  route(RouteRequestDto) RouteResultDto
}
class KakaoRouteClient
class NaverRouteClient
class GeocodeClient {
  <<interface>>
  geocode(address) GeocodeResultDto
}
class WeatherClient {
  <<interface>>
  forecast(lat, lng) WeatherForecastDto
}
class KmaWeatherClient
class PlaceResolver {
  <<interface>>
  supports(PlaceType) boolean
  resolve(placeRefId) PlaceCandidateDto
}
class ParkCoursePlaceResolver
class LocalPoiPlaceResolver
class PlaceResolverRegistry {
  <<Component>>
  get(PlaceType) PlaceResolver
}
class PhotoMatcher {
  <<Component>>
  match(photo, items) MatchStatus
}
class ExifReader {
  <<Component>>
  readTakenAt(file) OffsetDateTime
  readGps(file) GeoPoint
}
class PhotoMatchProperties {
  <<ConfigurationProperties>>
}
class PhotoStorage {
  <<interface>>
  store(MultipartFile) String
}
class LocalPhotoStorage

PhotoStorage <|.. LocalPhotoStorage
ConditionExtractionService ..> LlmClient : Step A
StoryGenerationService ..> LlmClient : Step F
StoryGenerationService ..> VisitLogAssembler
LlmClient <|.. SpringAiLlmClient
LlmClient <|.. EventLoggingLlmClient
EventLoggingLlmClient o-- LlmClient : 감싸서 호출 지표 기록
RouteClient <|.. KakaoRouteClient
RouteClient <|.. NaverRouteClient
WeatherClient <|.. KmaWeatherClient
PlaceResolver <|.. ParkCoursePlaceResolver
PlaceResolver <|.. LocalPoiPlaceResolver
PlaceResolverRegistry o-- PlaceResolver
PhotoMatcher ..> PhotoMatchProperties
ConditionExtractionService ..> LlmClient : Step A
StoryGenerationService ..> LlmClient : Step F
```

## 6. 파이프라인 내부 DTO

Step A~F, 지도 API, Journey Engine 사이의 데이터 운반 DTO

```mermaid
classDiagram
direction LR
note "Step A~F, 지도·날씨 API, Journey Engine 사이를 오가는 데이터 운반 DTO(record)"

class ExtractedConditionDto {
  <<record>>
  ParkName region
  String companion
  DurationType durationType
  TransportType transport
  WalkLevel maxWalkLevel
  String foodPref
  String travelStyle
  RestLevel restLevel
  Integer budget
}
class CandidateSearchCriteriaDto {
  <<record>>
  ParkName region
  WalkLevel walkLevel
  String companion
  RelaxationStage stage
}
class PlaceCandidateDto {
  <<record>>
  PlaceType placeType
  Long placeRefId
  String name
  PlaceCategory category
  GeoPointDto point
  DataSource source
  String sourceUrl
  Integer stayMin
  Difficulty difficulty
  Integer durationMin
  String tags
}
class CandidateSetDto {
  <<record>>
  List~PlaceCandidateDto~ candidates
  RelaxationStage stage
  List~ThemeCardResponseDto~ fallbackThemes
}
class PlanInputDto {
  <<record>>
  List~PlaceCandidateDto~ candidates
  GeoPointDto origin
  OffsetDateTime startTime
  OffsetDateTime endTime
  GeoPointDto returnPoint
  Integer restMin
  TransportType transport
  WalkLevel walkLevel
  StaminaLevel staminaLevel
  String companion
  GroupMetaResponseDto groupMeta
  List~TimelineSlotDto~ lockedItems
}
class TimelineDto {
  <<record>>
  OffsetDateTime departure
  Integer originTravelMin
  boolean originTravelEstimated
  List~TimelineSlotDto~ slots
  Integer returnTravelMin
  boolean returnTravelEstimated
  OffsetDateTime returnArrival
}
class TimelineSlotDto {
  <<record>>
  int seqNo
  PlaceType placeType
  Long placeRefId
  String placeName
  PlaceCategory category
  GeoPointDto point
  OffsetDateTime arrival
  OffsetDateTime departure
  int stayMin
  Integer travelToNextMin
  boolean travelEstimated
  DataSource source
  String sourceUrl
}
class ReasonPromptItemDto {
  <<record>>
  int seqNo
  String name
  PlaceCategory category
  DataSource source
  Difficulty difficulty
  Integer durationMin
  Double distanceFromPreviousKm
}
class ReasonResultDto {
  <<record>>
  int seqNo
  String reason
}
class VisitLogItemDto {
  <<record>>
  OffsetDateTime time
  String placeName
  int photoCount
  List~String~ memos
}
class VisitLogDto {
  <<record>>
  List~VisitLogItemDto~ items
  String tripMemo
}
class RouteRequestDto {
  <<record>>
  GeoPointDto from
  GeoPointDto to
  TransportType transport
}
class RouteResultDto {
  <<record>>
  int durationMin
  int distanceM
  boolean estimated
}
class GeocodeResultDto {
  <<record>>
  Double lat
  Double lng
  String matchedAddress
}
class WeatherForecastDto {
  <<record>>
}
class GeoPointDto {
  <<record>>
  double lat
  double lng
}

CandidateSetDto *-- PlaceCandidateDto
PlanInputDto *-- PlaceCandidateDto
PlanInputDto *-- TimelineSlotDto : lockedItems
TimelineDto *-- TimelineSlotDto
VisitLogDto *-- VisitLogItemDto
PlaceCandidateDto --> GeoPointDto
TimelineSlotDto --> GeoPointDto
RouteRequestDto --> GeoPointDto
CandidateSearchCriteriaDto ..> CandidateSetDto : Step B
PlaceCandidateDto ..> PlanInputDto : Step C 이후
PlanInputDto ..> TimelineDto : Step D
TimelineDto ..> ReasonPromptItemDto : Step E 입력
ReasonPromptItemDto ..> ReasonResultDto : Step E 출력
ExtractedConditionDto ..> CandidateSearchCriteriaDto : Step A 이후
```

## 7. 장소 데이터 적재

적재 클래스와 적재용 DTO

```mermaid
classDiagram
direction LR
note "좌표는 적재 시점에 확보한다. 좌표가 없는 데이터만 GeocodeClient를 호출한다. 지도 API 결과 저장은 약관 확인 필요"

class PlaceSourceClient {
  <<interface>>
  fetch() List
}
class KnpsFilePlaceSourceClient
class PublicDataPlaceSourceClient
class TeamSheetPlaceSourceClient
class PlaceNormalizer {
  <<Component>>
  normalizeCourse(RawPlaceDto) NormalizedCourseDto
  normalizePoi(RawPlaceDto) NormalizedPoiDto
}
class CoordinateValidator {
  <<Component>>
  validate(lat, lng, region) boolean
}
class GeocodeClient {
  <<interface>>
  geocode(address) GeocodeResultDto
}
class PlaceUpsertService {
  <<Service>>
  upsertCourse(NormalizedCourseDto) boolean
  upsertPoi(NormalizedPoiDto) boolean
}
class PlaceImportService {
  <<Service>>
  importAll() ImportReportDto
}
class PlaceImportRunner {
  <<Runner>>
}
class PlaceSyncScheduler {
  <<Scheduled>>
}
class NationalParkCourseRepository {
  <<Repository>>
}
class LocalPoiRepository {
  <<Repository>>
}

class RawPlaceDto {
  <<record>>
  String provider
  String externalId
  String name
  String category
  String address
  Double lat
  Double lng
  String tags
  String businessHours
  String imageUrl
  String description
  Integer priceLevel
  String suitableFor
  String source
  String sourceUrl
  Map attributes
}
class NormalizedCourseDto {
  <<record>>
  String provider
  String externalId
  ParkName parkName
  RegionName region
  String courseName
  Difficulty difficulty
  Float distanceKm
  Integer durationMin
  SlopeType slopeType
  GeoPointDto point
  String facilities
  String restrictions
  String operatingHours
  String imageUrl
  String description
  DataSource source
  String sourceUrl
}
class NormalizedPoiDto {
  <<record>>
  String provider
  String externalId
  RegionName region
  PoiCategory category
  String name
  String address
  GeoPointDto point
  String tags
  String businessHours
  String imageUrl
  String description
  Short priceLevel
  String suitableFor
  DataSource source
  String sourceUrl
}
class ImportReportDto {
  <<record>>
  int total
  int inserted
  int updated
  int failed
  List~ImportFailureDto~ failures
}
class ImportFailureDto {
  <<record>>
  String externalId
  String name
  String reason
}

PlaceSourceClient <|.. KnpsFilePlaceSourceClient
PlaceSourceClient <|.. PublicDataPlaceSourceClient
PlaceSourceClient <|.. TeamSheetPlaceSourceClient
PlaceImportRunner ..> PlaceImportService
PlaceSyncScheduler ..> PlaceImportService
PlaceImportService ..> PlaceSourceClient
PlaceImportService ..> PlaceNormalizer
PlaceImportService ..> GeocodeClient : 좌표 없을 때만
PlaceImportService ..> CoordinateValidator
PlaceImportService ..> PlaceUpsertService
PlaceImportService --> ImportReportDto
PlaceUpsertService ..> NationalParkCourseRepository
PlaceUpsertService ..> LocalPoiRepository
PlaceSourceClient ..> RawPlaceDto
PlaceNormalizer ..> NormalizedCourseDto
PlaceNormalizer ..> NormalizedPoiDto
ImportReportDto *-- ImportFailureDto
```
