# 장소 검색·상세·지도 API

기존 외부 API 연결과 DB 자료를 활용한다. DB 컬럼·마이그레이션·참조 데이터는 변경하지 않는다.

## API

모든 응답은 `ApiResultDto {success,data,error}`를 사용한다.

| 요청 | 용도 | 인증 |
|---|---|---|
| GET `/api/v1/places/search?query=정읍%20음식점` | NAVER API HUB 지역 검색 | 게스트/회원 JWT |
| GET `/api/v1/places/map?region=JEONGEUP&category=FOOD&page=0&size=100` | DB 장소 목록·지도 마커 | 게스트/회원 JWT |
| GET `/api/v1/places/map?minLat=35.5&minLng=126.8&maxLat=35.6&maxLng=126.9` | 지도 표시 범위의 DB 장소 | 게스트/회원 JWT |
| GET `/api/v1/places/local?journeyId={UUID}&category=FOOD` | 기존 PLC-01, 본인 Journey 주변 장소 | Journey 소유자 |
| GET `/api/v1/places/LOCAL_POI/4784` | PLC-02 DB 장소 상세 | 기존 공개 정책 유지 |
| GET `/api/v1/places/PARK_COURSE/1` | 코스 상세, 좌표 미확보는 null 유지 | 기존 공개 정책 유지 |
| GET `/api/v1/places/LOCAL_POI/4784/enrichment` | 기존 API 소개·사진·메뉴 부가조회 | 게스트/회원 JWT |

### 네이버 검색

기존 개인 키 설정의 `app.naver.enabled`, `app.naver.client-id`, `app.naver.client-secret`을 사용한다. 키는 서버에서만 읽으며 브라우저에 전달하지 않는다.

- `query`: 공백 제외 1~100자, 제어문자 불허.
- `display`: 1~5, 기본 5. `sort`: `random`(정확도)/`comment`(리뷰 수). 공식 규격상 start=1 고정이며 5건 초과 페이지 검색을 제공하지 않는다.
- `data.status`: AVAILABLE / EMPTY / NOT_CONFIGURED / UNAVAILABLE. 장애를 검색 결과 0건으로 오인하지 않게 구분한다.
- `data.items[]`: name/category/description/address/roadAddress/link/naverSearchUrl/lat/lng/mapAvailable.
- 강조 HTML 태그를 제거하고, 링크는 http/https만 반환한다. WGS84 좌표의 10^7 정수 표현을 변환하며 결측·잘못된 좌표는 null이다.
- `link`는 업체 홈페이지 등 외부 상세 링크다. 예약 URL이나 네이버 지도 URL로 보장하지 않는다. `naverSearchUrl`은 별도의 네이버 검색 이동 링크다.
- 외부 결과에는 DB poiId가 없다. 기존 장소로 검증·등록하기 전에는 Journey ADD에 사용하지 않는다. 검색 결과를 DB에 자동 저장하지 않는다.

공식 규격: https://api.ncloud-docs.com/docs/naver-api-hub-search-local

### 지도 목록

- region 또는 완전한 지도 범위 4개 중 하나가 필요하다. 함께 보내면 교집합이다.
- region: JEONGEUP / MUJU. 화면의 NAEJANGSAN / DEOGYUSAN과 한글 권역명도 조회 별칭으로 받는다. 원천 DB region을 수정하는 동작은 아니다.
- category: FOOD / SIGHTSEEING / EXPERIENCE / LODGING / COMMERCIAL 또는 저장된 한글 값. 전체는 파라미터를 생략한다.
- query: 이름·주소의 부분 문자열 검색. `%`, `_`도 와일드카드가 아니라 입력한 문자로 검색한다.
- page: 0부터, 최대 10000. size: 1~200, 기본 100.
- 응답: `data {items,page,size,totalElements,hasNext}`. 다음 페이지가 있으면 page를 증가시킨다. 목록을 전체 자료라고 표시하지 않는다.
- 목록은 유효한 좌표를 가진 local_poi만 반환하며 도형이나 가짜 출발점을 만들지 않는다. 코스 좌표 보완·공간 도형 조회·경로 API는 이번 범위가 아니다.
- 목록 조회는 DB만 읽는다. 외부 소개·사진·메뉴는 사용자가 장소를 선택했을 때 기존 enrichment를 호출한다.

PLC-01은 기존 프런트 계약대로 `data`가 배열이다. 본인 Journey의 첫 탐방 항목 좌표, 없으면 첫 유효 항목, 마지막으로 실제 origin 좌표를 기준으로 약 5km bounding box를 조회한다. 이 거리 필드는 직선 근사 거리이며 도보/차량 이동시간이 아니다. 기준 좌표가 하나도 없으면 빈 배열을 반환한다. 대표 좌표를 임의로 넣지 않는다. page/size를 지원한다.

PLC-02는 원본 DB 상세를 읽으며 description/imageUrl/businessHours가 null일 수 있다. 응답의 mapAvailable이 false이면 마커를 만들지 않는다. 상세의 placeType/placeRefId는 기존 일정 편집 API의 참조키로 사용할 수 있다.

## 프런트 연결

`origin/feature/web-figma-screen`의 `localContentApi.js`와 `LocalContentPage.jsx`를 확인했다. 이 브랜치에서는 B-2/B-3가 아직 mock 자료를 사용하며, 서버 브랜치에는 해당 화면 자체가 없다. 팀의 기존 화면 파일을 임의로 덮어쓰지 않고 `web/src/api/placeApi.js`에 실제 호출 모듈을 제공한다.

기존 공통 apiClient를 쓰는 화면에서는 다음처럼 연결한다.

```js
import { apiRequest } from './apiClient.js'
import { createPlaceApi, toPlaceMarkers } from './placeApi.js'
const places = createPlaceApi(apiRequest)

// B-2: 실제 journeyId 필수. category='전체'일 때는 생략.
const contents = await places.getLocalContents({ journeyId, category: 'FOOD' })
// B-3: 선택한 장소만 상세 및 부가정보 요청
const detail = await places.getPlaceDetail('LOCAL_POI', selectedPoiId)
const extras = await places.getPlaceEnrichment(selectedPoiId)
// B-5: 지도가 움직인 뒤 새 범위로 조회. 이전 요청은 AbortController로 취소 가능.
const page = await places.getMapPlaces({ minLat, minLng, maxLat, maxLng, page: 0 })
const markers = toPlaceMarkers(page.items)
const search = await places.searchNaverPlaces({ query: '정읍 음식점' })
const externalMarkers = toPlaceMarkers(search.items, { external: true })
```

선택한 마커의 placeRefId로 상세를 읽고, 기존 UI에는 React 텍스트 노드로 표시한다. 외부 링크는 `target="_blank" rel="noopener noreferrer"`로 연다. Naver Maps JS SDK에 좌표를 넣을 때는 `new naver.maps.LatLng(marker.lat, marker.lng)` 순서다. 실제 배경 지도를 띄우는 Maps SDK 설정은 검색 API HUB 키와 별개이며, SDK/브라우저 URL 설정은 프런트 담당자 환경에서 확인해야 한다.

현재 mock 화면의 filterKeys(LOW_WALK/FAMILY)는 API 계약에 없으며, 원자료에 보행량 정보가 없어 자동 생성하지 않는다. 실제 데이터 연결 시 mock 전용 필터를 기본으로 켜 두지 말고 제공 근거가 있는 필터만 적용한다. 목록의 DB 지역 코드는 JEONGEUP/MUJU이며 기존 화면의 공원 코드와 구분한다. 실제 이미지·메뉴가 없으면 기존 빈값 표시를 사용한다.

개발 프록시의 대상 포트도 맞춘다. 확인한 프런트 브랜치의 `vite.config.js`는 localhost:8080을 사용한다. 기존 `run-local-api.ps1`의 기본 18080을 쓴다면 프런트 프록시 대상을 18080으로 변경하거나, 서버 스크립트를 `-Port 8080`으로 실행한다. 서로 다른 서버에 요청하지 않도록 한다. API HUB 검색 키를 Maps SDK 브라우저 키로 복사하지 않는다.

이번 변경으로 서버 API와 호출 모듈을 제공한다. 팀 화면 브랜치 병합·실제 Maps SDK 화면 실행은 별도의 연결 확인이 필요하며 완료했다고 보고하지 않는다.

## 확인

기존 DB를 실행하고 `server/run-local-api.ps1 -Port 18080`으로 서버를 시작한 뒤, 별도 PowerShell의 저장소 루트에서 아래를 실행한다. 확인용 게스트 1개를 만들고 기존 장소 데이터를 읽으며 사용자 일정·수집 데이터는 수정하지 않는다.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\server\check-place-api.ps1 -Port 18080
```

단위/MVC 테스트: 입력 범위, 인증/공개 상세 정책, 소유권, 좌표 결측, 네이버 응답·오류 구분.
`NPJ_RUN_PLACE_DB_TESTS=true`와 `NPJ_PLACE_TEST_JDBC_URL`/`NPJ_PLACE_TEST_USER`/`NPJ_PLACE_TEST_PASSWORD`를 테스트 전용 PostgreSQL로 지정하면 DB 통합 테스트를 실행한다. 테스트는 생성한 무작위 스키마/DB만 삭제한다. PlaceApiIntegrationTest는 127.0.0.1의 place_test DB URL을 요구하고 별도 DB에 V1~V9 참조자료를 구축해 실제 HTTP 목록·상세·인증·소유권을 확인한다. LocalPoiMapRepositoryDatabaseTest는 별도 스키마에서 필터·페이지·원문 검색·정렬을 확인한다. 기본 테스트 실행은 이 opt-in 테스트를 건너뛴다.
`NPJ_RUN_LIVE_API_TESTS=true`일 때 NaverSearchLiveTest가 개인 설정 파일을 읽어 실제 검색 1회를 호출한다. 테스트에 실제 인증키를 하드코딩하지 않는다.
프런트 호출 모듈 테스트: `node --test web/test/placeApi.test.mjs`.
