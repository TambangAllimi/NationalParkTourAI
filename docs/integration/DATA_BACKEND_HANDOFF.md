# 이번 데이터·외부연동 작업의 담당 경계

이번 할당은 ① 기상청 API 조회(기존 날씨 DB 유지), ② 네이버/TourAPI 장소 부가정보, ③ 별도로 요청받은 프로필–Journey–사용자 일기의 DB 연결이다.

## 데이터·외부연동 담당의 완료 범위

- 공공데이터포털 방식의 최신 기상 조회를 WeatherClient에 연결했다. 과거 weather_forecast 자료를 삭제하거나 최신 기상으로 사용하지 않는다.
- NAVER API HUB 지역 검색과 TourAPI를 연결했다. 제공되는 장소 분류·설명·사진·메뉴만 반환하며, 정보 없음과 API 실패를 구분한다.
- 기존 app_user/user_profile/journey/travel_story 관계를 유지했다. 프로필 이동수단 fallback을 확인했고, 음식취향·관심사 등은 연결 조회 응답으로 제공한다.
- V9에서 diary_content TEXT를 추가하고 기존 AI 본문과 분리했다. AI 생성 전에는 content가 NULL일 수 있다. 일기 저장·재조회·소유권과 연결 데이터를 확인하는 API를 준비했다.

## ② 백엔드 코어에 전달

- PlanInputAssembler의 프로필 체력/이동수단 연결과 Journey 생성 시 적용을 검토한다. 이번 여행의 명시적 조건을 우선한다.
- user/profile 및 journey의 기존 외래키와 소유권 검사를 그대로 활용한다.
- R-4 화면 구현은 프런트 코어 담당과 연계한다.

## ③ AI·기록 백엔드에 전달

- 일기 컬럼: travel_story.diary_content. AI 본문은 기존 content를 사용한다.
- 연결 확인 API: GET /api/v1/journeys/{journeyId}/story/context.
- 입력: journeyId/userId/title/startDate/currentProfile/journeyMemo/diaryContent/completedPlaces.
- currentProfile은 현재 취향 정보다. completedPlaces는 완료 표시한 항목만 포함하며 scheduledArrival/Departure는 계획 시각이다. 실제 방문 시각이나 경험으로 단정하지 않는다.
- 일기 조회·저장 API는 데이터 연결 확인용으로 구현했으므로 record 담당자가 검토해 최종 여행기 API와 통합한다. AI 본문을 생성·수정할 때 사용자의 일기를 덮어쓰지 않아야 한다.
- Ollama 설치/모델 상주/프롬프트/Step F 생성/생성시간 검증은 ③ 담당이다. 관련 호출 클라이언트·생성 API·임의 후보 점수화는 이번 제출 코드에서 제외했다.

## 검증 상태

사용자 실행에서 날씨·장소 조회, 프로필 저장, 이동수단 적용, 일기 저장/재조회, Journey·프로필·일기 연결이 성공했다. 역할 범위 정리 후 관련 Java 변경분 컴파일 및 JUnit 회귀 74건이 통과했다. 기존 DB 데이터는 삭제하지 않았다. 모델 생성과 프런트 구현은 이번 완료 범위에 포함하지 않는다.
