# 날씨·장소 부가정보·사용자 일기 연결

## 변경 범위

기존 `weather_forecast`와 V1~V8 및 기존 참조 데이터 파일은 유지한다. 현재 날씨는 DB의 과거 수집본 대신 공공데이터포털 `getUltraSrtFcst`를 호출해 조회한다. `live-weather` 프로필을 추가하면 다른 fake 구현을 유지하면서 날씨만 실제 API로 전환할 수 있다. 키가 없거나 장애가 발생하면 기존 WeatherClient 계약대로 빈 결과를 반환한다. 하늘/강수 상태를 확인할 수 없으면 맑음으로 추정하지 않는다. KST 날짜·발표 시각·좌표 변환과 5분 메모리 캐시를 사용하며, 오래된 DB 값을 최신 날씨로 대체하지 않는다.

기존 Journey 진행 화면의 WeatherClient 호출에도 이 구현이 연결된다. DTO의 기온은 기존 계약에 맞춰 정수로 반올림한다. 현재 위치 기준 향후 가장 가까운 초단기예보이며 여행일 전체·장기예보·실시간 특보를 의미하지 않는다.

## 키 설정

키는 프로젝트 밖 `${user.home}/.npjourney/api-keys.properties`에 보관한다. `application.yml`의 optional import가 읽는다. 파일이 없는 팀원 환경도 기동할 수 있다. 예시는 다음과 같으며 실제 키를 커밋하거나 채팅으로 공유하지 않는다.

```properties
app.weather.enabled=true
app.weather.provider=data-go-kr
app.weather.api-key=DECODING_KEY
app.naver.enabled=true
app.naver.mode=api-hub
app.naver.client-id=CLIENT_ID
app.naver.client-secret=CLIENT_SECRET
app.tourapi.enabled=true
app.tourapi.api-key=DECODING_KEY
```

현재 구현의 제공자는 기상청 공공데이터포털, NAVER API HUB, TourAPI KorService2로 고정된다. provider/mode는 설정 설명용이며 런타임 제공자 전환 기능은 없다. Decoding 키를 전달하면 전송 코드가 한 번 인코딩한다. 키와 원본 응답·일기 내용은 로그에 기록하지 않는다.

## 실행

저장소 루트의 `.env`에 DB 포트를 맞추고 Docker PostgreSQL을 먼저 실행한다.

```powershell
docker compose up -d
powershell -NoProfile -ExecutionPolicy Bypass -File .\server\run-local-api.ps1 -Port 18080
```

DB 비밀번호를 물으면 기존 DB에 접속할 때 사용하는 값을 입력한다. 스크립트는 키를 출력하지 않으며, 설정 파일의 API 키를 읽는 `local,fake,live-weather` 프로필로 서버를 실행한다. DB 연결정보는 이번 자식 프로세스에 전달한다. JWT_SECRET 환경변수가 없으면 임시 로컬 인증 키를 생성한다(재시작 후 게스트 토큰을 새로 받아야 한다). V9가 아직 적용되지 않았다면 서버 시작 시 자동 적용된다. 기존 DB 비밀번호나 Docker 볼륨은 변경하지 않는다.

별도 PowerShell에서 다음을 실행하면 게스트 인증을 거쳐 날씨와 기존 TourAPI 장소 1건을 검사한다. 테스트용 게스트 계정 한 개가 생성된다.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\server\check-local-api.ps1 -Port 18080
```

## 장소 정보 제공 범위

`GET /api/v1/places/LOCAL_POI/{poiId}/enrichment` (인증 필요)

- 기존 DB 장소 정보와 Naver/TourAPI 조회 결과를 응답에서 합친다. 원본의 provider/category/external_id를 덮어쓰거나 제3자 결과를 영구 적재하지 않는다.
- Naver API Hub `/search/v1/local`: 이름·분류·설명·링크. 설명은 비어 있을 수 있다. 링크는 인스타그램이나 업체 홈페이지일 수도 있으며 예약 URL로 단정하지 않는다. 지역 검색 API에는 사진·메뉴 전용 필드가 없다.
- TourAPI `detailCommon2`, `detailIntro2`, `detailImage2`: 확보되는 소개·대표/추가 사진·대표/취급 메뉴·메뉴 이미지를 반환한다. 음식점뿐 아니라 숙박·체험·상권·관광에 같은 흐름을 적용한다. 자료가 없는 장소의 정보는 만들지 않는다.
- TOURAPI 제공기관의 기존 contentId는 그대로 사용한다. 다른 기관의 장소는 검색 후 이름이 같고 주소 또는 200m 이내 좌표가 일치하는 경우에만 연결한다. 여러 후보가 일치하면 `AMBIGUOUS`로 반환한다. 분류도 확인하며, 검색 후보가 없어도 DB 장소는 유지한다.
- 사진에는 제공되는 출처·공공누리 유형을 함께 반환한다. 개별 이미지의 이용조건 확인과 출처 표시는 화면 구현에서도 유지해야 한다. 이미지·메뉴 이미지 각각 최대 50건이며 초과 시 `imagesTruncated=true`다.
- `AVAILABLE`, `EMPTY`, `NOT_CONFIGURED`, `UNAVAILABLE`, `NOT_MATCHED`, `AMBIGUOUS`를 구분한다. 소개·이미지·메뉴 이미지의 실패는 독립적으로 표시해 일부 API 장애가 성공한 다른 정보를 지우지 않게 한다. 5분 메모리 캐시를 사용한다.

## R-4 프로필과 Journey 연결

기존 `app_user → user_profile`, `app_user → journey`, `journey → travel_story` 관계를 사용한다. 새로운 user_id 중복 컬럼이나 테이블을 만들지 않는다.

일정 조립 시 이번 여행에서 입력한 이동수단을 우선하고, 비어 있으면 사용자 프로필의 이동수단으로 보완한다. 체력은 기존 프로필 연결을 유지한다. 음식취향·여행성향·관심사는 연결 조회 데이터에 포함해 담당자에게 전달한다. 후보 검색·점수화·조건 완화 알고리즘은 ③ AI·기록 백엔드 범위이므로 이번 변경에서 구현하지 않는다. 실제 후보 검색이 fake이면 후보 자체는 여전히 샘플이다.

## 일기와 AI 여행기

V9는 `travel_story.diary_content TEXT`를 추가하고, 기존 AI 본문 `content TEXT`는 생성 전 NULL을 허용한다. 기존 본문과 평가는 보존한다. 테이블 수는 19개로 유지된다.

| API | 동작 |
|---|---|
| GET `/api/v1/journeys/{journeyId}/story` | 사용자 일기와 AI 본문을 구분해 조회 |
| PUT `/api/v1/journeys/{journeyId}/story/diary` | `{"diaryContent":"직접 작성한 일기"}` 저장(최대 10000자, null이면 지움). 기존 AI 본문 유지 |
| GET `/api/v1/journeys/{journeyId}/story/context` | 현재 프로필·Journey 메모·일기·완료 표시한 장소를 생성 입력으로 조회 |

모든 기록 API는 Journey 소유자만 사용할 수 있다. JWT 인증과 별도로 소유권을 검사한다. 사용자 일기를 저장해도 기존 AI 본문은 덮어쓰지 않는다. 이 API들은 이번에 별도로 요청받은 프로필·일기 데이터 연결의 확인용 구현이며, record 영역 담당 ③과 user/journey 영역 담당 ②의 리뷰를 거쳐 통합한다.

Ollama 설치·모델 실행·프롬프트·AI 여행기 생성(Step F)은 역할분배서의 ③ AI·기록 백엔드가 담당한다. 데이터·외부연동 담당자는 이를 설치하거나 실행할 필요가 없다. 이번 구현에는 AI 호출 클라이언트나 생성 API를 포함하지 않는다. `/story/context`로 제공하는 Journey·프로필·일기를 입력 계약으로 전달하면 된다. 프런트 R-4 내 프로필 화면은 ① 담당이며, 프런트 화면 연결도 이번 변경에 포함하지 않는다.

## 검증

- KMA 좌표/발표 시각/예보 매핑/장애·누락값 처리와 캐시 테스트.
- HTTP UTF-8·키 인코딩 및 Naver 동명 업체/모호한 매칭, TourAPI 이미지·메뉴 파싱 테스트.
- 일기 소유권, 기존 AI 본문 보존, 프로필·Journey·일기 데이터 연결 테스트.
- 기존 일정 조립·오케스트레이션·Fake 날씨 회귀 테스트.
- `NPJ_RUN_LIVE_API_TESTS=true`일 때만 LiveApiSmokeTest가 실제 API를 소수 호출한다. 키/URL/응답 본문을 출력하지 않는다.
- `NPJ_RUN_DB_TESTS=true`일 때 LocalApiIntegrationTest가 `.env`의 DB 접속정보로 별도 임시 DB를 만들고 V1~V9와 HTTP 소유권·일기 동작을 확인한 뒤 해당 임시 DB만 삭제한다. Docker PostgreSQL이 실행되어 있어야 한다. 기본 테스트에서는 실행하지 않는다.

## 검증 결과 (2026-10-18)

담당 범위를 정리한 최종 소스의 Gradle Java 컴파일이 성공했다. 선택한 단위·회귀 테스트는 92건 중 89건 통과, 실제 API 선택 실행 테스트 3건 건너뜀, 실패/오류 0건이었다. 테스트 작업 완료 후 실행 환경의 Windows Java Preferences 레지스트리 권한 오류로 Gradle 종료 코드는 1이었다. 따라서 전체 빌드 성공으로 보고하지 않는다.

별도 실제 API 확인에서 기상청·NAVER API HUB·TourAPI 연결이 성공했다. 사용자 로컬 실행에서도 날씨 상태/기온, 음식점 '가족마당'의 분류·사진 5장(기존 대표 이미지 포함)·메뉴 조회와 프로필/일기/Journey 연결을 확인했다. 메뉴 사진은 EMPTY였다. 확인 과정에서 생성한 테스트 계정과 기록은 로컬 DB에 남아 있다.

실제 AI 모델 호출은 수행하지 않았다. 최종 제출 코드는 Ollama 호출·AI 생성 API·후보 점수화를 포함하지 않는다.

## 공식 자료

- 기상청: https://www.data.go.kr/data/15084084/openapi.do
- NAVER API HUB 지역 검색: https://api.ncloud-docs.com/docs/naver-api-hub-search-local
- TourAPI: https://www.data.go.kr/data/15101578/openapi.do