# DB 초기 참조 데이터 자동 적재

2026-10-15에 확인한 PostgreSQL 참조 데이터의 스냅샷이다. 사용자·일정·로그 데이터와 Flyway 이력은 포함하지 않는다.

## 구성

- 기존 SQL 마이그레이션 V1~V7: 테이블 및 컬럼 구성. 이미 적용한 파일은 수정하지 않는다.
- `src/main/java/db/migration/V8__LoadReferenceData.java`: Flyway Java 기반 데이터 마이그레이션.
- `src/main/resources/db/data/reference_20261015/`: PostgreSQL CSV 형식의 gzip 파일 7개와 행 수·컬럼·SHA-256 명세.
- `build.gradle`: PostgreSQL 드라이버를 `runtimeOnly`에서 `implementation`으로 변경. CSV COPY 코드를 컴파일하기 위해 필요하다.

| 테이블 | 스냅샷 행 수 |
|---|---:|
| local_poi | 5066 |
| national_park_course | 23 |
| national_park_boundary | 2 |
| national_park_trail | 45 |
| national_park_facility | 1363 |
| national_park_risk_area | 14 |
| weather_forecast | 278249 |

## 실행 방식

서버 시작 시 V1~V7에 이어 V8이 실행된다. gzip을 스트림으로 해제하여 PostgreSQL COPY로 임시 테이블에 읽는다. 파일 해시와 행 수를 확인한 뒤 원본 ID를 유지해 저장하고, 각 컬럼의 값이 일치하는지 확인한다. 외래키의 대상부터 적재한다. COPY가 CSV의 따옴표·줄바꿈·NULL·UTF-8과 PostgreSQL 자료형 변환을 처리한다. DB 작업은 Flyway 트랜잭션 안에서 실행한다.

기존 ID와 모든 값이 같은 레코드는 그대로 두며, 빠진 레코드는 추가한다. 같은 ID에 다른 값이 있거나 다른 ID의 고유키와 충돌하면 기존 데이터를 덮어쓰지 않고 V8을 실패시킨다. 실패한 테이블 변경과 데이터 삽입은 롤백된다. PostgreSQL 시퀀스 값은 트랜잭션 롤백 대상이 아니므로, 실패 직전에 조정된 시퀀스에는 번호 공백이 생길 수 있다. 이후 생성 ID가 기존 데이터와 충돌하지 않도록 시퀀스는 현재 최댓값 이상으로 조정하며 이미 높은 값은 낮추지 않는다.

새 DB에는 표의 건수가 적재된다. 기존 DB에 스냅샷 외 레코드가 있으면 삭제하지 않으므로 총건수는 더 클 수 있다. V8 적용 후 서버를 다시 실행하면 Flyway 이력에 따라 재적재하지 않는다. 기존 스냅샷을 수정하지 말고 새 데이터 변경은 후속 버전으로 관리한다. 다른 팀 브랜치에 V8이 이미 있으면 통합 전에 마이그레이션 번호를 조정해야 한다.

## 첫 실행

1. 저장소 루트에서 `.env.example`을 `.env`로 복사하고 DB 비밀번호·포트를 설정한다. 기존 `.env`는 덮어쓰지 않는다.
2. `docker compose up -d`로 PostgreSQL을 실행한다.
3. `server/src/main/resources/application-local.example.yml`을 같은 폴더의 `application-local.yml`로 복사하고 DB 접속정보를 맞춘다. 호스트 포트 5433이면 JDBC 주소도 5433으로 설정한다.
4. `server`에서 `./gradlew bootRun --args='--spring.profiles.active=local,fake'`를 실행한다. Windows PowerShell에서는 `./gradlew.bat`를 사용한다.
5. Flyway 이력의 V8 성공 여부와 위 테이블 건수를 확인한다. 첫 적재 소요시간은 환경에 따라 달라진다.

## 안전한 재현 검증

기존 `npjourney`를 삭제하거나 Docker 볼륨을 지우지 않는다. 별도 빈 DB를 만들어 V1~V8을 적용하고, 7개 테이블의 건수와 외래키 연결을 확인한다. 이어 같은 DB에서 재실행하여 V8이 반복 실행되지 않는지 확인한다. 기존 작업 DB에서는 스냅샷과 값이 같은 경우에만 V8이 통과하는지도 확인한다.

CSV 해제·행 수·기본키 중복·gzip 해시와 Java 컴파일은 패키지 준비 중 확인했다. 실제 PostgreSQL 및 Flyway 통합 실행 검증은 별도로 수행해야 한다.

## 데이터 출처와 시점

- local_poi: 소상공인시장진흥공단 상가정보 4783건, 한국관광공사 관광정보 278건, 국립공원공단 원출처 공간정보의 선별 시설물 5건.
- 공간정보: 기업을 통해 제공받은 국립공원공단 원출처 자료의 내장산·덕유산 전처리본.
- 탐방코스: 국립공원공단 탐방코스 정보 전처리본 23건.
- 재난위험지구: 국립공원공단 자료 전처리본 14건. 기준일은 원본 컬럼에 보존하며 실시간 재난 알림이 아니다.
- 날씨: 정읍·무주 기상청 초단기실황·초단기예보·단기예보 전처리본. 특정 기간의 스냅샷이며 API 자동 갱신 기능은 포함하지 않는다.

실제 제공처 URL·기준일·원본 식별정보는 데이터 컬럼에 보존했다. 이 구성은 DB 초기화와 참조 데이터 공유를 위한 것이며, fake 프로필의 추천·날씨 클라이언트를 실제 DB 조회로 바꾸는 작업은 별도다.

## Git 공유

스키마 SQL, V8 Java 코드, 압축 데이터와 manifest, 의존성 변경, 이 문서를 함께 커밋한다. 개인 `.env`, `application-local.yml`, 전체 DB 백업, 압축 전 352MB 날씨 CSV는 커밋하지 않는다. 데이터 파일은 gzip 상태로 Git에 저장한다.
