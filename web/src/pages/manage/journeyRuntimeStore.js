/*
  M-1 진행 상태 임시 보관함 (브라우저 실행 중에만 유지되는 작은 in-memory store)

  왜 필요한가요?
    M-1 → R-1(오늘의 여행기록) → M-1로 돌아오면 M-1 화면이 새로 그려져요.
    그때 getJourney()로 원래 mock Journey를 다시 받으면
    완료 체크(completedKeys)·M-4 재계획 적용 결과(activeJourney)·여행 종료 상태가 처음으로 돌아가요.
    그래서 M-1이 가진 진행 상태를 journeyId 기준으로 여기에 잠깐 맡겨 둬요.

  보관하는 값: { journey(activeJourney), completedKeys, journeyStatus }
  - M-1이 바뀔 때마다 저장하고, 다시 열릴 때 있으면 이 값을 먼저 써요.
  - R-1도 여기서 실제 완료 장소(completedKeys)와 현재 Journey를 읽어요.
  - 새로고침하면 사라져요(지금 mock 단계에서는 괜찮아요).

  새 상태관리 라이브러리(Redux·Zustand 등)는 쓰지 않았어요.
  TODO(API 연동): 서버가 진행 상태를 갖게 되면 JRN-06(GET /api/v1/journeys/{id}/live)·JRN-02 조회 결과로 바꾸고
                  이 파일은 지워요. (완료 체크는 EDT-04/07, 재계획 적용은 EDT-06, 종료는 JRN-04로 서버에 남아요)
*/
const runtimeByJourney = new Map()

export function getJourneyRuntime(journeyId) {
  if (!journeyId) return null
  return runtimeByJourney.get(journeyId) ?? null
}

export function saveJourneyRuntime(journeyId, runtime) {
  if (!journeyId) return
  runtimeByJourney.set(journeyId, runtime)
}
