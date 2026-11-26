# Handoff Spec: photo (PHO-01~04 사진 업로드·자동 매칭·수동 매칭·메모)

- 슬라이스 담당: ③ AI·기록 백엔드. 브랜치 `feature/ai-photo`, 기반 `origin/feature/server-init`(60536f7)
- 계약: `docs/contracts/photo.upload.json`, `photo.automatch.json`, `photo.match.json`, `photo.memo.json`(PR #10). 키 집합이 계약이다.
- 사용자 결정(2026-11-12): ① EXIF 는 Apache Commons Imaging 1개로 처리하고 HEIC 는 받지 않는다. ② 공용 설정(핫스팟)은 이 PR 에서 직접 고친다(멀티파트 용량, `/uploads/photos/**` 공개).

## 1. 범위

| 포함 | 제외 |
|---|---|
| API 4개, 파일 저장(로컬 디스크), EXIF 촬영시간·GPS 읽기, 저장 파일의 GPS 제거, 자동 매칭 규칙, `Photo` 도메인 메서드 | 사진 삭제·목록 조회 API(계약 없음), 썸네일, 클라우드 저장소, HEIC |

## 2. API

| ID | 메서드·경로 | 요청 | 성공 |
|---|---|---|---|
| PHO-01 | `POST /api/v1/journeys/{journeyId}/photos` | multipart: `file`(필수), `memo`(선택, ≤255), `takenAtOverride`(선택, ISO-8601 오프셋) | 201, `PhotoResponseDto` |
| PHO-02 | `POST /api/v1/journeys/{journeyId}/photos/auto-match` | 본문 없음 | 200, `List<PhotoResponseDto>` |
| PHO-03 | `PUT /api/v1/photos/{photoId}/match` | `{"journeyItemId": Long}` | 200, `PhotoResponseDto` |
| PHO-04 | `PATCH /api/v1/photos/{photoId}/memo` | `{"memo": String\|null}` | 200, `PhotoResponseDto` |

`PhotoResponseDto`(record, 9키): `photoId, journeyId, journeyItemId, fileUrl, takenAt, gpsAvailable, matchStatus, memo, createdAt`. `gpsAvailable = photo.gps != null`. 좌표 값은 응답에 싣지 않는다.

### 2.1 오류 (메시지는 계약 그대로)

| 경우 | 응답 |
|---|---|
| `file` 없음·빈 파일 | 400 `INVALID_REQUEST` `file: 필수 입력입니다.` |
| 확장자가 jpg·jpeg·png 가 아님(대소문자 무시), 또는 내용이 JPEG·PNG 가 아님(매직 바이트) | 400 `file: jpg, jpeg, png 파일만 올릴 수 있습니다.` (계약의 `heic` 는 사용자 결정으로 제거, 계약 JSON 갱신) |
| 10MB 초과 | 400 `file: 10MB 이하 파일만 올릴 수 있습니다.` |
| memo 255자 초과(업로드·PHO-04) | 400 `memo: 메모는 255자 이하여야 합니다.` |
| takenAtOverride 형식 오류 | 400 `takenAtOverride: ISO-8601 형식이어야 합니다.` |
| PHO-03 journeyItemId null | 400 `journeyItemId: 필수 입력입니다.` |
| Journey 없음 / 남의 것 | 404 `JOURNEY_NOT_FOUND` / 403 `FORBIDDEN` |
| 사진 없음 / 남의 Journey 사진 | 404 `PHOTO_NOT_FOUND` / 403 `FORBIDDEN` |
| PHO-03 항목이 없거나 다른 Journey 의 항목 | 404 `JOURNEY_ITEM_NOT_FOUND` |

검사 순서(PHO-01): 입력 검사(file → memo → takenAtOverride, 400) → Journey(404·403) → 파일 처리·저장. 멀티파트 하드 상한은 `spring.servlet.multipart.max-file-size=15MB`, `max-request-size=16MB` 로 두고, 10MB 판정은 서비스가 해서 계약 메시지를 낸다.

## 3. 클래스 (`com.npjourney.record`)

| 클래스 | 종류 | 역할·시그니처 |
|---|---|---|
| `controller.PhotoController` | 신규 | 위 4개. 업로드는 `@RequestPart(value="file", required=false) MultipartFile file`, `@RequestParam(required=false) String memo`, `@RequestParam(required=false) String takenAtOverride` |
| `dto.PhotoResponseDto` | 신규 record | `static from(Photo)` |
| `dto.PhotoMatchRequestDto` | 신규 record | `@NotNull(message="필수 입력입니다.") Long journeyItemId` |
| `dto.PhotoMemoRequestDto` | 신규 record | `@Size(max=255, message="메모는 255자 이하여야 합니다.") String memo` |
| `service.PhotoService` | 신규 | `PhotoResponseDto upload(UUID journeyId, MultipartFile file, String memo, String takenAtOverride)`, `List<PhotoResponseDto> autoMatch(UUID journeyId)`, `PhotoResponseDto match(Long photoId, Long journeyItemId)`, `PhotoResponseDto updateMemo(Long photoId, String memo)` |
| `service.PhotoImageProcessor` | 신규 | `PhotoMetadata read(byte[] bytes)` — JPEG 의 EXIF `DateTimeOriginal`(+`OffsetTimeOriginal`, 없으면 Asia/Seoul) 과 GPS. PNG·EXIF 없음·파싱 실패는 둘 다 null(예외 아님). `byte[] withoutLocation(byte[] bytes, ImageFormat format)` — JPEG 는 GPS 디렉터리만 지우고 나머지 EXIF(회전 포함)는 유지, PNG 는 픽셀 그대로 다시 써서 메타데이터 청크 제거 |
| `service.PhotoMetadata` | 신규 record | `OffsetDateTime takenAt, GeoPoint gps` |
| `service.ImageFormat` | 신규 enum | `JPEG("jpg"), PNG("png")` + `static Optional<ImageFormat> detect(byte[] bytes)`(매직 바이트) |
| `service.PhotoFileStore` | 신규 | `String save(byte[] bytes, ImageFormat format)` → `/uploads/photos/{UUID}.{ext}`, `void delete(String fileUrl)` |
| `service.PhotoMatcher` | 신규 순수 Java | `Map<Long, JourneyItem> match(List<Photo> unmatched, List<JourneyItem> items)` 규칙 2.4. JPA·Spring import 금지(엔티티 getter 만 사용) |
| `config.PhotoProperties` | 신규 record `@ConfigurationProperties("app.photo")` | `uploadDir`(기본 `uploads/photos`), `maxFileBytes`(기본 10MB) |
| `config.PhotoMatchProperties` | 신규 record `@ConfigurationProperties("app.photo.match")` | `timeSlackMinutes`(30), `distanceMeters`(500), `trailDistanceMeters`(3000) |
| `config.PhotoWebConfig` | 신규 | `@EnableConfigurationProperties` 두 개, `addResourceHandlers("/uploads/photos/**" → file:uploadDir)` |
| `entity.Photo` | 수정 | `matchAutomatically(JourneyItem)`, `matchManually(JourneyItem)`, `changeMemo(String)` — setter 금지 |
| `repository.PhotoRepository` | 재사용 | `findByJourney_JourneyId` |

핫스팟(사용자 승인): `build.gradle` + `implementation 'org.apache.commons:commons-imaging:1.0.0-alpha6'`(Apache 2.0, 2025-04 릴리스), `application.yml` 멀티파트 상한, `PublicEndpoints.TOKEN_IGNORED` + `GET /uploads/photos/**`.

### 2.4 자동 매칭 규칙 (`PhotoMatcher`)

- 대상: 이 Journey 의 `UNMATCHED` 사진 중 `takenAt` 과 `gps` 가 모두 있는 것. AUTO·MANUAL 은 건드리지 않는다.
- 후보 항목: `arrivalTime`·`departureTime`·`point` 가 모두 있고 `arrival − slack ≤ takenAt ≤ departure + slack`.
- 거리(Haversine, m) ≤ 임계값. 임계값은 항목 `category == TRAIL` 이면 `trailDistanceMeters`, 아니면 `distanceMeters`.
- 후보가 여럿이면 거리가 가장 가까운 항목, 같으면 `seqNo` 가 작은 항목.
- 계약대로 시간·GPS 둘 다 맞아야 매칭한다(가정 7.2-1).

### 2.5 서비스 흐름

- **upload:** 입력 검사 → `journeyRepository.findById`·`assertOwner` → `bytes` → `ImageFormat.detect`(확장자와 불일치·미지원이면 400) → `metadata = processor.read(bytes)` → `takenAt = override ?? metadata.takenAt` → `stored = processor.withoutLocation(bytes, format)` → `url = fileStore.save(stored, format)` → `Photo.create(journey, url, takenAt, metadata.gps)` + `changeMemo(memo)` → save. DB 저장이 실패하면 `fileStore.delete(url)` 후 예외를 다시 던진다. 로그에 좌표·메모를 남기지 않는다.
- **autoMatch:** Journey 소유 확인 → 사진 전체·항목 조회 → `matcher.match` 결과로 `matchAutomatically` → 전체 사진을 `takenAt` 오름차순(null 맨 뒤), 같으면 `photoId` 오름차순으로 응답.
- **match:** 사진 조회(404) → 사진의 Journey 소유 확인(403) → 같은 Journey 의 항목인지(아니면 404 `JOURNEY_ITEM_NOT_FOUND`) → `matchManually`.
- **updateMemo:** 사진 조회(404) → 소유 확인(403) → `changeMemo(memo)`(null·키 없음은 지움).

## 3. ERD / 스키마

변경 없음. V1 `photo(photo_id, journey_id NOT NULL, journey_item_id, file_url NOT NULL, taken_at, gps_lat, gps_lng, match_status, memo VARCHAR(255)?, created_at)` — 엔티티 매핑 그대로.

## 5. 보안

- 4개 API 는 인증 필요(게스트 포함), Journey 소유자만.
- `/uploads/photos/**` 는 공개(GET). 파일명은 UUID(추측 불가), 저장 파일에는 GPS 가 없다. 업로드 원본 파일명은 저장·로그하지 않는다(경로 조작 방지).
- 저장 경로는 `uploadDir` 아래 `{UUID}.{ext}` 만 쓴다. 사용자 입력이 경로에 들어가지 않는다.
- `EndpointPermissionTable` 에 API 4개 행 추가.

## 6. 인수 조건

> "통합" = Testcontainers + 실제 Security + `fake` 프로필, `app.photo.upload-dir` 는 테스트 임시 폴더. 테스트 이미지는 테스트 코드에서 만든다(ImageIO 로 작은 JPEG·PNG 생성, Commons Imaging 으로 EXIF 촬영시간·GPS 삽입).

### A. 업로드 (PHO-01)
- **A1:** EXIF 촬영시간·GPS 있는 JPEG → 201, `takenAt` = EXIF 값(+09:00), `gpsAvailable=true`, `matchStatus=UNMATCHED`, `journeyItemId=null`, `fileUrl` 이 `/uploads/photos/{UUID}.jpg`, DB `gps_lat/lng` 저장.
- **A2:** 저장된 파일을 다시 읽으면 GPS 가 없고, 촬영시간·회전(Orientation) 태그는 남아 있다.
- **A3:** `takenAtOverride` 가 EXIF 보다 우선.
- **A4:** EXIF 없는 PNG → 201, `takenAt=null`, `gpsAvailable=false`. 저장 파일이 유효한 PNG.
- **A5:** memo 저장, 응답 키 9개가 계약과 같다.
- **A6:** `GET /uploads/photos/{파일}` 이 토큰 없이 200 이고 내용이 저장 파일과 같다.
- **A7:** 대문자 확장자(`IMG.JPG`) 허용.

### B. 업로드 검증 (400, 저장 0건·파일 0개)
- **B1:** file 없음, **B2:** 빈 파일, **B3:** `.gif`·`.heic`·확장자 없음, **B4:** `.jpg` 인데 내용이 PNG 아님·JPEG 아님(텍스트), **B5:** 10MB+1바이트, **B6:** memo 256자, **B7:** takenAtOverride `"2026-10-17 10:15"`.

### C. 자동 매칭 (PHO-02)
- **C1:** 시간창 안 + 거리 안 → AUTO, 해당 항목.
- **C2:** 시간창 밖(slack 초과) → UNMATCHED. slack 경계(정확히 30분 전) → 매칭.
- **C3:** 거리 밖(501m, 일반) → UNMATCHED. TRAIL 항목은 2,900m 매칭, 3,100m 미매칭.
- **C4:** 촬영시간 없음 또는 GPS 없음 → UNMATCHED.
- **C5:** 이미 MANUAL·AUTO 인 사진은 그대로.
- **C6:** 후보 둘 → 가까운 항목, 같은 거리 → seqNo 작은 항목.
- **C7:** 응답은 사진 전체, `takenAt` 오름차순·null 맨 뒤·같으면 photoId. 사진 없으면 `[]`.
- **C8:** 시각·좌표 없는 항목은 후보에서 빠진다.

### D. 수동 매칭·메모 (PHO-03·04)
- **D1:** 같은 Journey 항목 → MANUAL, 이후 PHO-02 가 바꾸지 않는다.
- **D2:** 다른 Journey 의 항목·없는 항목 → 404 `JOURNEY_ITEM_NOT_FOUND`. **D3:** journeyItemId null → 400.
- **D4:** 메모 교체·null 로 지우기·키 없음으로 지우기. **D5:** 256자 → 400.

### S. 보안 (통합)
- **S1:** 4개 API 토큰 없음 → 401. **S2:** 남의 Journey·사진 → 403, 없는 Journey·사진 → 404. **S3:** `EndpointPermissionTable` 4행 통과.

### U. 단위
- **U1 (`PhotoMatcherTest`):** C1~C3, C6, C8 을 엔티티 없이(또는 테스트용 생성) 순수하게 검증, 입력 리스트를 바꾸지 않는다.
- **U2 (`PhotoImageProcessorTest`):** EXIF `OffsetTimeOriginal` 있으면 그 오프셋, 없으면 +09:00. 손상된 JPEG → 메타데이터 null(예외 아님).
- **U3 (`ImageFormatTest`):** 매직 바이트 판정.
- **U4 (구조):** `PhotoMatcher` 에 `jakarta.persistence`·`org.springframework` import 없음. 컨트롤러에 Repository 주입 없음.

**인수 조건 합계: 36개**(A7, B7, C8, D5, S3, U4 + 파라미터화).

## 7. 근거 및 가정

### 7.1 조사
- `photo` 테이블·엔티티·`PHOTO_NOT_FOUND`·`JOURNEY_ITEM_NOT_FOUND` 오류 코드가 이미 있다.
- Commons Imaging 1.0.0-alpha6: `Imaging.getMetadata`, `JpegImageMetadata.findExifValueWithExactMatch`, `ExifRewriter.updateExifMetadataLossless` + `TiffOutputSet.removeField`/GPS 디렉터리 제거로 GPS 만 지울 수 있다(공식 예제 `WriteExifMetadataExample`). Maven Central 최신(2025-04-30).
- Spring 기본 멀티파트 상한은 1MB 라 휴대폰 사진이 거절된다 → yml 상향 필요.
- Haversine 은 `FakeTravelTimeService` 에 private 으로만 있어 `PhotoMatcher` 에 작은 private 함수로 둔다(공용화는 실제 중복이 더 생기면).

### 7.2 가정
1. 자동 매칭은 계약대로 시간·GPS 둘 다 필요하다. 브라우저가 업로드 때 위치를 지우는 경우(iOS 등)는 매칭되지 않고 수동 매칭(PHO-03)으로 처리한다. 파일럿에서 비율을 보고 "GPS 없으면 시간만" 규칙 추가를 검토한다.
2. HEIC 는 받지 않는다(사용자 결정). 계약 JSON 의 확장자 목록·메시지를 갱신한다.
3. 파일은 로컬 디스크(`uploads/photos`, gitignore 됨)에 저장한다. 사진 삭제·Journey 삭제 시 파일 정리는 범위 밖.
4. EXIF 촬영시간에 오프셋이 없으면 Asia/Seoul(+09:00)로 본다(서비스 지역이 국내).
