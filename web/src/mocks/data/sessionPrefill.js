/*
  D-3 폼 기본값 임시 데이터 ("지난 여행에서 저장한 취향을 불러왔어요.")

  Figma D-3(비단체_숙박, node 6:2)에 적힌 예시 값 중 '다음 여행에도 쓸 만한 취향'만 남겼어요.
  목적 · 날짜 · 출발지 · 가용시간은 여행마다 달라서 미리 채우지 않아요.
    (예전에는 '느긋한 힐링 · 내장산국립공원'이 박혀 있어서 덕유산으로 시작해도 내장산 목적이 보였어요)
    목적은 D-3에서 테마(themeName · 권역)로 채우고, 목적지를 직접 고르면 비워 둬요.
  TODO: 재방문 사용자 프리필 API(USR-04, SessionPrefillResponseDto)가 생기면 그 응답으로 바꿔요.
*/
export const SESSION_PREFILL = {
  durationType: 'DAY_TRIP',
  companion: '부모님',
  walkLevel: 'NORMAL',
  transport: 'PRIVATE_CAR',
}
