# TDD Evidence: photo (PHO-01~04)

## RED (S3, 2026-11-12, 기준 HEAD b6dc1ee)

실행: `./gradlew test --tests <클래스>` (전체 스위트 미실행). 테스트 소스 컴파일 성공.

| 인수 조건 | 테스트 | RED 결과 | 사유 |
|---|---|---|---|
| U1 (C1~C4·C6·C8, 불변·결정론) | `record.service.PhotoMatcherTest` 13개 | 13 FAIL | `PhotoMatcher.match` 스텁 `UnsupportedOperationException` |
| U2 + A2(바이트 수준) | `record.service.PhotoImageProcessorTest` 12개 | 12 FAIL | `read`/`withoutLocation` 스텁 UOE |
| U3 | `record.service.ImageFormatTest` 9개 | 8 FAIL, 1 PASS | `detect` 스텁 UOE. `extension()` 은 이미 구현됨 |
| U4 | `record.PhotoStructureRulesTest` 2개 | 2 PASS | 뼈대가 이미 규칙을 지킴(회귀 고정용) |
| C1·C5·D1·D4 (엔티티) | `record.entity.PhotoDomainMethodsTest` 6개 | 5 FAIL, 1 PASS | `Photo` 도메인 메서드 스텁 UOE. 생성 직후 상태 확인은 통과 |
| A1~A7, B1~B7, 계약 9키 | `record.integration.PhotoUploadIntegrationTest` 31개 | 30 FAIL, 1 PASS | `PhotoService.upload` UOE → 500 `INTERNAL_ERROR`. 계약 JSON 9키 검사만 통과 |
| C1~C8, D1~D5 | `record.integration.PhotoMatchIntegrationTest` 18개 | 15 FAIL, 3 PASS | 서비스 UOE → 500. D3(400 ×2)·D5(400)는 Bean Validation 이 먼저라 통과 |
| S1, S2 | `record.integration.PhotoSecurityIntegrationTest` 5개 | 4 FAIL, 1 PASS | 403·404 자리에서 500. S1(401)은 Security 가 먼저라 통과 |
| S3 | `common.security.EndpointPermissionIntegrationTest` (사진 4행) | 사진 행 22 FAIL | W5·W6·W7 이 500. W2·W3(401)·W4(위조 토큰) 사진 행은 통과 |
| S3 | `common.security.EndpointPermissionTableTest` 116개 | 116 PASS | 표 무결성(27행) |
| 픽스처 자체 검증 | `record.support.PhotoImagesTest` 2개 | 2 PASS | 테스트 이미지에 EXIF·GPS·Orientation·tEXt 가 실제로 들어 있다 |

- 무효 RED 수정: 한 건. Spring 7 의 `MockMultipartHttpServletRequestBuilder` 는 `MockHttpServletRequestBuilder` 를 상속하지 않아서 컴파일이 안 됐다. 지원 클래스는 Authorization 헤더를 직접 붙이도록 바꿨고, 권한 표는 `post()` + `MockPart` 후처리기로 바꿨다.
- 기존 실패(무시): `EndpointPermissionIntegrationTest` W1. 표에 없는 키는 story·weather·enrichment 5개뿐이고 사진 키는 들어 있지 않다.
- 500 의 원인이 스텁 UOE 인지 JUnit XML 로그에서 확인했다(Upload 60건, Match 32건, Security 18건 출현).

### 테스트 인프라 변경
- `src/test/resources/config/application.yml`: `app.photo.upload-dir=${java.io.tmpdir}/npjourney-test/uploads/photos`. 모든 컨텍스트에 같은 값을 써서 컨텍스트 캐시가 나뉘지 않게 했다. 권한 표의 본인 업로드(W7)도 저장소 밖에 쓴다. 파일 수 검증은 전후 차이로 한다.
- 권한 표: `Ctx` 에 `photoId`, `World` 에 `photoId` 를 더했다(`newWorld` 가 UNMATCHED 사진 1행을 넣는다). `fingerprint` 에 해당 Journey 의 photo 행을 포함했다. 사진 4행 형식은 기존 행과 같다(`forbiddenForOthers`, `missing`, match 행만 `missingItem(JOURNEY_ITEM_NOT_FOUND)`).
- `record.support.PhotoImages`: ImageIO 로 8×8 JPEG·PNG 를 만들고 Commons Imaging 으로 EXIF 를 쓴다. alpha6 에는 OffsetTimeOriginal(0x9011) 상수가 없어서 `TagInfoAscii` 로 직접 정의했다.

### 채택한 해석(가정)
1. B7: 오프셋이 없는 `2026-10-17T10:15:00` 도 형식 오류(400)로 본다. 근거는 계약 문구 "ISO-8601 오프셋 포함"이다.
2. B3: `a.jpg.exe`·`a.`·확장자 없음은 모두 미지원 확장자로 본다(마지막 점 뒤를 확장자로 봄). B4 에는 `.png` 인데 내용이 JPEG 인 경우(불일치)도 넣었다.
3. 검사 순서: 입력 검사는 file → memo → takenAtOverride 순이고, 입력 400 이 Journey 404 보다 먼저다(Handoff 2.1). PHO-03 은 사진 소유(403)를 항목 확인(404)보다 먼저 본다(2.5).
4. C8: DB 에서 `journey_item.lat/lng` 가 NOT NULL 이라 통합 테스트에서는 시각 NULL 만 확인한다. 좌표 NULL 은 U1 에서 확인한다.
5. D2: 같은 사용자의 다른 Journey 항목도 404 `JOURNEY_ITEM_NOT_FOUND` 다.
6. A1: 응답 본문에 좌표 문자열(35.49·126.88)과 원본 파일명이 없어야 한다(5. 보안).
7. U1: `photoId` 는 IDENTITY 키라 공개 경로가 없어서 테스트 준비 단계에서만 `ReflectionTestUtils.setField` 로 넣었다. 검증은 공개 getter 로만 한다.

## VERIFY (S7) — 2026-11-12, HEAD 09b4f7f (+ PhotoFileStoreTest)

- 전체 `./gradlew test`: 4616건, 실패 2, 건너뜀 4(기존 환경 의존 테스트). 실패 2건은 기준선:
  1. `EndpointPermissionIntegrationTest` AC-MG-W1 — 표에 없는 엔드포인트 5개(여행기 3개는 PR #14, weather·enrichment 는 ④). 사진 4행은 모두 등록·통과
  2. `FakePortRegistrationTest` AC-E25 — `FakeWeatherClient` 프로필 `fake & !live-weather`
- 사진 테스트 9개 클래스 전부 통과. JaCoCo 게이트 BUILD SUCCESSFUL(전체 줄 96.2%, 분기 87.4%). PhotoMatcher·Photo 100%, PhotoService 줄 89.7%·분기 88.5%, PhotoImageProcessor 줄 89.1%
- 보강(오케스트레이터): `PhotoFileStore` 줄 36%(삭제 경로 검사 미검증) → `PhotoFileStoreTest` 4건 추가(UUID 저장, 삭제, `../` 경로 차단, null·다른 접두사·없는 파일). 4/4 통과
- S6 경계: 범위 밖 변경은 사용자 승인 핫스팟 3개(build.gradle 의존성, application.yml 멀티파트, PublicEndpoints `/uploads/photos/**`)뿐. 구현 커밋에 테스트 변경 없음, PhotoMatcher 에 JPA·Spring import 없음, 엔티티 setter 없음
- S5 는 S4 와 한 호출로 진행(엔티티 도메인 메서드 3개뿐)
- **Verdict: PASS**
